package com.example.system

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.Settings
import com.example.data.AutoexecFolderInfo
import com.example.data.AutoexecInstallResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

object AutoexecInstaller {

    const val SCRIPT_FILE_NAME = "rejoin_heartbeat.lua"
    const val CUSTOM_SCRIPT_FILE_NAME = "ice_cream_custom.lua"

    private data class KnownExecutor(val name: String, val paths: List<String>)

    private val KNOWN_EXECUTORS = listOf(
        KnownExecutor(
            name = "Delta",
            paths = listOf(
                "/storage/emulated/0/Delta/Autoexec",
                "/storage/emulated/0/Delta/autoexec"
            )
        ),
        KnownExecutor(
            name = "Codex",
            paths = listOf(
                "/storage/emulated/0/Codex/Autoexec",
                "/storage/emulated/0/Codex/autoexec"
            )
        ),
        KnownExecutor(
            name = "Arceus X",
            paths = listOf(
                "/storage/emulated/0/Arceus X/Autoexec",
                "/storage/emulated/0/Arceus X/autoexec",
                "/storage/emulated/0/ArceusX/Autoexec"
            )
        ),
        KnownExecutor(
            name = "Fluxus",
            paths = listOf(
                "/storage/emulated/0/Fluxus/Autoexec",
                "/storage/emulated/0/Fluxus/autoexec"
            )
        ),
        KnownExecutor(
            name = "Hydrogen",
            paths = listOf(
                "/storage/emulated/0/Hydrogen/Autoexec",
                "/storage/emulated/0/Hydrogen/autoexec"
            )
        ),
        KnownExecutor(
            name = "VegaX",
            paths = listOf(
                "/storage/emulated/0/VegaX/Autoexec",
                "/storage/emulated/0/VegaX/autoexec",
                "/storage/emulated/0/Vega X/Autoexec"
            )
        )
    )

    fun buildHeartbeatLuaScript(
        autoLowGraphics: Boolean = true,
        autoMuteAudio: Boolean = true
    ): String {
        val optimizerBlock = buildString {
            if (autoLowGraphics || autoMuteAudio) {
                appendLine("        -- ice Cream Auto Optimizer")
                appendLine("        pcall(function()")
                appendLine("            local ugs = UserSettings():GetService(\"UserGameSettings\")")
                if (autoLowGraphics) {
                    appendLine("            ugs.SavedQualityLevel = Enum.SavedQualitySetting.QualityLevel1")
                    appendLine("            settings().Rendering.QualityLevel = Enum.QualityLevel.Level01")
                    appendLine("            local Lighting = game:GetService(\"Lighting\")")
                    appendLine("            Lighting.GlobalShadows = false")
                    appendLine("            Lighting.FogEnd = 9e9")
                    appendLine("            for _, v in ipairs(Lighting:GetChildren()) do")
                    appendLine("                if v:IsA(\"PostEffect\") then v.Enabled = false end")
                    appendLine("            end")
                    appendLine("            pcall(function() game:GetService(\"Workspace\").Terrain.WaterWaveSize = 0 end)")
                }
                if (autoMuteAudio) {
                    appendLine("            ugs.MasterVolume = 0")
                    appendLine("            pcall(function()")
                    appendLine("                local SoundService = game:GetService(\"SoundService\")")
                    appendLine("                SoundService.RespectFilteringEnabled = true")
                    appendLine("            end)")
                }
                appendLine("        end)")
            }
        }

        return """
        -- ice Cream - Local Heartbeat & Auto Optimizer Script (Port 8080)
        -- 100% Local Loopback (127.0.0.1) | No External Network Calls
        if getgenv()._ICE_CREAM_HB_RUNNING then return end
        getgenv()._ICE_CREAM_HB_RUNNING = true

        local function clone_gate()
            repeat
                task.wait(0.5)
            until game:IsLoaded()

            local Players = game:GetService("Players")
            local localPlayer = Players.LocalPlayer
            while not localPlayer do
                task.wait(0.5)
                localPlayer = Players.LocalPlayer
            end
            return localPlayer
        end

        local HttpService = game:GetService("HttpService")
        local req = (syn and syn.request)
            or (http and http.request)
            or http_request
            or request

        local localPlayer = clone_gate()
$optimizerBlock
        if not req then
            warn("[ice Cream] Executor does not expose HTTP request function")
            getgenv()._ICE_CREAM_HB_RUNNING = false
            return
        end

        local ENDPOINT = "http://127.0.0.1:8080/heartbeat"
        local INTERVAL = 5

        local function getPackageName()
            local ok, val = pcall(function()
                return getgenv().CLONE_PACKAGE_NAME or ""
            end)
            if ok and type(val) == "string" and val ~= "" then
                return val
            end
            return ""
        end

        task.spawn(function()
            while getgenv()._ICE_CREAM_HB_RUNNING do
                pcall(function()
                    local payload = HttpService:JSONEncode({
                        packageName = getPackageName(),
                        username = localPlayer.Name,
                        userId = tostring(localPlayer.UserId),
                        placeId = tostring(game.PlaceId),
                        jobId = tostring(game.JobId)
                    })

                    req({
                        Url = ENDPOINT,
                        Method = "POST",
                        Headers = {
                            ["Content-Type"] = "application/json"
                        },
                        Body = payload
                    })
                end)
                task.wait(INTERVAL)
            end
        end)
        """.trimIndent() + "\n"
    }

    fun hasAllFilesAccess(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            true
        }
    }

    fun buildAllFilesSettingsIntent(context: Context): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                data = Uri.parse("package:${context.packageName}")
            }
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:${context.packageName}")
            }
        }
    }

    suspend fun scanFolders(
        context: Context,
        customPaths: List<String>,
        safTreeUris: List<String>
    ): List<AutoexecFolderInfo> = withContext(Dispatchers.IO) {
        val result = mutableListOf<AutoexecFolderInfo>()

        for (executor in KNOWN_EXECUTORS) {
            val foundPath = executor.paths.firstOrNull { File(it).exists() }
            val chosenPath = foundPath ?: executor.paths.first()
            val dir = File(chosenPath)
            val scriptFile = File(dir, SCRIPT_FILE_NAME)
            val customFile = File(dir, CUSTOM_SCRIPT_FILE_NAME)
            result.add(
                AutoexecFolderInfo(
                    executorName = executor.name,
                    path = chosenPath,
                    exists = dir.exists() && dir.isDirectory,
                    scriptInstalled = scriptFile.exists() && scriptFile.length() > 0L,
                    customScriptInstalled = customFile.exists() && customFile.length() > 0L,
                    isCustom = false
                )
            )
        }

        for (customPath in customPaths.distinct()) {
            val dir = File(customPath)
            val scriptFile = File(dir, SCRIPT_FILE_NAME)
            val customFile = File(dir, CUSTOM_SCRIPT_FILE_NAME)
            result.add(
                AutoexecFolderInfo(
                    executorName = "กำหนดเอง",
                    path = customPath,
                    exists = dir.exists() && dir.isDirectory,
                    scriptInstalled = scriptFile.exists() && scriptFile.length() > 0L,
                    customScriptInstalled = customFile.exists() && customFile.length() > 0L,
                    isCustom = true
                )
            )
        }

        for (uriStr in safTreeUris.distinct()) {
            val uri = runCatching { Uri.parse(uriStr) }.getOrNull() ?: continue
            val exists = checkSafScriptExists(context, uri, SCRIPT_FILE_NAME)
            val customExists = checkSafScriptExists(context, uri, CUSTOM_SCRIPT_FILE_NAME)
            val displayPath = uri.lastPathSegment?.replace("primary:", "/storage/emulated/0/") ?: uriStr
            result.add(
                AutoexecFolderInfo(
                    executorName = "SAF Folder",
                    path = displayPath,
                    exists = true,
                    scriptInstalled = exists,
                    customScriptInstalled = customExists,
                    isCustom = true,
                    safUri = uriStr
                )
            )
        }

        // Also discover Autoexec folders inside /storage/emulated/0/Android/data/<pkg>/...
        // (covers executors that store files in scoped app data on Android 11+)
        val discoveredAndroidData = discoverAndroidDataAutoexecPaths()
        for (path in discoveredAndroidData) {
            if (result.any { it.path == path }) continue
            val scriptExists = fileExistsMaybeRoot(path, SCRIPT_FILE_NAME)
            val customExists = fileExistsMaybeRoot(path, CUSTOM_SCRIPT_FILE_NAME)
            val pkgHint = path.substringAfter("/Android/data/", "").substringBefore("/")
            result.add(
                AutoexecFolderInfo(
                    executorName = if (pkgHint.isNotBlank()) "Android/data ($pkgHint)" else "Android/data",
                    path = path,
                    exists = true,
                    scriptInstalled = scriptExists,
                    customScriptInstalled = customExists,
                    isCustom = false
                )
            )
        }

        result
    }

    suspend fun installToAllTargets(
        context: Context,
        customPaths: List<String>,
        safTreeUris: List<String>,
        autoLowGraphics: Boolean = true,
        autoMuteAudio: Boolean = true,
        customUserScript: String = ""
    ): AutoexecInstallResult = withContext(Dispatchers.IO) {
        val heartbeatContent = buildHeartbeatLuaScript(autoLowGraphics, autoMuteAudio)
        val trimmedCustom = customUserScript.trim()
        val targets = scanFolders(context, customPaths, safTreeUris)
        var successCount = 0
        val failed = mutableListOf<String>()

        for (target in targets) {
            if (target.safUri != null) {
                val uri = Uri.parse(target.safUri)
                val ok = writeScriptViaSaf(context, uri, SCRIPT_FILE_NAME, heartbeatContent)
                if (ok) {
                    if (trimmedCustom.isNotEmpty()) {
                        writeScriptViaSaf(context, uri, CUSTOM_SCRIPT_FILE_NAME, "$trimmedCustom\n")
                    }
                    successCount++
                } else {
                    failed.add(target.path)
                }
            } else if (target.exists || target.isCustom) {
                val ok = writeScriptViaFile(target.path, SCRIPT_FILE_NAME, heartbeatContent)
                if (ok) {
                    if (trimmedCustom.isNotEmpty()) {
                        writeScriptViaFile(target.path, CUSTOM_SCRIPT_FILE_NAME, "$trimmedCustom\n")
                    }
                    successCount++
                } else {
                    failed.add(target.path)
                }
            }
        }

        // If no existing executor folder was found yet, create standard folders when storage access is granted
        if (successCount == 0 && targets.none { it.exists || it.safUri != null } && hasAllFilesAccess()) {
            for (executor in KNOWN_EXECUTORS) {
                val path = executor.paths.first()
                if (writeScriptViaFile(path, SCRIPT_FILE_NAME, heartbeatContent)) {
                    if (trimmedCustom.isNotEmpty()) {
                        writeScriptViaFile(path, CUSTOM_SCRIPT_FILE_NAME, "$trimmedCustom\n")
                    }
                    successCount++
                }
            }
        }

        val updated = scanFolders(context, customPaths, safTreeUris)
        AutoexecInstallResult(
            successCount = successCount,
            failedTargets = failed,
            updatedFolders = updated
        )
    }

    private fun writeScriptViaFile(folderPath: String, fileName: String, content: String): Boolean {
        val directOk = runCatching {
            val dir = File(folderPath)
            if (!dir.exists()) {
                dir.mkdirs()
            }
            if (!dir.exists() || !dir.isDirectory) return@runCatching false
            val targetFile = File(dir, fileName)
            targetFile.writeText(content, Charsets.UTF_8)
            true
        }.getOrDefault(false)
        if (directOk) return true

        // Fallback via Root when targeting /storage/emulated/0/Android/data/...
        return writeScriptViaRoot(folderPath, fileName, content)
    }

    private fun discoverAndroidDataAutoexecPaths(): List<String> {
        val found = linkedSetOf<String>()
        val probeCmd = """
            find /storage/emulated/0/Android/data -maxdepth 4 -type d \( -iname 'autoexec' \) 2>/dev/null | head -n 25
        """.trimIndent()
        val res = RootHelper.runSuCommand(probeCmd, timeoutSec = 8L)
        if (res.exitCode == 0 && res.output.isNotBlank()) {
            res.output.lineSequence()
                .map { it.trim() }
                .filter { it.startsWith("/storage/emulated/0/Android/data/") && !it.contains("..") }
                .forEach { found.add(it) }
        }
        return found.toList()
    }

    private fun fileExistsMaybeRoot(folderPath: String, fileName: String): Boolean {
        val direct = runCatching {
            val f = File(folderPath, fileName)
            f.exists() && f.length() > 0L
        }.getOrDefault(false)
        if (direct) return true
        val safePath = "$folderPath/$fileName".replace("'", "'\"'\"'")
        val res = RootHelper.runSuCommand("[ -s '$safePath' ] && echo OK || echo NO", timeoutSec = 4L)
        return res.output.contains("OK")
    }

    private fun writeScriptViaRoot(folderPath: String, fileName: String, content: String): Boolean {
        val tmpFile = runCatching {
            File.createTempFile("ice_autoexec_", ".lua").apply {
                writeText(content, Charsets.UTF_8)
            }
        }.getOrNull() ?: return false
        return try {
            val qDir = "'${folderPath.replace("'", "'\"'\"'")}'"
            val qDst = "'${"$folderPath/$fileName".replace("'", "'\"'\"'")}'"
            val qSrc = "'${tmpFile.absolutePath.replace("'", "'\"'\"'")}'"
            val res = RootHelper.runSuCommand(
                "mkdir -p $qDir && cp -f $qSrc $qDst && chmod 644 $qDst",
                timeoutSec = 8L
            )
            res.exitCode == 0
        } finally {
            runCatching { tmpFile.delete() }
        }
    }

    private fun checkSafScriptExists(context: Context, treeUri: Uri, fileName: String): Boolean {
        return runCatching {
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(
                treeUri,
                DocumentsContract.getTreeDocumentId(treeUri)
            )
            context.contentResolver.query(
                childrenUri,
                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    if (cursor.getString(0) == fileName) return@runCatching true
                }
            }
            false
        }.getOrDefault(false)
    }

    private fun writeScriptViaSaf(
        context: Context,
        treeUri: Uri,
        fileName: String,
        content: String
    ): Boolean {
        return runCatching {
            val cr = context.contentResolver
            val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, treeDocId)

            var existingFileUri: Uri? = null
            cr.query(
                childrenUri,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME
                ),
                null,
                null,
                null
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    if (cursor.getString(1) == fileName) {
                        val docId = cursor.getString(0)
                        existingFileUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                        break
                    }
                }
            }

            val fileUri = existingFileUri ?: DocumentsContract.createDocument(
                cr,
                parentDocUri,
                "text/plain",
                fileName
            ) ?: return@runCatching false

            cr.openOutputStream(fileUri, "wt")?.use { out ->
                out.write(content.toByteArray(Charsets.UTF_8))
                out.flush()
            } ?: return@runCatching false
            true
        }.getOrDefault(false)
    }
}
