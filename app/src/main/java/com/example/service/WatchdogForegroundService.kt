package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Rect
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.data.AppPreferencesRepository
import com.example.data.CheckMethod
import com.example.data.CloneAccount
import com.example.data.CloneStatus
import com.example.data.WatchdogSettings
import com.example.system.RobloxLauncher
import com.example.system.RootHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class WatchdogForegroundService : Service() {

    companion object {
        const val CHANNEL_ID = "ice_cream_watchdog_channel"
        const val NOTIFICATION_ID = 8081

        const val ACTION_START = "com.example.action.START_WATCHDOG"
        const val ACTION_START_AND_LAUNCH = "com.example.action.START_AND_LAUNCH_ALL"
        const val ACTION_STOP = "com.example.action.STOP_WATCHDOG"
        const val ACTION_LAUNCH_ALL = "com.example.action.LAUNCH_ALL"
        const val ACTION_REJOIN_ONE = "com.example.action.REJOIN_ONE"
        const val ACTION_TILE_WINDOWS = "com.example.action.TILE_WINDOWS"
        const val ACTION_REFRESH_OVERLAY = "com.example.action.REFRESH_OVERLAY"
        const val EXTRA_PACKAGE_NAME = "extra_package_name"

        fun startAndLaunchAll(context: Context) {
            dispatch(context, Intent(context, WatchdogForegroundService::class.java).apply {
                action = ACTION_START_AND_LAUNCH
            })
        }

        fun startWatchdog(context: Context) {
            dispatch(context, Intent(context, WatchdogForegroundService::class.java).apply {
                action = ACTION_START
            })
        }

        fun stopWatchdog(context: Context) {
            val intent = Intent(context, WatchdogForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }

        fun launchAll(context: Context) {
            dispatch(context, Intent(context, WatchdogForegroundService::class.java).apply {
                action = ACTION_LAUNCH_ALL
            })
        }

        fun rejoinSingle(context: Context, packageName: String) {
            dispatch(context, Intent(context, WatchdogForegroundService::class.java).apply {
                action = ACTION_REJOIN_ONE
                putExtra(EXTRA_PACKAGE_NAME, packageName)
            })
        }

        fun tileAllWindows(context: Context) {
            dispatch(context, Intent(context, WatchdogForegroundService::class.java).apply {
                action = ACTION_TILE_WINDOWS
            })
        }

        fun refreshOverlay(context: Context) {
            dispatch(context, Intent(context, WatchdogForegroundService::class.java).apply {
                action = ACTION_REFRESH_OVERLAY
            })
        }

        private fun dispatch(context: Context, intent: Intent) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var repository: AppPreferencesRepository
    private lateinit var httpServer: LocalHeartbeatServer
    private lateinit var overlayWindow: FloatingStatusOverlay

    private var watchdogJob: Job? = null
    private var overlayTickerJob: Job? = null
    private var launchAllJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        repository = AppPreferencesRepository(applicationContext)
        createNotificationChannel()

        overlayWindow = FloatingStatusOverlay(applicationContext) {
            closeOverlayAndReturnToApp()
        }

        httpServer = LocalHeartbeatServer(
            port = LocalHeartbeatServer.DEFAULT_PORT,
            onHeartbeat = { payload ->
                serviceScope.launch {
                    val accounts = repository.accountsFlow.first()
                    val enabled = accounts.filter { it.enabled }
                    val targetPkg = WatchdogRuntimeHub.resolveTargetPackage(payload, enabled)
                        ?: return@launch
                    WatchdogRuntimeHub.recordHeartbeat(targetPkg, payload)
                    repository.updateKnownUsername(targetPkg, payload.username, payload.userId)
                    pushOverlayRowsSnapshot()
                }
            },
            onLog = { message, isError ->
                WatchdogRuntimeHub.addLog("SERVER", message, isError)
            }
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopWatchdogLoop()
                WatchdogRuntimeHub.addLog("SYSTEM", "หยุดระบบเฝ้าดู Ice Cream แล้ว")
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_START_AND_LAUNCH -> {
                ensureForegroundAndServer()
                startWatchdogLoop()
                startOverlayTicker()
                triggerLaunchAll()
            }

            ACTION_LAUNCH_ALL -> {
                ensureForegroundAndServer()
                startOverlayTicker()
                triggerLaunchAll()
            }

            ACTION_REJOIN_ONE -> {
                ensureForegroundAndServer()
                val pkg = intent.getStringExtra(EXTRA_PACKAGE_NAME).orEmpty()
                if (pkg.isNotEmpty()) {
                    triggerRejoinOne(pkg, isAutoRejoin = false)
                }
            }

            ACTION_TILE_WINDOWS -> {
                ensureForegroundAndServer()
                serviceScope.launch { performTileWindows() }
            }

            ACTION_REFRESH_OVERLAY -> {
                ensureForegroundAndServer()
                serviceScope.launch { syncOverlayVisibility() }
            }

            else -> {
                ensureForegroundAndServer()
                startWatchdogLoop()
                startOverlayTicker()
            }
        }
        return START_STICKY
    }

    private fun closeOverlayAndReturnToApp() {
        stopWatchdogLoop()
        WatchdogRuntimeHub.addLog("SYSTEM", "ปิดหน้าต่างสถานะและกลับเข้าหน้าหลัก Ice Cream")
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()

        val returnIntent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
        }
        runCatching { startActivity(returnIntent) }
    }

    private fun ensureForegroundAndServer() {
        val notification = buildNotification(
            contentText = "กำลังทำงานเบื้องหลัง • HTTP :8080"
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        val started = httpServer.start()
        WatchdogRuntimeHub.setServerRunning(started)

        serviceScope.launch {
            val rooted = RootHelper.isRooted()
            WatchdogRuntimeHub.setRooted(rooted)
            syncOverlayVisibility()
        }
    }

    private suspend fun syncOverlayVisibility() {
        val settings = repository.settingsFlow.first()
        if (settings.enableOverlay && overlayWindow.canShow()) {
            overlayWindow.show()
            WatchdogRuntimeHub.setOverlayShowing(true)
            pushOverlayRowsSnapshot()
        } else {
            overlayWindow.hide()
            WatchdogRuntimeHub.setOverlayShowing(false)
        }
    }

    private fun startOverlayTicker() {
        if (overlayTickerJob?.isActive == true) return
        overlayTickerJob = serviceScope.launch {
            while (isActive) {
                if (WatchdogRuntimeHub.isOverlayShowing.value) {
                    pushOverlayRowsSnapshot()
                }
                delay(1000L)
            }
        }
    }

    private suspend fun pushOverlayRowsSnapshot() {
        val now = System.currentTimeMillis()
        val accounts = repository.accountsFlow.first().filter { it.enabled }
        val runtimeMap = WatchdogRuntimeHub.runtimeStates.value

        val rows = accounts.map { acc ->
            val rt = runtimeMap[acc.packageName]
            val name = rt?.onlineUsername?.ifBlank { null }
                ?: acc.robloxUsername.ifBlank { acc.packageName.substringAfterLast('.') }
            val status = rt?.status ?: CloneStatus.DISCONNECTED

            val elapsedSec = when (status) {
                CloneStatus.IN_GAME -> {
                    val ref = rt?.lastHeartbeatMs ?: 0L
                    if (ref > 0L) ((now - ref) / 1000L).coerceAtLeast(0L) else 0L
                }
                CloneStatus.WAITING -> {
                    val ref = rt?.lastLaunchMs ?: 0L
                    if (ref > 0L) ((now - ref) / 1000L).coerceAtLeast(0L) else 0L
                }
                CloneStatus.DISCONNECTED -> {
                    val lastSeen = maxOf(rt?.lastHeartbeatMs ?: 0L, rt?.lastLaunchMs ?: 0L)
                    if (lastSeen > 0L) ((now - lastSeen) / 1000L).coerceAtLeast(0L) else 0L
                }
            }

            OverlayAccountRow(
                packageName = acc.packageName,
                displayName = name,
                status = status,
                elapsedSec = elapsedSec
            )
        }

        overlayWindow.updateRows(rows)
    }

    private fun startWatchdogLoop() {
        if (watchdogJob?.isActive == true) return
        WatchdogRuntimeHub.setWatchdogRunning(true)
        WatchdogRuntimeHub.addLog("WATCHDOG", "เริ่มเฝ้าดูตัวโคลนอัตโนมัติ")

        watchdogJob = serviceScope.launch {
            while (isActive) {
                val settings = repository.settingsFlow.first()
                syncOverlayVisibility()
                val accounts = repository.accountsFlow.first().filter { it.enabled }
                val rooted = WatchdogRuntimeHub.isRooted.value ?: RootHelper.isRooted().also {
                    WatchdogRuntimeHub.setRooted(it)
                }

                // Always reserve grid slots for ALL enabled clones (screen 1, screen 2, screen 3...)
                val gridBounds = RootHelper.computeGridBounds(applicationContext, accounts.size)

                var onlineCount = 0
                accounts.forEachIndexed { idx, account ->
                    val status = evaluateAccountStatus(account, settings, rooted)
                    if (status == CloneStatus.IN_GAME) {
                        onlineCount++
                    } else if (status == CloneStatus.DISCONNECTED && WatchdogRuntimeHub.isWatchdogRunning.value) {
                        if (account.placeId.isNotBlank() || account.vipLink.isNotBlank()) {
                            // Don't interrupt while initial launchAll sequence is opening clones
                            if (!WatchdogRuntimeHub.isLaunchingAll.value) {
                                WatchdogRuntimeHub.addLog(
                                    account.packageName,
                                    "หลุดจากเกม -> กำลัง Rejoin จอที่ ${idx + 1}/${accounts.size}"
                                )
                                launchCloneSafe(
                                    account = account,
                                    isAutoRejoin = true,
                                    settings = settings,
                                    freeformBounds = gridBounds.getOrNull(idx),
                                    rooted = rooted
                                )
                                delay(settings.launchDelaySec * 1000L)
                            }
                        }
                    }
                }

                pushOverlayRowsSnapshot()

                val serverText = if (httpServer.isRunning.value) "HTTP :8080 ON" else "HTTP OFF"
                val rootText = if (rooted) "Root" else "Non-Root"
                updateNotification("$serverText • $rootText • ออนไลน์ $onlineCount/${accounts.size} จอ")

                delay(settings.checkIntervalSec * 1000L)
            }
        }
    }

    private fun stopWatchdogLoop() {
        WatchdogRuntimeHub.setWatchdogRunning(false)
        watchdogJob?.cancel()
        watchdogJob = null
        overlayTickerJob?.cancel()
        overlayTickerJob = null
        launchAllJob?.cancel()
        launchAllJob = null
        WatchdogRuntimeHub.setLaunchingAll(false)
        overlayWindow.hide()
        WatchdogRuntimeHub.setOverlayShowing(false)
        httpServer.stop()
        WatchdogRuntimeHub.setServerRunning(false)
    }

    private suspend fun evaluateAccountStatus(
        account: CloneAccount,
        settings: WatchdogSettings,
        rooted: Boolean
    ): CloneStatus {
        val now = System.currentTimeMillis()
        val timeoutMs = settings.disconnectTimeoutSec * 1000L
        val runtime = WatchdogRuntimeHub.runtimeStates.value[account.packageName]
        val lastHeartbeat = runtime?.lastHeartbeatMs ?: 0L
        val lastLaunch = runtime?.lastLaunchMs ?: 0L

        val hbFresh = lastHeartbeat > 0L && (now - lastHeartbeat) <= timeoutMs
        val recentlyLaunched = lastLaunch > 0L && (now - lastLaunch) <= timeoutMs

        val procRunning = when (settings.checkMethod) {
            CheckMethod.HEARTBEAT -> hbFresh
            CheckMethod.PROCESS -> if (rooted) RootHelper.isProcessRunning(account.packageName) else false
            CheckMethod.HYBRID -> if (rooted) RootHelper.isProcessRunning(account.packageName) else hbFresh
        }

        val resolvedStatus = when (settings.checkMethod) {
            CheckMethod.HEARTBEAT -> when {
                hbFresh -> CloneStatus.IN_GAME
                recentlyLaunched -> CloneStatus.WAITING
                else -> CloneStatus.DISCONNECTED
            }

            CheckMethod.PROCESS -> when {
                procRunning -> CloneStatus.IN_GAME
                recentlyLaunched -> CloneStatus.WAITING
                else -> CloneStatus.DISCONNECTED
            }

            CheckMethod.HYBRID -> when {
                hbFresh && procRunning -> CloneStatus.IN_GAME
                procRunning || recentlyLaunched -> CloneStatus.WAITING
                else -> CloneStatus.DISCONNECTED
            }
        }

        WatchdogRuntimeHub.updateRuntimeState(account.packageName, resolvedStatus, procRunning)
        return resolvedStatus
    }

    /**
     * Launches ALL enabled clones sequentially, reserving grid slots for screen 2, screen 3, etc.
     * from the very first launch, then runs a final tiling pass to lock every window in place.
     */
    private fun triggerLaunchAll() {
        if (launchAllJob?.isActive == true) {
            WatchdogRuntimeHub.addLog("SYSTEM", "กำลังเปิดทุกจออยู่แล้ว กรุณารอสักครู่")
            return
        }
        launchAllJob = serviceScope.launch {
            WatchdogRuntimeHub.setLaunchingAll(true)
            try {
                val settings = repository.settingsFlow.first()
                val enabled = repository.accountsFlow.first().filter { it.enabled }
                if (enabled.isEmpty()) {
                    WatchdogRuntimeHub.addLog("SYSTEM", "ยังไม่มีตัวโคลนที่เปิดใช้งาน", isError = true)
                    return@launch
                }

                val rooted = WatchdogRuntimeHub.isRooted.value ?: RootHelper.isRooted().also {
                    WatchdogRuntimeHub.setRooted(it)
                }

                if (rooted) {
                    RootHelper.enableFreeformWindowSupport()
                }

                // Compute FULL grid up front so Screen 1 leaves exact room for Screen 2, Screen 3, ..., Screen N
                val gridBounds = RootHelper.computeGridBounds(applicationContext, enabled.size)

                WatchdogRuntimeHub.addLog(
                    "START",
                    "เริ่มเปิดทีละจอทั้งหมด ${enabled.size} จอ (เผื่อพื้นที่ครบทุกจอ • หน่วง ${settings.launchDelaySec} วิ)"
                )

                enabled.forEachIndexed { index, account ->
                    val slotBounds = gridBounds.getOrNull(index)
                    launchCloneSafe(
                        account = account,
                        isAutoRejoin = false,
                        settings = settings,
                        freeformBounds = slotBounds,
                        rooted = rooted
                    )
                    pushOverlayRowsSnapshot()

                    // Short settle delay so the newly launched window gets resized into its reserved grid slot
                    if (rooted && slotBounds != null) {
                        delay(800L)
                        RootHelper.resizePackageTaskBounds(account.packageName, slotBounds)
                    }

                    if (index < enabled.lastIndex) {
                        delay(settings.launchDelaySec * 1000L)
                    }
                }

                // Final pass: guarantee every open window (screen 1, 2, 3...) snaps neatly to its tile
                if (rooted) {
                    delay(1200L)
                    val tileRes = RootHelper.tileCloneWindows(applicationContext, enabled.map { it.packageName })
                    WatchdogRuntimeHub.addLog("TILE", tileRes.message, isError = !tileRes.success)
                }
                pushOverlayRowsSnapshot()
            } finally {
                WatchdogRuntimeHub.setLaunchingAll(false)
            }
        }
    }

    private fun triggerRejoinOne(packageName: String, isAutoRejoin: Boolean) {
        serviceScope.launch {
            val settings = repository.settingsFlow.first()
            val accounts = repository.accountsFlow.first().filter { it.enabled }
            val index = accounts.indexOfFirst { it.packageName == packageName }
            val target = accounts.firstOrNull { it.packageName == packageName }
                ?: CloneAccount(packageName = packageName)
            val rooted = WatchdogRuntimeHub.isRooted.value ?: RootHelper.isRooted().also {
                WatchdogRuntimeHub.setRooted(it)
            }
            val bounds = if (index >= 0) {
                RootHelper.computeGridBounds(applicationContext, accounts.size).getOrNull(index)
            } else null

            launchCloneSafe(
                account = target,
                isAutoRejoin = isAutoRejoin,
                settings = settings,
                freeformBounds = bounds,
                rooted = rooted
            )
            pushOverlayRowsSnapshot()
        }
    }

    private suspend fun performTileWindows() {
        val enabled = repository.accountsFlow.first().filter { it.enabled }
        val result = RootHelper.tileCloneWindows(applicationContext, enabled.map { it.packageName })
        WatchdogRuntimeHub.addLog("TILE", result.message, isError = !result.success)
    }

    private suspend fun launchCloneSafe(
        account: CloneAccount,
        isAutoRejoin: Boolean,
        settings: WatchdogSettings,
        freeformBounds: Rect?,
        rooted: Boolean
    ) {
        if (rooted && (settings.autoLowGraphics || settings.autoMuteAudio)) {
            RootHelper.applyRobloxLowGraphicsAndMute(
                packageName = account.packageName,
                lowGraphics = settings.autoLowGraphics,
                muteAudio = settings.autoMuteAudio
            )
        }

        WatchdogRuntimeHub.markLaunched(account.packageName, isAutoRejoin = isAutoRejoin)
        val result = RobloxLauncher.launchClone(
            context = applicationContext,
            account = account,
            freeformBounds = freeformBounds,
            useRootFreeform = rooted
        )
        result.onSuccess { msg ->
            WatchdogRuntimeHub.addLog(account.packageName, msg, isError = false)
        }.onFailure { err ->
            WatchdogRuntimeHub.addLog(
                account.packageName,
                "เปิดแอปไม่สำเร็จ: ${err.message}",
                isError = true
            )
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_desc)
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(contentText: String): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = Intent(this, WatchdogForegroundService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_rejoin)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(contentText)
            .setContentIntent(openPending)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, "ปิด & กลับแอป", stopPending)
            .build()
    }

    private fun updateNotification(contentText: String) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, buildNotification(contentText))
    }

    override fun onDestroy() {
        stopWatchdogLoop()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
