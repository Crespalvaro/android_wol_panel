package com.sasas991.wolpanel

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.graphics.drawable.Icon
import android.content.pm.ServiceInfo
import android.os.Build
import android.net.LocalServerSocket
import android.net.LocalSocket
import android.os.IBinder
import android.util.Log
import com.sasas991.wolpanel.data.DeviceStore
import com.sasas991.wolpanel.net.Pinger
import com.sasas991.wolpanel.net.WakeOnLan
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * HTTP API over an Android abstract local socket for the companion Termux bridge.
 * Peer credentials restrict access to the installed Termux app UID.
 */
class LocalApiService : Service() {

    @Volatile private var serverSocket: LocalServerSocket? = null
    @Volatile private var stopping = false
    @Volatile private var requestPool: ExecutorService? = null
    @Volatile private var serverThread: Thread? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        if (serverThread?.isAlive != true) {
            serverThread = Thread(::serve, "wol-local-api").apply { start() }
        }
        return START_STICKY
    }

    private fun serve() {
        val pool = Executors.newCachedThreadPool()
        requestPool = pool
        try {
            val socket = LocalServerSocket(SOCKET_NAME)
            serverSocket = socket
            Log.i(TAG, "Local API listening on abstract socket $SOCKET_NAME")
            while (!stopping) {
                val client = socket.accept()
                pool.execute { handleClient(client) }
            }
        } catch (error: Exception) {
            if (!stopping) {
                Log.e(TAG, "Local API stopped unexpectedly", error)
                stopSelf()
            }
        } finally {
            runCatching { serverSocket?.close() }
            pool.shutdownNow()
            requestPool = null
            serverSocket = null
        }
    }

    private fun handleClient(socket: LocalSocket) {
        socket.use { client ->
            try {
                val termuxUid = packageManager.getApplicationInfo(TERMUX_PACKAGE, 0).uid
                if (client.peerCredentials.uid != termuxUid) {
                    val deniedWriter = BufferedWriter(OutputStreamWriter(client.getOutputStream(), StandardCharsets.UTF_8))
                    writeResponse(deniedWriter, 403, errorPayload("forbidden", "Only Termux may access this API"))
                    return
                }
                client.soTimeout = CLIENT_TIMEOUT_MS
                val reader = BufferedReader(InputStreamReader(client.getInputStream(), StandardCharsets.UTF_8))
                val writer = BufferedWriter(OutputStreamWriter(client.getOutputStream(), StandardCharsets.UTF_8))
                val requestLine = reader.readLine() ?: return
                val parts = requestLine.split(" ")
                if (parts.size < 2) {
                    writeResponse(writer, 400, errorPayload("bad_request", "Malformed HTTP request"))
                    return
                }
                // Consume headers. Requests do not have a body.
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.isEmpty()) break
                }

                val method = parts[0]
                val path = parts[1].substringBefore('?')
                val response = when {
                    method == "GET" && path == "/health" ->
                        HttpResponse(200, JSONObject().put("ok", true).put("service", "wol-panel"))
                    method == "GET" && path == "/devices" ->
                        HttpResponse(200, getDevices())
                    method == "POST" && path.startsWith(DEVICE_PREFIX) && path.endsWith(WAKE_SUFFIX) ->
                        wakeDevice(path)
                    else -> HttpResponse(404, errorPayload("not_found", "Endpoint not found"))
                }
                writeResponse(writer, response.status, response.body)
            } catch (error: Exception) {
                Log.w(TAG, "Request failed", error)
                runCatching {
                    val writer = BufferedWriter(OutputStreamWriter(client.getOutputStream(), StandardCharsets.UTF_8))
                    writeResponse(writer, 500, errorPayload("internal_error", "Request failed"))
                }
            }
        }
    }

    private fun getDevices(): JSONObject = runCatching {
        val devices = DeviceStore(applicationContext).load()
        val statuses = runBlocking {
            devices.map { device ->
                async(Dispatchers.IO) {
                    Pinger.isOnline(applicationContext, device.host, device.pingPort)
                }
            }.awaitAll()
        }
        val result = JSONArray()
        devices.forEachIndexed { index, device ->
            result.put(
                JSONObject()
                    .put("name", device.name)
                    .put("status", if (statuses[index]) "online" else "offline")
            )
        }
        JSONObject().put("ok", true).put("devices", result)
    }.getOrElse { error ->
        errorPayload("device_list_failed", error.message ?: "Could not load device list")
    }

    private fun wakeDevice(path: String): HttpResponse {
        val encodedName = path.removePrefix(DEVICE_PREFIX).removeSuffix(WAKE_SUFFIX)
        if (encodedName.isBlank() || encodedName.contains('/')) {
            return HttpResponse(400, errorPayload("invalid_device_name", "A device name is required"))
        }
        val name = runCatching {
            URLDecoder.decode(encodedName.replace("+", "%2B"), "UTF-8")
        }.getOrElse {
            return HttpResponse(400, errorPayload("invalid_device_name", "Invalid URL-encoded device name"))
        }
        if (name.isBlank()) {
            return HttpResponse(400, errorPayload("invalid_device_name", "A device name is required"))
        }

        val matches = DeviceStore(applicationContext).load().filter { it.name == name }
        if (matches.isEmpty()) {
            return HttpResponse(404, errorPayload("unknown_device", "No registered device named '$name'"))
        }
        if (matches.size > 1) {
            return HttpResponse(409, errorPayload("ambiguous_device", "More than one registered device is named '$name'"))
        }

        val device = matches.single()
        return runCatching {
            runBlocking {
                WakeOnLan.send(applicationContext, device.mac, device.broadcast, device.port)
            }
            HttpResponse(
                202,
                JSONObject().put("ok", true).put("accepted", true).put("device", device.name)
            )
        }.getOrElse { error ->
            HttpResponse(500, errorPayload("wake_failed", error.message ?: "Could not send Wake-on-LAN packet"))
        }
    }

    private fun writeResponse(writer: BufferedWriter, status: Int, body: JSONObject) {
        val bytes = body.toString().toByteArray(StandardCharsets.UTF_8)
        val reason = when (status) {
            200 -> "OK"
            202 -> "Accepted"
            400 -> "Bad Request"
            403 -> "Forbidden"
            404 -> "Not Found"
            409 -> "Conflict"
            else -> "Internal Server Error"
        }
        writer.write("HTTP/1.1 $status $reason\r\n")
        writer.write("Content-Type: application/json; charset=utf-8\r\n")
        writer.write("Content-Length: ${bytes.size}\r\n")
        writer.write("Cache-Control: no-store\r\n")
        writer.write("Connection: close\r\n")
        writer.write("\r\n")
        writer.flush()
        writer.write(String(bytes, StandardCharsets.UTF_8))
        writer.flush()
    }

    private fun errorPayload(code: String, message: String) =
        JSONObject().put("ok", false).put("error", code).put("message", message)

    private fun buildNotification(): Notification {
        val stopIntent = Intent(this, LocalApiService::class.java).setAction(ACTION_STOP)
        val stopPendingIntent = PendingIntent.getService(
            this, 0, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("WoL Panel API running")
            .setContentText("Local API active for Termux")
            .setOngoing(true)
            .setPriority(Notification.PRIORITY_LOW)
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel),
                    "Stop API",
                    stopPendingIntent
                ).build()
            )
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID, "WoL Panel local API", NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        stopping = true
        serverSocket?.close()
        requestPool?.shutdownNow()
        serverThread = null
        super.onDestroy()
    }

    private data class HttpResponse(val status: Int, val body: JSONObject)

    private companion object {
        const val TAG = "LocalApiService"
        const val TERMUX_PACKAGE = "com.termux"
        const val SOCKET_NAME = "com.sasas991.wolpanel.termux"
        const val NOTIFICATION_ID = 8767
        const val CHANNEL_ID = "wol_panel_local_api"
        const val ACTION_STOP = "com.sasas991.wolpanel.action.STOP_LOCAL_API"
        const val CLIENT_TIMEOUT_MS = 5000
        const val DEVICE_PREFIX = "/devices/"
        const val WAKE_SUFFIX = "/wake"
    }
}
