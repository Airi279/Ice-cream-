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
import com.example.data.DeviceMode
import com.example.data.RemoteCommand
import com.example.data.VaultAccountEntry
import com.example.data.VaultCategory
import com.example.data.WatchdogSettings
import com.example.data.WorkerSlotState
import com.example.data.WorkerStatusSnapshot
import com.example.system.AutoexecInstaller
import com.example.system.FirebaseVaultClient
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
    private var workerSyncJob: Job? = null
    private val lastSyncedFarmingIds = mutableSetOf<String>()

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
                    val acc = enabled.firstOrNull { it.packageName == targetPkg }
                    val settings = repository.settingsFlow.first()
                    if (acc != null && acc.activeVaultEntryId.isNotBlank()) {
                        syncVaultEntryCategory(
                            entryId = acc.activeVaultEntryId,
                            newCategory = VaultCategory.FARMING,
                            settings = settings,
                            assignedPackage = targetPkg,
                            placeId = payload.placeId.ifBlank { acc.placeId }
                        )
                    }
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
                startWorkerSyncLoop()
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
                startWorkerSyncLoop()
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
                CloneStatus.KEY_REQUIRED -> {
                    val ref = maxOf(rt?.lastLaunchMs ?: 0L, rt?.lastHeartbeatMs ?: 0L)
                    if (ref > 0L) ((now - ref) / 1000L).coerceAtLeast(0L) else 0L
                }
                CloneStatus.NEED_VERIFY -> {
                    val ref = maxOf(rt?.lastLaunchMs ?: 0L, rt?.lastHeartbeatMs ?: 0L)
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
                var keyCount = 0
                accounts.forEachIndexed { idx, account ->
                    val status = evaluateAccountStatus(account, settings, rooted)
                    when (status) {
                        CloneStatus.IN_GAME -> onlineCount++
                        CloneStatus.KEY_REQUIRED -> {
                            keyCount++
                            // Never swap cookie or restart when Executor Key is awaited
                        }
                        CloneStatus.NEED_VERIFY -> {
                            if (WatchdogRuntimeHub.isWatchdogRunning.value && !WatchdogRuntimeHub.isLaunchingAll.value) {
                                handleNeedVerifyAndSwap(
                                    account = account,
                                    settings = settings,
                                    freeformBounds = gridBounds.getOrNull(idx),
                                    rooted = rooted
                                )
                            }
                        }
                        CloneStatus.DISCONNECTED -> {
                            if (WatchdogRuntimeHub.isWatchdogRunning.value &&
                                (account.placeId.isNotBlank() || account.vipLink.isNotBlank()) &&
                                !WatchdogRuntimeHub.isLaunchingAll.value
                            ) {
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
                        CloneStatus.WAITING -> Unit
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
        workerSyncJob?.cancel()
        workerSyncJob = null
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

        val launchedPastTimeout = lastLaunch > 0L && (now - lastLaunch) > timeoutMs

        val resolvedStatus = when (settings.checkMethod) {
            CheckMethod.HEARTBEAT -> when {
                hbFresh -> CloneStatus.IN_GAME
                recentlyLaunched -> CloneStatus.WAITING
                else -> {
                    if (rooted && RootHelper.isProcessRunning(account.packageName)) {
                        val hasCookie = RootHelper.hasRobloSecurityCookie(applicationContext, account.packageName)
                        if (hasCookie) CloneStatus.KEY_REQUIRED
                        else if (launchedPastTimeout) CloneStatus.NEED_VERIFY
                        else CloneStatus.WAITING
                    } else {
                        CloneStatus.DISCONNECTED
                    }
                }
            }

            CheckMethod.PROCESS -> when {
                procRunning -> {
                    if (!hbFresh && launchedPastTimeout && rooted) {
                        val hasCookie = RootHelper.hasRobloSecurityCookie(applicationContext, account.packageName)
                        if (hasCookie) CloneStatus.KEY_REQUIRED else CloneStatus.NEED_VERIFY
                    } else {
                        CloneStatus.IN_GAME
                    }
                }
                recentlyLaunched -> CloneStatus.WAITING
                else -> CloneStatus.DISCONNECTED
            }

            CheckMethod.HYBRID -> when {
                // Case 1: Heartbeat fresh (and process alive if rooted)
                hbFresh && procRunning -> CloneStatus.IN_GAME
                // Case 2 & 3: Process alive via pidof, but NO heartbeat past timeout
                procRunning && !recentlyLaunched -> {
                    if (rooted) {
                        val hasCookie = RootHelper.hasRobloSecurityCookie(applicationContext, account.packageName)
                        when {
                            hasCookie -> CloneStatus.KEY_REQUIRED
                            launchedPastTimeout -> CloneStatus.NEED_VERIFY
                            else -> CloneStatus.WAITING
                        }
                    } else {
                        CloneStatus.WAITING
                    }
                }
                procRunning || recentlyLaunched -> CloneStatus.WAITING
                else -> CloneStatus.DISCONNECTED
            }
        }

        WatchdogRuntimeHub.updateRuntimeState(account.packageName, resolvedStatus, procRunning)
        return resolvedStatus
    }

    private suspend fun handleNeedVerifyAndSwap(
        account: CloneAccount,
        settings: WatchdogSettings,
        freeformBounds: Rect?,
        rooted: Boolean
    ) {
        if (!rooted) return
        val pkg = account.packageName
        val oldEntryId = account.activeVaultEntryId

        if (oldEntryId.isNotBlank()) {
            WatchdogRuntimeHub.addLog(
                pkg,
                "ตรวจพบหลุดล็อกอิน/ติดยืนยันตัวตน -> ย้ายเข้าช่องติดยืนยันตัวตน",
                isError = true
            )
            syncVaultEntryCategory(
                entryId = oldEntryId,
                newCategory = VaultCategory.NEED_VERIFY,
                settings = settings,
                assignedPackage = "",
                clearAssignedDevice = true
            )
        } else {
            WatchdogRuntimeHub.addLog(pkg, "คุกกี้หาย/ติดยืนยันตัวตน (ไม่มี Vault ID ผูกอยู่)", isError = true)
        }

        // Pull next READY entry (sync from Firebase first when configured)
        val availableEntries = if (settings.isSyncConfigured) {
            FirebaseVaultClient.fetchAllAccounts(settings.firebaseDbUrl, settings.syncPasscode)
                .getOrNull()
                ?.also {
                    repository.replaceVaultEntries(it)
                    WatchdogRuntimeHub.setVaultEntries(it)
                }
                ?: repository.vaultEntriesFlow.first()
        } else {
            repository.vaultEntriesFlow.first()
        }

        val nextReady = availableEntries.firstOrNull { it.category == VaultCategory.READY }
        if (nextReady == null) {
            repository.updateActiveVaultBinding(pkg, "", "")
            WatchdogRuntimeHub.addLog(pkg, "ไม่มีคุกกี้ในช่องพร้อมใช้งานสำหรับสลับอัตโนมัติ", isError = true)
            return
        }

        val injectRes = RootHelper.injectRobloSecurityCookie(applicationContext, pkg, nextReady.cookie)
        if (!injectRes.success) {
            WatchdogRuntimeHub.addLog(pkg, "สลับคุกกี้ไม่สำเร็จ: ${injectRes.message}", isError = true)
            return
        }
        AutoexecInstaller.ensureInstalledForPackage(
            packageName = pkg,
            autoLowGraphics = settings.autoLowGraphics,
            autoMuteAudio = settings.autoMuteAudio,
            customUserScript = settings.customUserScript
        )

        val updatedAcc = account.copy(activeVaultEntryId = nextReady.id, savedCookie = nextReady.cookie)
        repository.updateActiveVaultBinding(pkg, nextReady.id, nextReady.cookie)
        syncVaultEntryCategory(
            entryId = nextReady.id,
            newCategory = VaultCategory.FARMING,
            settings = settings,
            assignedPackage = pkg,
            placeId = updatedAcc.placeId
        )
        WatchdogRuntimeHub.addLog(pkg, "สลับคุกกี้ ${nextReady.displayName()} สำเร็จ -> เปิดเข้าเกมใหม่")
        launchCloneSafe(
            account = updatedAcc,
            isAutoRejoin = true,
            settings = settings,
            freeformBounds = freeformBounds,
            rooted = true
        )
    }

    private fun startWorkerSyncLoop() {
        if (workerSyncJob?.isActive == true) return
        workerSyncJob = serviceScope.launch {
            while (isActive) {
                val settings = repository.settingsFlow.first()
                if (settings.deviceMode == DeviceMode.WORKER && settings.isSyncConfigured) {
                    runWorkerSyncTick(settings)
                }
                delay(10_000L)
            }
        }
    }

    private suspend fun runWorkerSyncTick(settings: WatchdogSettings) {
        val deviceId = repository.ensureDeviceId()
        val deviceName = settings.deviceName.ifBlank { "Cloud-01" }
        val rooted = WatchdogRuntimeHub.isRooted.value ?: RootHelper.isRooted().also {
            WatchdogRuntimeHub.setRooted(it)
        }

        // 0. Pull & apply Remote Cloud Config pushed by Master Phone (when followMaster is ON)
        if (settings.followMaster) {
            FirebaseVaultClient.fetchRemoteConfig(settings.firebaseDbUrl, settings.syncPasscode)
                .getOrNull()
                ?.let { remoteCfg ->
                    if (remoteCfg.updatedAtMs > settings.lastAppliedRemoteConfigMs) {
                        val scriptChanged = remoteCfg.customUserScript != settings.customUserScript
                        val optChanged = remoteCfg.autoLowGraphics != settings.autoLowGraphics ||
                            remoteCfg.autoMuteAudio != settings.autoMuteAudio
                        val incomingPlaceId = remoteCfg.defaultPlaceId.filter { it.isDigit() }.take(32)
                        val incomingVipLink = remoteCfg.defaultVipLink.trim().take(512)
                        repository.updateSettings { current ->
                            current.copy(
                                checkIntervalSec = remoteCfg.checkIntervalSec.coerceIn(3, 120),
                                disconnectTimeoutSec = remoteCfg.disconnectTimeoutSec.coerceIn(10, 300),
                                launchDelaySec = remoteCfg.launchDelaySec.coerceIn(1, 60),
                                autoTileWindows = remoteCfg.autoTileWindows,
                                autoLowGraphics = remoteCfg.autoLowGraphics,
                                autoMuteAudio = remoteCfg.autoMuteAudio,
                                customUserScript = remoteCfg.customUserScript,
                                defaultPlaceId = incomingPlaceId.ifBlank { current.defaultPlaceId },
                                defaultVipLink = incomingVipLink.ifBlank { current.defaultVipLink },
                                lastAppliedRemoteConfigMs = remoteCfg.updatedAtMs
                            )
                        }
                        if (incomingPlaceId.isNotBlank() || incomingVipLink.isNotBlank()) {
                            repository.updateAccounts { list ->
                                list.map { acc ->
                                    acc.copy(
                                        placeId = incomingPlaceId.ifBlank { acc.placeId },
                                        vipLink = incomingVipLink.ifBlank { acc.vipLink }
                                    )
                                }
                            }
                        }
                        if (scriptChanged || optChanged) {
                            AutoexecInstaller.installToAllTargets(
                                context = applicationContext,
                                customPaths = settings.customAutoexecPaths,
                                safTreeUris = settings.safTreeUris,
                                autoLowGraphics = remoteCfg.autoLowGraphics,
                                autoMuteAudio = remoteCfg.autoMuteAudio,
                                customUserScript = remoteCfg.customUserScript
                            )
                        }
                        val mapNote = if (incomingPlaceId.isNotBlank()) " (เลขแมพ $incomingPlaceId)" else ""
                        WatchdogRuntimeHub.addLog(
                            "CONFIG",
                            "รับการตั้งค่า/เลขแมพ$mapNote จากเครื่องหลัก (Master) แล้ว"
                        )
                    }
                }
        }

        // 1. Fetch & execute pending remote commands from Master
        val commands = FirebaseVaultClient.fetchCommandsForDevice(
            baseUrl = settings.firebaseDbUrl,
            passcode = settings.syncPasscode,
            deviceId = deviceId,
            deviceName = deviceName
        ).getOrElse {
            WatchdogRuntimeHub.setSyncStatusText("ซิงก์ Firebase ขัดข้อง: ${it.message}")
            return
        }

        for (cmd in commands) {
            when (cmd.action) {
                RemoteCommand.ACTION_DEPLOY_ENTRY -> executeDeployCommand(cmd, settings, deviceName, rooted, deviceId)
                RemoteCommand.ACTION_REMOTE_LOGOUT -> executeRemoteLogoutCommand(cmd, settings)
                RemoteCommand.ACTION_START_ALL -> {
                    WatchdogRuntimeHub.addLog("REMOTE", "ได้รับคำสั่ง Start ทุกจอจากเครื่องหลัก")
                    triggerLaunchAll()
                }
                RemoteCommand.ACTION_STOP_ALL -> {
                    executeRemoteStopAllCommand()
                }
            }
            FirebaseVaultClient.deleteCommand(settings.firebaseDbUrl, settings.syncPasscode, cmd.id)
        }

        // 1b. Consume any transient cookie deliveries pushed on demand for this Worker
        val deliveries = FirebaseVaultClient.fetchDeliveriesForDevice(
            baseUrl = settings.firebaseDbUrl,
            passcode = settings.syncPasscode,
            deviceId = deviceId
        ).getOrDefault(emptyList())
        if (deliveries.isNotEmpty() && rooted) {
            for (entry in deliveries) {
                applyDeliveredEntryToFreeSlot(entry, settings, deviceName)
                FirebaseVaultClient.deleteDelivery(settings.firebaseDbUrl, settings.syncPasscode, deviceId, entry.id)
            }
        }

        // 2. Push Worker slot status snapshot every 10 seconds
        val enabledAccounts = repository.accountsFlow.first().filter { it.enabled }
        val runtimeMap = WatchdogRuntimeHub.runtimeStates.value
        val slotStates = enabledAccounts.map { acc ->
            val rt = runtimeMap[acc.packageName]
            val status = rt?.status ?: CloneStatus.DISCONNECTED
            WorkerSlotState(
                packageName = acc.packageName,
                status = status.name,
                username = rt?.onlineUsername?.ifBlank { null } ?: acc.robloxUsername,
                entryId = acc.activeVaultEntryId,
                placeId = rt?.activePlaceId?.ifBlank { null } ?: acc.placeId,
                lastSeenMs = maxOf(rt?.lastHeartbeatMs ?: 0L, rt?.lastLaunchMs ?: 0L)
            )
        }
        val activeSlots = slotStates.count {
            it.status == CloneStatus.IN_GAME.name ||
                it.status == CloneStatus.WAITING.name ||
                it.status == CloneStatus.KEY_REQUIRED.name
        }
        val freeSlots = (enabledAccounts.size - activeSlots).coerceAtLeast(0)
        // Count how many free slots actually need a fresh account cookie
        val requestedSlots = if (settings.followMaster && rooted) {
            enabledAccounts.count { acc ->
                val st = runtimeMap[acc.packageName]?.status ?: CloneStatus.DISCONNECTED
                val isFree = st != CloneStatus.IN_GAME && st != CloneStatus.WAITING && st != CloneStatus.KEY_REQUIRED
                isFree && !RootHelper.hasRobloSecurityCookie(applicationContext, acc.packageName)
            }
        } else 0

        val snapshot = WorkerStatusSnapshot(
            deviceId = deviceId,
            deviceName = deviceName,
            totalSlots = enabledAccounts.size,
            activeSlots = activeSlots,
            freeSlots = freeSlots,
            requestedSlots = requestedSlots,
            updatedAtMs = System.currentTimeMillis(),
            slotStatuses = slotStates
        )

        FirebaseVaultClient.pushWorkerStatus(
            baseUrl = settings.firebaseDbUrl,
            passcode = settings.syncPasscode,
            snapshot = snapshot
        ).onSuccess {
            val reqPart = if (requestedSlots > 0) " • ขอ $requestedSlots" else ""
            WatchdogRuntimeHub.setSyncStatusText("ซิงก์สำเร็จ ($deviceName • ว่าง $freeSlots/${enabledAccounts.size}$reqPart)")
        }.onFailure { err ->
            WatchdogRuntimeHub.setSyncStatusText("อัปเดตสถานะไม่สำเร็จ: ${err.message}")
        }
    }

    private suspend fun executeDeployCommand(
        cmd: RemoteCommand,
        settings: WatchdogSettings,
        deviceName: String,
        rooted: Boolean,
        deviceId: String
    ) {
        if (!rooted) {
            WatchdogRuntimeHub.addLog("REMOTE", "คำสั่ง Deploy ล้มเหลว: เครื่องนี้ไม่มี Root (su)", isError = true)
            return
        }
        val enabled = repository.accountsFlow.first().filter { it.enabled }
        if (enabled.isEmpty()) {
            WatchdogRuntimeHub.addLog("REMOTE", "ไม่มีจอโคลนที่เปิดใช้งานสำหรับรับ Deploy", isError = true)
            return
        }
        val runtimeMap = WatchdogRuntimeHub.runtimeStates.value
        val targetAcc = if (cmd.targetPackage.isNotBlank()) {
            enabled.firstOrNull { it.packageName == cmd.targetPackage }
        } else {
            enabled.firstOrNull { acc ->
                val st = runtimeMap[acc.packageName]?.status ?: CloneStatus.DISCONNECTED
                acc.activeVaultEntryId.isBlank() &&
                    st != CloneStatus.IN_GAME &&
                    st != CloneStatus.WAITING &&
                    st != CloneStatus.KEY_REQUIRED
            } ?: enabled.firstOrNull { acc ->
                val st = runtimeMap[acc.packageName]?.status ?: CloneStatus.DISCONNECTED
                st == CloneStatus.DISCONNECTED || st == CloneStatus.NEED_VERIFY
            }
        }
        if (targetAcc == null) {
            WatchdogRuntimeHub.addLog("REMOTE", "ไม่มีจอว่างสำหรับ Deploy (${cmd.entryId})", isError = true)
            return
        }

        // Prefer lightweight transient delivery queue first, then fall back to vault snapshot
        val deliveries = FirebaseVaultClient.fetchDeliveriesForDevice(
            settings.firebaseDbUrl, settings.syncPasscode, deviceId
        ).getOrDefault(emptyList())
        var entry = deliveries.firstOrNull { it.id == cmd.entryId }
        if (entry != null) {
            FirebaseVaultClient.deleteDelivery(settings.firebaseDbUrl, settings.syncPasscode, deviceId, entry.id)
        } else {
            val remoteEntries = FirebaseVaultClient.fetchAllAccounts(settings.firebaseDbUrl, settings.syncPasscode)
                .getOrNull()
                ?.also {
                    repository.replaceVaultEntries(it)
                    WatchdogRuntimeHub.setVaultEntries(it)
                }
                ?: repository.vaultEntriesFlow.first()
            entry = remoteEntries.firstOrNull { it.id == cmd.entryId }
        }
        if (entry == null) {
            WatchdogRuntimeHub.addLog("REMOTE", "ไม่พบคุกกี้ที่สั่ง Deploy (${cmd.entryId})", isError = true)
            return
        }

        val injectRes = RootHelper.injectRobloSecurityCookie(applicationContext, targetAcc.packageName, entry.cookie)
        if (!injectRes.success) {
            WatchdogRuntimeHub.addLog("REMOTE", "Inject ล้มเหลว: ${injectRes.message}", isError = true)
            return
        }
        AutoexecInstaller.ensureInstalledForPackage(
            packageName = targetAcc.packageName,
            autoLowGraphics = settings.autoLowGraphics,
            autoMuteAudio = settings.autoMuteAudio,
            customUserScript = settings.customUserScript
        )

        val effectivePlaceId = cmd.placeId.ifBlank { targetAcc.placeId }.ifBlank { settings.defaultPlaceId }
        val effectiveVip = cmd.vipLink.ifBlank { targetAcc.vipLink }.ifBlank { settings.defaultVipLink }
        val updatedAcc = targetAcc.copy(
            activeVaultEntryId = entry.id,
            savedCookie = entry.cookie,
            placeId = effectivePlaceId,
            vipLink = effectiveVip
        )
        repository.updateActiveVaultBinding(targetAcc.packageName, entry.id, entry.cookie)
        syncVaultEntryCategory(
            entryId = entry.id,
            newCategory = VaultCategory.FARMING,
            settings = settings,
            assignedDevice = deviceName,
            assignedPackage = targetAcc.packageName,
            placeId = effectivePlaceId
        )

        val idx = enabled.indexOfFirst { it.packageName == targetAcc.packageName }.coerceAtLeast(0)
        val bounds = RootHelper.computeGridBounds(applicationContext, enabled.size).getOrNull(idx)
        WatchdogRuntimeHub.addLog("REMOTE", "Deploy ${entry.displayName()} -> ${targetAcc.displayLabel}")
        launchCloneSafe(
            account = updatedAcc,
            isAutoRejoin = false,
            settings = settings,
            freeformBounds = bounds,
            rooted = true
        )
    }

    private suspend fun applyDeliveredEntryToFreeSlot(
        entry: VaultAccountEntry,
        settings: WatchdogSettings,
        deviceName: String
    ) {
        val enabled = repository.accountsFlow.first().filter { it.enabled }
        val runtimeMap = WatchdogRuntimeHub.runtimeStates.value
        val targetAcc = enabled.firstOrNull { acc ->
            val st = runtimeMap[acc.packageName]?.status ?: CloneStatus.DISCONNECTED
            st != CloneStatus.IN_GAME && st != CloneStatus.WAITING && st != CloneStatus.KEY_REQUIRED &&
                acc.activeVaultEntryId.isBlank()
        } ?: enabled.firstOrNull { acc ->
            val st = runtimeMap[acc.packageName]?.status ?: CloneStatus.DISCONNECTED
            st == CloneStatus.DISCONNECTED || st == CloneStatus.NEED_VERIFY
        } ?: return

        val injectRes = RootHelper.injectRobloSecurityCookie(applicationContext, targetAcc.packageName, entry.cookie)
        if (!injectRes.success) {
            WatchdogRuntimeHub.addLog("DELIVERY", "ใส่คุกกี้ ${entry.displayName()} ไม่สำเร็จ: ${injectRes.message}", isError = true)
            return
        }
        AutoexecInstaller.ensureInstalledForPackage(
            packageName = targetAcc.packageName,
            autoLowGraphics = settings.autoLowGraphics,
            autoMuteAudio = settings.autoMuteAudio,
            customUserScript = settings.customUserScript
        )

        val effectivePlaceId = entry.placeId.ifBlank { targetAcc.placeId }.ifBlank { settings.defaultPlaceId }
        val effectiveVip = targetAcc.vipLink.ifBlank { settings.defaultVipLink }
        val updatedAcc = targetAcc.copy(
            activeVaultEntryId = entry.id,
            savedCookie = entry.cookie,
            placeId = effectivePlaceId,
            vipLink = effectiveVip
        )
        repository.updateActiveVaultBinding(targetAcc.packageName, entry.id, entry.cookie)
        syncVaultEntryCategory(
            entryId = entry.id,
            newCategory = VaultCategory.FARMING,
            settings = settings,
            assignedDevice = deviceName,
            assignedPackage = targetAcc.packageName,
            placeId = effectivePlaceId
        )

        val idx = enabled.indexOfFirst { it.packageName == targetAcc.packageName }.coerceAtLeast(0)
        val bounds = RootHelper.computeGridBounds(applicationContext, enabled.size).getOrNull(idx)
        WatchdogRuntimeHub.addLog("DELIVERY", "รับคุกกี้ ${entry.displayName()} -> ${targetAcc.displayLabel} (ลบคิวชั่วคราวแล้ว)")
        launchCloneSafe(
            account = updatedAcc,
            isAutoRejoin = false,
            settings = settings,
            freeformBounds = bounds,
            rooted = true
        )
    }

    private suspend fun executeRemoteStopAllCommand() {
        launchAllJob?.cancel()
        launchAllJob = null
        WatchdogRuntimeHub.setLaunchingAll(false)
        val accounts = repository.accountsFlow.first()
        var stopped = 0
        for (acc in accounts) {
            if (RootHelper.forceStopPackage(acc.packageName)) {
                stopped++
            }
            WatchdogRuntimeHub.clearRuntimeAfterLogout(acc.packageName)
        }
        WatchdogRuntimeHub.addLog("REMOTE", "ได้รับคำสั่งปิดทุกจอจากเครื่องหลัก (ปิดแล้ว $stopped จอ)")
        pushOverlayRowsSnapshot()
    }

    private suspend fun executeRemoteLogoutCommand(cmd: RemoteCommand, settings: WatchdogSettings) {
        val accounts = repository.accountsFlow.first()
        val targetAcc = when {
            cmd.targetPackage.isNotBlank() -> accounts.firstOrNull { it.packageName == cmd.targetPackage }
            cmd.entryId.isNotBlank() -> accounts.firstOrNull { it.activeVaultEntryId == cmd.entryId }
            else -> null
        } ?: return

        val entryIdToRelease = cmd.entryId.ifBlank { targetAcc.activeVaultEntryId }
        RootHelper.forceStopAndClearCookie(applicationContext, targetAcc.packageName)
        repository.updateActiveVaultBinding(targetAcc.packageName, "", "")
        WatchdogRuntimeHub.clearRuntimeAfterLogout(targetAcc.packageName)
        if (entryIdToRelease.isNotBlank()) {
            syncVaultEntryCategory(
                entryId = entryIdToRelease,
                newCategory = VaultCategory.READY,
                settings = settings,
                assignedPackage = "",
                clearAssignedDevice = true
            )
            lastSyncedFarmingIds.remove(entryIdToRelease)
        }
        WatchdogRuntimeHub.addLog("REMOTE", "สั่งล็อกเอาต์ ${targetAcc.displayLabel} และคืนจอว่างแล้ว")
        pushOverlayRowsSnapshot()
    }

    private suspend fun syncVaultEntryCategory(
        entryId: String,
        newCategory: VaultCategory,
        settings: WatchdogSettings,
        assignedDevice: String = settings.deviceName.ifBlank { "Cloud-01" },
        assignedPackage: String = "",
        placeId: String = "",
        clearAssignedDevice: Boolean = false
    ) {
        if (newCategory == VaultCategory.FARMING && lastSyncedFarmingIds.contains(entryId)) return
        val now = System.currentTimeMillis()
        var updatedEntry: VaultAccountEntry? = null
        repository.updateVaultEntries { list ->
            list.map { item ->
                if (item.id == entryId) {
                    val next = item.copy(
                        category = newCategory,
                        assignedDevice = if (clearAssignedDevice) "" else assignedDevice,
                        assignedPackage = assignedPackage,
                        placeId = placeId.ifBlank { item.placeId },
                        updatedAtMs = now
                    )
                    updatedEntry = next
                    next
                } else item
            }
        }
        val currentList = repository.vaultEntriesFlow.first()
        WatchdogRuntimeHub.setVaultEntries(currentList)
        val entryToPush = updatedEntry
        if (entryToPush != null && settings.isSyncConfigured) {
            FirebaseVaultClient.upsertAccount(settings.firebaseDbUrl, settings.syncPasscode, entryToPush)
                .onSuccess {
                    if (newCategory == VaultCategory.FARMING) lastSyncedFarmingIds.add(entryId)
                    else lastSyncedFarmingIds.remove(entryId)
                }
        }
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
