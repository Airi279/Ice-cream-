package com.example.data

enum class CheckMethod(val storageKey: String) {
    HEARTBEAT("heartbeat"),
    PROCESS("process"),
    HYBRID("hybrid");

    companion object {
        fun fromKey(key: String?): CheckMethod =
            entries.firstOrNull { it.storageKey == key } ?: HYBRID
    }
}

enum class CloneStatus {
    IN_GAME,
    WAITING,
    DISCONNECTED
}

enum class CookieCopyFormat(val storageKey: String) {
    COOKIE_ONLY("cookie"),
    USER_AND_COOKIE("user_cookie");

    companion object {
        fun fromKey(key: String?): CookieCopyFormat =
            entries.firstOrNull { it.storageKey == key } ?: COOKIE_ONLY
    }
}

data class CloneAccount(
    val packageName: String,
    val displayLabel: String = packageName,
    val robloxUsername: String = "",
    val robloxUserId: String = "",
    val placeId: String = "",
    val vipLink: String = "",
    val savedCookie: String = "",
    val enabled: Boolean = true,
    val selectedForBatch: Boolean = false
)

data class CloneRuntimeState(
    val packageName: String,
    val status: CloneStatus = CloneStatus.DISCONNECTED,
    val onlineUsername: String = "",
    val onlineUserId: String = "",
    val activePlaceId: String = "",
    val jobId: String = "",
    val lastHeartbeatMs: Long = 0L,
    val lastLaunchMs: Long = 0L,
    val processRunning: Boolean = false,
    val rejoinCount: Int = 0
)

data class WatchdogSettings(
    val checkIntervalSec: Int = 10,
    val disconnectTimeoutSec: Int = 40,
    val launchDelaySec: Int = 5,
    val checkMethod: CheckMethod = CheckMethod.HYBRID,
    val customAutoexecPaths: List<String> = emptyList(),
    val safTreeUris: List<String> = emptyList(),
    val copyFormat: CookieCopyFormat = CookieCopyFormat.COOKIE_ONLY,
    val enableOverlay: Boolean = true,
    val autoTileWindows: Boolean = true,
    val autoLowGraphics: Boolean = true,
    val autoMuteAudio: Boolean = true,
    val customUserScript: String = ""
)

data class AutoexecFolderInfo(
    val executorName: String,
    val path: String,
    val exists: Boolean,
    val scriptInstalled: Boolean,
    val customScriptInstalled: Boolean = false,
    val isCustom: Boolean = false,
    val safUri: String? = null
)

data class HeartbeatPayload(
    val packageName: String,
    val username: String,
    val userId: String,
    val placeId: String,
    val jobId: String,
    val receivedAtMs: Long = System.currentTimeMillis()
)

data class RejoinEventLog(
    val id: Long,
    val timestampMs: Long,
    val packageName: String,
    val message: String,
    val isError: Boolean = false
)

data class CookieBatchResult(
    val extractedCount: Int,
    val failedPackages: List<String>,
    val clipboardText: String,
    val extractedByPackage: Map<String, String> = emptyMap()
)

data class CookieInjectResult(
    val success: Boolean,
    val message: String
)

data class AutoexecInstallResult(
    val successCount: Int,
    val failedTargets: List<String>,
    val updatedFolders: List<AutoexecFolderInfo>
)

data class WindowTileResult(
    val success: Boolean,
    val tiledCount: Int,
    val message: String
)
