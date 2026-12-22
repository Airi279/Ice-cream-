package com.example.service

import com.example.data.HeartbeatPayload
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket

/**
 * Strictly local loopback HTTP server bound exclusively to 127.0.0.1:8080.
 * Receives JSON heartbeats from rejoin_heartbeat.lua without sending any data off-device.
 */
class LocalHeartbeatServer(
    private val port: Int = DEFAULT_PORT,
    private val onHeartbeat: (HeartbeatPayload) -> Unit,
    private val onLog: (String, Boolean) -> Unit
) {
    companion object {
        const val DEFAULT_PORT = 8080
        private const val LOOPBACK_HOST = "127.0.0.1"
        private const val MAX_BODY_BYTES = 16 * 1024
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    @Synchronized
    fun start(): Boolean {
        if (_isRunning.value && serverSocket?.isClosed == false) return true
        stop()
        return try {
            val socket = ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress(InetAddress.getByName(LOOPBACK_HOST), port), 32)
            }
            serverSocket = socket
            _isRunning.value = true
            onLog("Local HTTP Server เปิดทำงานที่ $LOOPBACK_HOST:$port", false)

            acceptJob = scope.launch {
                while (isActive && !socket.isClosed) {
                    try {
                        val client = socket.accept()
                        launch { handleClient(client) }
                    } catch (_: Exception) {
                        if (socket.isClosed) break
                    }
                }
                _isRunning.value = false
            }
            true
        } catch (e: Exception) {
            _isRunning.value = false
            onLog("เปิด Local HTTP Server พอร์ต $port ไม่สำเร็จ: ${e.message}", true)
            false
        }
    }

    @Synchronized
    fun stop() {
        acceptJob?.cancel()
        acceptJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        if (_isRunning.value) {
            _isRunning.value = false
            onLog("ปิด Local HTTP Server พอร์ต $port แล้ว", false)
        }
    }

    private fun handleClient(socket: Socket) {
        socket.use { client ->
            runCatching {
                client.soTimeout = 4000
                val input = BufferedInputStream(client.getInputStream())
                val output = client.getOutputStream()

                val requestLine = readAsciiLine(input) ?: return
                val parts = requestLine.split(" ")
                val method = parts.getOrNull(0)?.uppercase() ?: ""
                val path = parts.getOrNull(1)?.substringBefore("?") ?: "/"

                var contentLength = 0
                while (true) {
                    val headerLine = readAsciiLine(input) ?: break
                    if (headerLine.isEmpty()) break
                    val colonIdx = headerLine.indexOf(':')
                    if (colonIdx > 0) {
                        val name = headerLine.substring(0, colonIdx).trim().lowercase()
                        val value = headerLine.substring(colonIdx + 1).trim()
                        if (name == "content-length") {
                            contentLength = value.toIntOrNull()?.coerceIn(0, MAX_BODY_BYTES) ?: 0
                        }
                    }
                }

                when {
                    method == "GET" && (path == "/" || path == "/health" || path == "/status") -> {
                        writeResponse(
                            output,
                            200,
                            "OK",
                            """{"ok":true,"service":"clone-rejoin-manager","port":$port}"""
                        )
                    }

                    method == "POST" && path == "/heartbeat" -> {
                        val bodyBytes = readFixedBytes(input, contentLength)
                        val bodyText = bodyBytes.toString(Charsets.UTF_8).trim()
                        val payload = parseHeartbeatJson(bodyText)
                        if (payload != null) {
                            onHeartbeat(payload)
                            writeResponse(output, 200, "OK", """{"ok":true}""")
                        } else {
                            writeResponse(output, 400, "Bad Request", """{"ok":false,"error":"invalid_json"}""")
                        }
                    }

                    else -> {
                        writeResponse(output, 404, "Not Found", """{"ok":false,"error":"not_found"}""")
                    }
                }
            }
        }
    }

    private fun parseHeartbeatJson(raw: String): HeartbeatPayload? {
        if (raw.isEmpty()) return null
        return runCatching {
            val json = JSONObject(raw)
            HeartbeatPayload(
                packageName = json.optString("packageName", "").trim(),
                username = json.optString("username", "").trim(),
                userId = json.optString("userId", "").trim(),
                placeId = json.optString("placeId", "").trim(),
                jobId = json.optString("jobId", "").trim(),
                receivedAtMs = System.currentTimeMillis()
            )
        }.getOrNull()
    }

    private fun readAsciiLine(input: BufferedInputStream): String? {
        val sb = StringBuilder()
        var foundAny = false
        while (true) {
            val b = input.read()
            if (b == -1) return if (foundAny) sb.toString() else null
            foundAny = true
            if (b == '\n'.code) break
            if (b != '\r'.code) sb.append(b.toChar())
            if (sb.length > 4096) break
        }
        return sb.toString()
    }

    private fun readFixedBytes(input: BufferedInputStream, length: Int): ByteArray {
        if (length <= 0) return ByteArray(0)
        val buffer = ByteArray(length)
        var offset = 0
        while (offset < length) {
            val read = input.read(buffer, offset, length - offset)
            if (read <= 0) break
            offset += read
        }
        return if (offset == length) buffer else buffer.copyOf(offset)
    }

    private fun writeResponse(output: OutputStream, status: Int, reason: String, jsonBody: String) {
        val bodyBytes = jsonBody.toByteArray(Charsets.UTF_8)
        val header = buildString {
            append("HTTP/1.1 $status $reason\r\n")
            append("Content-Type: application/json; charset=utf-8\r\n")
            append("Content-Length: ${bodyBytes.size}\r\n")
            append("Connection: close\r\n")
            append("\r\n")
        }.toByteArray(Charsets.US_ASCII)
        output.write(header)
        output.write(bodyBytes)
        output.flush()
    }
}
