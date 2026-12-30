package com.doktortop.app.util

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.doktortop.app.data.AppPrefs
import com.doktortop.app.demo.DemoNetworkBlockedException
import com.doktortop.app.demo.DemoNetworkPolicy
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

/**
 * Lightweight Server-Sent Events (SSE) listener for real-time updates
 * (availability_updated, clinic_updated, visit_request_updated, qr_rotated).
 * Automatically reconnects with backoff if the connection drops.
 * Enforces DemoNetworkPolicy so ZERO SSE connections open in Demo Mode.
 */
class RealtimeStream(
    private val context: Context,
    private val onEvent: (eventType: String) -> Unit,
    private val onConnectionChanged: (connected: Boolean) -> Unit = {}
) {
    private val appCtx = context.applicationContext
    private val main = Handler(Looper.getMainLooper())

    @Volatile private var active = false
    @Volatile private var currentConn: HttpURLConnection? = null
    private var worker: Thread? = null

    fun start() {
        if (active) return
        if (!DemoNetworkPolicy.isRemoteAllowed()) {
            main.post { onConnectionChanged(false) }
            return
        }
        val token = AppPrefs.token(appCtx) ?: return
        active = true
        worker = Thread { loop(token) }.apply { isDaemon = true; start() }
    }

    fun stop() {
        active = false
        try { currentConn?.disconnect() } catch (_: Exception) {}
        currentConn = null
        worker?.interrupt()
        worker = null
    }

    private fun loop(token: String) {
        var backoffMs = 1500L
        while (active) {
            var conn: HttpURLConnection? = null
            try {
                val base = AppPrefs.serverUrl(appCtx).trimEnd('/')
                val urlStr = "$base/api/events"
                DemoNetworkPolicy.assertRemoteAllowed(urlStr)
                val url = URL(urlStr)
                conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 20_000
                    readTimeout = 45_000
                    setRequestProperty("Accept", "text/event-stream")
                    setRequestProperty("Authorization", "Bearer $token")
                }
                currentConn = conn
                val code = conn.responseCode
                if (code == 401 || code == 403) {
                    break
                }
                if (code == 200) {
                    backoffMs = 1500L
                    main.post { if (active) onConnectionChanged(true) }
                    BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { reader ->
                        var eventName = ""
                        while (active && DemoNetworkPolicy.isRemoteAllowed()) {
                            val line = reader.readLine() ?: break
                            if (line.startsWith("event:")) {
                                eventName = line.removePrefix("event:").trim()
                            } else if (line.isEmpty() && eventName.isNotEmpty()) {
                                val emitted = eventName
                                eventName = ""
                                if (emitted != "heartbeat" && emitted != "connected") {
                                    main.post { if (active) onEvent(emitted) }
                                }
                            }
                        }
                    }
                }
            } catch (_: DemoNetworkBlockedException) {
                active = false
                break
            } catch (_: Exception) {
                // Network interrupted or stream closed — reconnect below
            } finally {
                try { conn?.disconnect() } catch (_: Exception) {}
                currentConn = null
                main.post { if (active) onConnectionChanged(false) }
            }
            if (!active || !DemoNetworkPolicy.isRemoteAllowed()) break
            try {
                Thread.sleep(backoffMs)
                backoffMs = (backoffMs * 2).coerceAtMost(12_000L)
            } catch (_: InterruptedException) {
                break
            }
        }
    }
}
