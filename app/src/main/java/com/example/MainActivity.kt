package com.example

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.ManageAccounts
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.ManageAccounts
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.system.AutoexecInstaller
import com.example.ui.MainViewModel
import com.example.ui.components.CaramelPillButton
import com.example.ui.components.FloatingSundaeNavBar
import com.example.ui.components.SundaeNavItem
import com.example.ui.screens.AccountsScreen
import com.example.ui.screens.RejoinMonitorScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.BgChocolateSoft
import com.example.ui.theme.BgObsidian
import com.example.ui.theme.CaramelLight
import com.example.ui.theme.CloneRejoinTheme
import com.example.ui.theme.SurfaceSlate
import com.example.ui.theme.SurfaceSlateHigh
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

private enum class AppTab(val labelRes: Int) {
    REJOIN(R.string.tab_rejoin),
    SETTINGS(R.string.tab_settings),
    ACCOUNTS(R.string.tab_accounts)
}

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            CloneRejoinTheme {
                IceCreamRootApp(viewModel = viewModel)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshPermissionStates()
    }
}

@Composable
private fun IceCreamRootApp(viewModel: MainViewModel) {
    val context = LocalContext.current
    var currentTab by rememberSaveable { mutableStateOf(AppTab.REJOIN) }
    val snackbarHostState = remember { SnackbarHostState() }

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    val isWatchdogRunning by viewModel.isWatchdogRunning.collectAsStateWithLifecycle()
    val isServerRunning by viewModel.isServerRunning.collectAsStateWithLifecycle()
    val isRooted by viewModel.isRooted.collectAsStateWithLifecycle()
    val isLaunchingAll by viewModel.isLaunchingAll.collectAsStateWithLifecycle()
    val runtimeStates by viewModel.runtimeStates.collectAsStateWithLifecycle()
    val logs by viewModel.logs.collectAsStateWithLifecycle()
    val activeCheckLabel by viewModel.activeCheckLabel.collectAsStateWithLifecycle()
    val activeCheckTimeMs by viewModel.activeCheckTimeMs.collectAsStateWithLifecycle()
    val isOverlayShowing by viewModel.isOverlayShowing.collectAsStateWithLifecycle()
    val nowMs by viewModel.nowMs.collectAsStateWithLifecycle()
    val autoexecFolders by viewModel.autoexecFolders.collectAsStateWithLifecycle()
    val hasAllFilesAccess by viewModel.hasAllFilesAccess.collectAsStateWithLifecycle()
    val hasOverlayPermission by viewModel.hasOverlayPermission.collectAsStateWithLifecycle()
    val hasNotificationPermission by viewModel.hasNotificationPermission.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()

    var permissionDialogDismissed by rememberSaveable { mutableStateOf(false) }

    val runStartAndMinimize: () -> Unit = {
        val started = viewModel.startAndLaunchAll()
        if (started) {
            (context as? Activity)?.moveTaskToBack(true)
        }
    }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        viewModel.refreshPermissionStates()
        runStartAndMinimize()
    }

    val autoNotifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        viewModel.refreshPermissionStates()
    }

    val safTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            viewModel.addSafTreeUri(uri)
        }
    }

    val allFilesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.refreshPermissionStates()
    }

    val overlaySettingsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.refreshPermissionStates()
    }

    LaunchedEffect(Unit) {
        viewModel.snackbarMessage.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    BackHandler(enabled = currentTab != AppTab.REJOIN) {
        currentTab = AppTab.REJOIN
    }

    val handleToggleWatchdog: () -> Unit = {
        if (isWatchdogRunning) {
            viewModel.toggleWatchdog()
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                runStartAndMinimize()
            }
        } else {
            runStartAndMinimize()
        }
    }

    val navItems = listOf(
        SundaeNavItem(
            label = stringResource(R.string.tab_rejoin),
            selectedIcon = Icons.Rounded.Refresh,
            unselectedIcon = Icons.Outlined.Refresh,
            tag = "nav_tab_rejoin"
        ),
        SundaeNavItem(
            label = stringResource(R.string.tab_settings),
            selectedIcon = Icons.Rounded.Settings,
            unselectedIcon = Icons.Outlined.Settings,
            tag = "nav_tab_settings"
        ),
        SundaeNavItem(
            label = stringResource(R.string.tab_accounts),
            selectedIcon = Icons.Rounded.ManageAccounts,
            unselectedIcon = Icons.Outlined.ManageAccounts,
            tag = "nav_tab_accounts"
        )
    )

    // Full-bleed edge-to-edge Dark Chocolate Gradient Canvas (#160D09 -> #22130D -> #2A1811)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        BgObsidian,
                        BgChocolateSoft,
                        SurfaceSlate.copy(alpha = 0.85f)
                    )
                )
            )
    ) {
        Crossfade(
            targetState = currentTab,
            label = "main_tab_crossfade",
            modifier = Modifier.fillMaxSize()
        ) { tab ->
            when (tab) {
                AppTab.REJOIN -> RejoinMonitorScreen(
                    accounts = accounts,
                    runtimeStates = runtimeStates,
                    settings = settings,
                    isWatchdogRunning = isWatchdogRunning,
                    isServerRunning = isServerRunning,
                    isRooted = isRooted,
                    isLaunchingAll = isLaunchingAll,
                    activeCheckLabel = activeCheckLabel,
                    activeCheckTimeMs = activeCheckTimeMs,
                    isOverlayShowing = isOverlayShowing,
                    logs = logs,
                    nowMs = nowMs,
                    onToggleWatchdog = handleToggleWatchdog,
                    onRejoinSingle = viewModel::rejoinSingle,
                    onRefreshRoot = viewModel::refreshRootStatus,
                    onClearLogs = viewModel::clearLogs,
                    onGoToAccounts = { currentTab = AppTab.ACCOUNTS }
                )

                AppTab.SETTINGS -> SettingsScreen(
                    settings = settings,
                    autoexecFolders = autoexecFolders,
                    hasAllFilesAccess = hasAllFilesAccess,
                    hasOverlayPermission = hasOverlayPermission,
                    isBusy = isBusy,
                    onCheckIntervalChange = viewModel::updateCheckInterval,
                    onDisconnectTimeoutChange = viewModel::updateDisconnectTimeout,
                    onLaunchDelayChange = viewModel::updateLaunchDelay,
                    onCheckMethodChange = viewModel::updateCheckMethod,
                    onEnableOverlayChange = viewModel::updateEnableOverlay,
                    onAutoTileWindowsChange = viewModel::updateAutoTileWindows,
                    onAutoLowGraphicsChange = viewModel::updateAutoLowGraphics,
                    onAutoMuteAudioChange = viewModel::updateAutoMuteAudio,
                    onCustomScriptChange = viewModel::updateCustomUserScript,
                    onApplyOptimizerNow = viewModel::applyRobloxOptimizerNow,
                    onRequestOverlayPermission = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                            val intent = Intent(
                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:${context.packageName}")
                            )
                            overlaySettingsLauncher.launch(intent)
                        }
                    },
                    onRequestAllFilesAccess = {
                        allFilesLauncher.launch(AutoexecInstaller.buildAllFilesSettingsIntent(context))
                    },
                    onPickSafFolder = { safTreeLauncher.launch(null) },
                    onAddCustomPath = viewModel::addCustomAutoexecPath,
                    onRemoveCustomPath = viewModel::removeCustomAutoexecPath,
                    onRemoveSafUri = viewModel::removeSafTreeUri,
                    onRefreshFolders = viewModel::refreshAutoexecFolders,
                    onInstallAutoexec = viewModel::installAutoexecScript,
                    onCopyLuaScript = viewModel::copyLuaScriptToClipboard
                )

                AppTab.ACCOUNTS -> AccountsScreen(
                    accounts = accounts,
                    copyFormat = settings.copyFormat,
                    isBusy = isBusy,
                    onScanClones = { viewModel.scanRobloxClones(autoTriggered = false) },
                    onToggleSelectAll = viewModel::toggleSelectAll,
                    onToggleSelection = viewModel::toggleAccountSelection,
                    onToggleEnabled = viewModel::toggleAccountEnabled,
                    onUpdateTarget = viewModel::updateAccountTarget,
                    onBatchUpdateTarget = viewModel::batchUpdateTarget,
                    onCopyFormatChange = viewModel::updateCopyFormat,
                    onExtractSelectedCookies = viewModel::extractAndCopySelectedCookies,
                    onExtractSingleCookie = viewModel::extractSingleCookieToAccount,
                    onInjectCookieAndSave = viewModel::injectCookieAndSave,
                    onBatchInjectCookies = viewModel::batchInjectCookiesAndSave,
                    onCopyCleanCookies = viewModel::copyCleanCookies,
                    onClearSavedCookie = viewModel::clearSavedCookie,
                    onCopySingleCookie = viewModel::copySingleCookie,
                    onRemoveAccount = viewModel::removeAccount
                )
            }
        }

        // Floating Snackbar positioned above floating bottom nav bar
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 86.dp, start = 16.dp, end = 16.dp)
        ) { data ->
            Snackbar(
                snackbarData = data,
                shape = RoundedCornerShape(18.dp),
                containerColor = SurfaceSlateHigh,
                contentColor = TextPrimary
            )
        }

        // Floating Rounded Dark Chocolate Navigation Bar with Circular Caramel Indicator
        FloatingSundaeNavBar(
            items = navItems,
            selectedIndex = currentTab.ordinal,
            onSelect = { index -> currentTab = AppTab.entries[index] },
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }

    // Auto-prompt missing permissions on app launch; each button and the whole dialog vanish once granted
    val missingAnyPermission = !hasNotificationPermission || !hasOverlayPermission || !hasAllFilesAccess
    if (missingAnyPermission && !permissionDialogDismissed) {
        AutoPermissionDialog(
            needsNotification = !hasNotificationPermission,
            needsOverlay = !hasOverlayPermission,
            needsAllFiles = !hasAllFilesAccess,
            onRequestNotification = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    autoNotifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            },
            onRequestOverlay = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    val intent = Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:${context.packageName}")
                    )
                    overlaySettingsLauncher.launch(intent)
                }
            },
            onRequestAllFiles = {
                allFilesLauncher.launch(AutoexecInstaller.buildAllFilesSettingsIntent(context))
            },
            onDismiss = { permissionDialogDismissed = true }
        )
    }
}

@Composable
private fun AutoPermissionDialog(
    needsNotification: Boolean,
    needsOverlay: Boolean,
    needsAllFiles: Boolean,
    onRequestNotification: () -> Unit,
    onRequestOverlay: () -> Unit,
    onRequestAllFiles: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceSlate,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Security,
                    contentDescription = null,
                    tint = CaramelLight
                )
                Text(
                    text = "อนุญาตสิทธิ์ที่จำเป็น",
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "กดอนุญาตด้านล่างเพื่อให้แอปทำงานอัตโนมัติได้ครบ พอให้สิทธิ์แล้วปุ่มจะหายไปเองครับ",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                if (needsNotification) {
                    PermissionActionRow(
                        icon = Icons.Outlined.Notifications,
                        title = "สิทธิ์แจ้งเตือน (Notifications)",
                        subtitle = "จำเป็นสำหรับระบบเฝ้าดูเบื้องหลัง",
                        buttonText = "อนุญาต",
                        tag = "auto_grant_notif_button",
                        onClick = onRequestNotification
                    )
                }
                if (needsOverlay) {
                    PermissionActionRow(
                        icon = Icons.Outlined.Layers,
                        title = "สิทธิ์หน้าต่างลอย (Overlay)",
                        subtitle = "แสดงแถบสถานะไอดีเล็กๆ บนจอเกม",
                        buttonText = "อนุญาต",
                        tag = "auto_grant_overlay_button",
                        onClick = onRequestOverlay
                    )
                }
                if (needsAllFiles) {
                    PermissionActionRow(
                        icon = Icons.Outlined.FolderOpen,
                        title = "สิทธิ์เข้าถึงไฟล์ทั้งหมด (All Files)",
                        subtitle = "วางสคริปต์ Autoexec ให้อัตโนมัติ",
                        buttonText = "อนุญาต",
                        tag = "auto_grant_storage_button",
                        onClick = onRequestAllFiles
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.testTag("auto_permission_later_button")) {
                Text("ไว้ทีหลัง", color = TextSecondary)
            }
        }
    )
}

@Composable
private fun PermissionActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    buttonText: String,
    tag: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = AmberContainer,
        border = BorderStroke(1.dp, AmberWarning.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = AmberWarning,
                    modifier = Modifier.size(20.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = TextPrimary
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }
            CaramelPillButton(
                text = buttonText,
                onClick = onClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag(tag)
            )
        }
    }
}

