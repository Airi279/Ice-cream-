package com.example.system

import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import com.example.data.CloneAccount

object RobloxLauncher {

    private val PLACE_ID_REGEX = Regex("""(?:games/|placeId=)(\d+)""", RegexOption.IGNORE_CASE)
    private val LINK_CODE_REGEX = Regex("""(?:privateServerLinkCode|linkCode)=([A-Za-z0-9_-]+)""", RegexOption.IGNORE_CASE)
    private val DIGITS_ONLY_REGEX = Regex("""^\d+$""")

    /**
     * Scans all installed applications whose packageName starts with "com.roblox".
     */
    fun scanInstalledClones(context: Context): List<CloneAccount> {
        val pm = context.packageManager
        val packages = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.getInstalledApplications(0)
        }

        return packages
            .filter { it.packageName.startsWith("com.roblox", ignoreCase = true) }
            .sortedBy { it.packageName.lowercase() }
            .map { appInfo ->
                val label = runCatching { pm.getApplicationLabel(appInfo).toString() }
                    .getOrDefault(appInfo.packageName)
                CloneAccount(
                    packageName = appInfo.packageName,
                    displayLabel = label,
                    enabled = true,
                    selectedForBatch = false
                )
            }
    }

    /**
     * Extracts numeric Place ID from raw ID, place URL, or VIP link.
     */
    fun extractPlaceId(placeIdInput: String, vipLinkInput: String): String {
        val trimmedPlace = placeIdInput.trim()
        if (DIGITS_ONLY_REGEX.matches(trimmedPlace)) return trimmedPlace

        PLACE_ID_REGEX.find(trimmedPlace)?.groupValues?.getOrNull(1)?.let { return it }
        PLACE_ID_REGEX.find(vipLinkInput.trim())?.groupValues?.getOrNull(1)?.let { return it }
        return ""
    }

    /**
     * Extracts VIP/Private server link code if present.
     */
    fun extractLinkCode(vipLinkInput: String): String {
        val raw = vipLinkInput.trim()
        if (raw.isEmpty()) return ""
        return LINK_CODE_REGEX.find(raw)?.groupValues?.getOrNull(1).orEmpty()
    }

    /**
     * Builds the deep-link URI roblox://experiences/start?placeId={placeId}
     * (and optional private server linkCode).
     */
    fun buildLaunchUri(account: CloneAccount): Uri? {
        val placeId = extractPlaceId(account.placeId, account.vipLink)
        if (placeId.isEmpty()) return null
        val linkCode = extractLinkCode(account.vipLink)
        val uriString = buildString {
            append("roblox://experiences/start?placeId=")
            append(placeId)
            if (linkCode.isNotEmpty()) {
                append("&linkCode=")
                append(linkCode)
            }
        }
        return Uri.parse(uriString)
    }

    /**
     * Launches strictly the target clone package using setPackage(packageName).
     * When freeformBounds is provided and rooted, launches in freeform window mode fitted to the grid tile.
     */
    fun launchClone(
        context: Context,
        account: CloneAccount,
        freeformBounds: Rect? = null,
        useRootFreeform: Boolean = false
    ): Result<String> {
        return runCatching {
            val uri = buildLaunchUri(account)

            // Prefer root freeform launch when tiling is enabled for reliable multi-window sizing
            if (useRootFreeform && freeformBounds != null) {
                val targetUriStr = uri?.toString()
                val cmd = if (targetUriStr != null) {
                    "am start --windowingMode 5 -a android.intent.action.VIEW -d '$targetUriStr' -p '${account.packageName}'"
                } else {
                    "monkey -p '${account.packageName}' -c android.intent.category.LAUNCHER 1"
                }
                val res = RootHelper.runSuCommand(cmd, timeoutSec = 8L)
                if (res.exitCode == 0) {
                    RootHelper.resizePackageTaskBounds(account.packageName, freeformBounds)
                    return@runCatching if (uri != null) {
                        "สั่งเปิด (Freeform) ${account.packageName} -> Place ${extractPlaceId(account.placeId, account.vipLink)}"
                    } else {
                        "สั่งเปิด (Freeform) ${account.packageName}"
                    }
                }
            }

            val intent = if (uri != null) {
                Intent(Intent.ACTION_VIEW, uri).apply {
                    setPackage(account.packageName)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                }
            } else {
                context.packageManager.getLaunchIntentForPackage(account.packageName)?.apply {
                    setPackage(account.packageName)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                } ?: error("ไม่พบแอป ${account.packageName} ในเครื่อง")
            }

            val optionsBundle = if (freeformBounds != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                ActivityOptions.makeBasic().setLaunchBounds(freeformBounds).toBundle()
            } else null

            if (optionsBundle != null) {
                context.startActivity(intent, optionsBundle)
            } else {
                context.startActivity(intent)
            }

            if (uri != null) {
                "สั่งเปิด ${account.packageName} -> Place ${extractPlaceId(account.placeId, account.vipLink)}"
            } else {
                "สั่งเปิดหน้าหลัก ${account.packageName} (ยังไม่ได้ระบุ Place ID)"
            }
        }
    }
}
