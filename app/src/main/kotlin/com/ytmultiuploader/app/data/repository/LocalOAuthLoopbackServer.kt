package com.ytmultiuploader.app.data.repository

import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Lightweight on-device OAuth loopback server bound strictly to `127.0.0.1`
 * (never exposed to Wi-Fi or the internet). Stays online while the app is open
 * so Google Chrome Custom Tab can redirect straight back with the OAuth `code`
 * for ANY Google Account or YouTube Brand Account — zero SHA-1, zero custom URI
 * scheme, zero backend server, zero APK rebuilds.
 */
@Singleton
class LocalOAuthLoopbackServer @Inject constructor() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val _activePort = MutableStateFlow(0)
    val activePort: StateFlow<Int> = _activePort.asStateFlow()

    @Volatile
    private var onCallbackReceived: (suspend (Uri) -> Boolean)? = null

    fun setCallbackHandler(handler: suspend (Uri) -> Boolean) {
        onCallbackReceived = handler
    }

    @Synchronized
    fun ensureStarted(): Int {
        val current = serverSocket
        if (current != null && !current.isClosed && _isRunning.value) {
            return current.localPort
        }

        val loopback = InetAddress.getByName("127.0.0.1")
        val socket = runCatching { ServerSocket(PREFERRED_PORT, 8, loopback) }
            .getOrElse { ServerSocket(0, 8, loopback) }

        serverSocket = socket
        _activePort.value = socket.localPort
        _isRunning.value = true

        acceptJob?.cancel()
        acceptJob = scope.launch {
            while (isActive && !socket.isClosed) {
                val client = try {
                    socket.accept()
                } catch (_: SocketException) {
                    break
                } catch (_: Exception) {
                    continue
                }
                launch { handleClient(client) }
            }
            _isRunning.value = false
        }
        return socket.localPort
    }

    @Synchronized
    fun stop() {
        acceptJob?.cancel()
        acceptJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        _activePort.value = 0
        _isRunning.value = false
    }

    fun callbackUrl(port: Int = _activePort.value): String = "http://127.0.0.1:$port/callback"

    private suspend fun handleClient(socket: Socket) {
        socket.use { s ->
            s.soTimeout = 10_000
            val reader = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8))
            val requestLine = reader.readLine() ?: return
            val parts = requestLine.split(' ')
            if (parts.size < 2) return
            val rawPath = parts[1]

            // Drain headers cleanly
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
            }

            val out = s.getOutputStream()
            when {
                rawPath.startsWith("/callback") -> {
                    val fullUri = Uri.parse("http://127.0.0.1:${s.localPort}$rawPath")
                    val ok = runCatching { onCallbackReceived?.invoke(fullUri) ?: false }.getOrDefault(false)
                    if (ok) {
                        writeHtml(
                            out,
                            status = "200 OK",
                            title = "Connected!",
                            body = "YouTube channel connected to YT MultiUploader. You can close this tab and go back to the app."
                        )
                    } else {
                        writeHtml(
                            out,
                            status = "400 Bad Request",
                            title = "Connection Issue",
                            body = "Could not finish sign-in. Return to YT MultiUploader to see the exact error."
                        )
                    }
                }
                rawPath == "/" || rawPath.startsWith("/status") -> {
                    val json = """{"app":"YT MultiUploader","status":"online","port":${s.localPort}}"""
                    writeResponse(out, "200 OK", "application/json; charset=UTF-8", json)
                }
                else -> {
                    writeResponse(out, "404 Not Found", "text/plain; charset=UTF-8", "Not found")
                }
            }
        }
    }

    private fun writeHtml(out: OutputStream, status: String, title: String, body: String) {
        val html = """
            <!doctype html>
            <html>
            <head>
              <meta charset="utf-8"/>
              <meta name="viewport" content="width=device-width,initial-scale=1"/>
              <title>$title</title>
              <style>
                body{background:#09090B;color:#F6F7FB;font-family:system-ui,-apple-system,sans-serif;display:flex;align-items:center;justify-content:center;min-height:100vh;margin:0;padding:24px;text-align:center}
                .card{background:#121217;border:1px solid rgba(255,255,255,.12);border-radius:22px;padding:32px;max-width:420px}
                h1{color:#10B981;margin:0 0 12px;font-size:24px}
                p{color:#9CA3B5;line-height:1.5;margin:0}
              </style>
            </head>
            <body><div class="card"><h1>$title</h1><p>$body</p></div></body>
            </html>
        """.trimIndent()
        writeResponse(out, status, "text/html; charset=UTF-8", html)
    }

    private fun writeResponse(out: OutputStream, status: String, contentType: String, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val headers = buildString {
            append("HTTP/1.1 $status\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: ${bytes.size}\r\n")
            append("Connection: close\r\n\r\n")
        }.toByteArray(Charsets.UTF_8)
        out.write(headers)
        out.write(bytes)
        out.flush()
    }

    companion object {
        const val PREFERRED_PORT = 8765
    }
}
