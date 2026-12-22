package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.iceCreamDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "ice_cream_prefs"
)

/**
 * Local-only DataStore persistence for watchdog settings, custom Lua scripts,
 * and clone account records (including local saved cookie requested by user).
 * Strictly local — zero external network transmission.
 */
class AppPreferencesRepository(private val context: Context) {

    private object Keys {
        val CHECK_INTERVAL_SEC = intPreferencesKey("check_interval_sec")
        val DISCONNECT_TIMEOUT_SEC = intPreferencesKey("disconnect_timeout_sec")
        val LAUNCH_DELAY_SEC = intPreferencesKey("launch_delay_sec")
        val CHECK_METHOD = stringPreferencesKey("check_method")
        val COPY_FORMAT = stringPreferencesKey("copy_format")
        val CUSTOM_AUTOEXEC_PATHS = stringPreferencesKey("custom_autoexec_paths_json")
        val SAF_TREE_URIS = stringPreferencesKey("saf_tree_uris_json")
        val ENABLE_OVERLAY = booleanPreferencesKey("enable_overlay")
        val AUTO_TILE_WINDOWS = booleanPreferencesKey("auto_tile_windows")
        val AUTO_LOW_GRAPHICS = booleanPreferencesKey("auto_low_graphics")
        val AUTO_MUTE_AUDIO = booleanPreferencesKey("auto_mute_audio")
        val CUSTOM_USER_SCRIPT = stringPreferencesKey("custom_user_script")
        val CLONE_ACCOUNTS = stringPreferencesKey("clone_accounts_json")
    }

    val settingsFlow: Flow<WatchdogSettings> = context.iceCreamDataStore.data.map { prefs ->
        readSettingsFromPrefs(prefs)
    }

    val accountsFlow: Flow<List<CloneAccount>> = context.iceCreamDataStore.data.map { prefs ->
        parseAccounts(prefs[Keys.CLONE_ACCOUNTS])
    }

    suspend fun updateSettings(transform: (WatchdogSettings) -> WatchdogSettings) {
        context.iceCreamDataStore.edit { prefs ->
            val current = readSettingsFromPrefs(prefs)
            val updated = transform(current)
            prefs[Keys.CHECK_INTERVAL_SEC] = updated.checkIntervalSec.coerceIn(3, 120)
            prefs[Keys.DISCONNECT_TIMEOUT_SEC] = updated.disconnectTimeoutSec.coerceIn(10, 300)
            prefs[Keys.LAUNCH_DELAY_SEC] = updated.launchDelaySec.coerceIn(1, 60)
            prefs[Keys.CHECK_METHOD] = updated.checkMethod.storageKey
            prefs[Keys.COPY_FORMAT] = updated.copyFormat.storageKey
            prefs[Keys.CUSTOM_AUTOEXEC_PATHS] = encodeStringList(updated.customAutoexecPaths.distinct())
            prefs[Keys.SAF_TREE_URIS] = encodeStringList(updated.safTreeUris.distinct())
            prefs[Keys.ENABLE_OVERLAY] = updated.enableOverlay
            prefs[Keys.AUTO_TILE_WINDOWS] = updated.autoTileWindows
            prefs[Keys.AUTO_LOW_GRAPHICS] = updated.autoLowGraphics
            prefs[Keys.AUTO_MUTE_AUDIO] = updated.autoMuteAudio
            prefs[Keys.CUSTOM_USER_SCRIPT] = updated.customUserScript
        }
    }

    suspend fun updateAccounts(transform: (List<CloneAccount>) -> List<CloneAccount>) {
        context.iceCreamDataStore.edit { prefs ->
            val current = parseAccounts(prefs[Keys.CLONE_ACCOUNTS])
            val updated = transform(current)
            prefs[Keys.CLONE_ACCOUNTS] = encodeAccounts(updated)
        }
    }

    suspend fun updateSavedCookie(packageName: String, cookie: String) {
        context.iceCreamDataStore.edit { prefs ->
            val current = parseAccounts(prefs[Keys.CLONE_ACCOUNTS])
            val updated = current.map { acc ->
                if (acc.packageName == packageName) {
                    acc.copy(savedCookie = cookie.trim())
                } else acc
            }
            prefs[Keys.CLONE_ACCOUNTS] = encodeAccounts(updated)
        }
    }

    suspend fun updateSavedCookiesBatch(extractedByPackage: Map<String, String>) {
        if (extractedByPackage.isEmpty()) return
        context.iceCreamDataStore.edit { prefs ->
            val current = parseAccounts(prefs[Keys.CLONE_ACCOUNTS])
            val updated = current.map { acc ->
                val cookie = extractedByPackage[acc.packageName]
                if (!cookie.isNullOrBlank()) acc.copy(savedCookie = cookie.trim()) else acc
            }
            prefs[Keys.CLONE_ACCOUNTS] = encodeAccounts(updated)
        }
    }

    suspend fun updateKnownUsername(packageName: String, username: String, userId: String) {
        if (username.isBlank() && userId.isBlank()) return
        context.iceCreamDataStore.edit { prefs ->
            val current = parseAccounts(prefs[Keys.CLONE_ACCOUNTS])
            var changed = false
            val updated = current.map { acc ->
                if (acc.packageName == packageName) {
                    val newUser = username.ifBlank { acc.robloxUsername }
                    val newId = userId.ifBlank { acc.robloxUserId }
                    if (newUser != acc.robloxUsername || newId != acc.robloxUserId) {
                        changed = true
                        acc.copy(robloxUsername = newUser, robloxUserId = newId)
                    } else acc
                } else acc
            }
            if (changed) {
                prefs[Keys.CLONE_ACCOUNTS] = encodeAccounts(updated)
            }
        }
    }

    private fun readSettingsFromPrefs(prefs: Preferences): WatchdogSettings {
        return WatchdogSettings(
            checkIntervalSec = (prefs[Keys.CHECK_INTERVAL_SEC] ?: 10).coerceIn(3, 120),
            disconnectTimeoutSec = (prefs[Keys.DISCONNECT_TIMEOUT_SEC] ?: 40).coerceIn(10, 300),
            launchDelaySec = (prefs[Keys.LAUNCH_DELAY_SEC] ?: 5).coerceIn(1, 60),
            checkMethod = CheckMethod.fromKey(prefs[Keys.CHECK_METHOD]),
            customAutoexecPaths = parseStringList(prefs[Keys.CUSTOM_AUTOEXEC_PATHS]),
            safTreeUris = parseStringList(prefs[Keys.SAF_TREE_URIS]),
            copyFormat = CookieCopyFormat.fromKey(prefs[Keys.COPY_FORMAT]),
            enableOverlay = prefs[Keys.ENABLE_OVERLAY] ?: true,
            autoTileWindows = prefs[Keys.AUTO_TILE_WINDOWS] ?: true,
            autoLowGraphics = prefs[Keys.AUTO_LOW_GRAPHICS] ?: true,
            autoMuteAudio = prefs[Keys.AUTO_MUTE_AUDIO] ?: true,
            customUserScript = prefs[Keys.CUSTOM_USER_SCRIPT] ?: ""
        )
    }

    private fun parseStringList(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val item = arr.optString(i).trim()
                    if (item.isNotEmpty()) add(item)
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun encodeStringList(list: List<String>): String {
        val arr = JSONArray()
        list.forEach { arr.put(it) }
        return arr.toString()
    }

    private fun parseAccounts(raw: String?): List<CloneAccount> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val pkg = obj.optString("packageName").trim()
                    if (pkg.isEmpty()) continue
                    add(
                        CloneAccount(
                            packageName = pkg,
                            displayLabel = obj.optString("displayLabel", pkg),
                            robloxUsername = obj.optString("robloxUsername", ""),
                            robloxUserId = obj.optString("robloxUserId", ""),
                            placeId = obj.optString("placeId", ""),
                            vipLink = obj.optString("vipLink", ""),
                            savedCookie = obj.optString("savedCookie", ""),
                            enabled = obj.optBoolean("enabled", true),
                            selectedForBatch = obj.optBoolean("selectedForBatch", false)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun encodeAccounts(accounts: List<CloneAccount>): String {
        val arr = JSONArray()
        accounts.forEach { acc ->
            val obj = JSONObject().apply {
                put("packageName", acc.packageName)
                put("displayLabel", acc.displayLabel)
                put("robloxUsername", acc.robloxUsername)
                put("robloxUserId", acc.robloxUserId)
                put("placeId", acc.placeId)
                put("vipLink", acc.vipLink)
                put("savedCookie", acc.savedCookie)
                put("enabled", acc.enabled)
                put("selectedForBatch", acc.selectedForBatch)
            }
            arr.put(obj)
        }
        return arr.toString()
    }
}
