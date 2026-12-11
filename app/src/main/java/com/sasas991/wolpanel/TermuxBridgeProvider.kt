package com.sasas991.wolpanel

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.util.Base64
import com.sasas991.wolpanel.data.Device
import com.sasas991.wolpanel.data.DeviceStore
import com.sasas991.wolpanel.net.Pinger
import com.sasas991.wolpanel.net.WakeOnLan
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.nio.charset.StandardCharsets

/**
 * Small IPC bridge for the companion Termux HTTP server.
 *
 * Calls are made with Android's `content call` command. The returned JSON is
 * Base64-encoded so the shell's Bundle formatting cannot corrupt its contents.
 * Only the Termux application may call this provider.
 */
class TermuxBridgeProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        enforceTermuxCaller()

        val response = when (method) {
            METHOD_GET_DEVICES -> getDevices()
            METHOD_WAKE_DEVICE -> wakeDevice(arg)
            else -> errorResponse("unknown_method", "Unsupported method: $method")
        }

        val encoded = Base64.encodeToString(
            response.toString().toByteArray(StandardCharsets.UTF_8),
            Base64.NO_WRAP
        )
        return Bundle().apply { putString(RESULT_PAYLOAD, encoded) }
    }

    private fun getDevices(): JSONObject = runCatching {
        val appContext = requireNotNull(context).applicationContext
        val devices = DeviceStore(appContext).load()

        // Probe concurrently so the response time does not grow linearly with
        // the number of registered devices. Pinger retains Ethernet binding.
        val statuses = runBlocking {
            devices.map { device ->
                async(Dispatchers.IO) {
                    device.name to Pinger.isOnline(appContext, device.host, device.pingPort)
                }
            }.awaitAll().toMap()
        }

        val result = JSONArray()
        devices.forEach { device ->
            result.put(
                JSONObject()
                    .put("name", device.name)
                    .put("status", if (statuses[device.name] == true) "online" else "offline")
            )
        }

        JSONObject()
            .put("ok", true)
            .put("devices", result)
    }.getOrElse { error ->
        errorResponse("device_list_failed", error.message ?: "Could not load device list")
    }

    private fun wakeDevice(name: String?): JSONObject {
        if (name.isNullOrBlank()) {
            return errorResponse("invalid_device_name", "A device name is required")
        }

        val appContext = requireNotNull(context).applicationContext
        val matches = DeviceStore(appContext).load().filter { it.name == name }

        if (matches.isEmpty()) {
            return errorResponse("unknown_device", "No registered device named '$name'")
        }
        if (matches.size > 1) {
            return errorResponse("ambiguous_device", "More than one registered device is named '$name'")
        }

        val device: Device = matches.single()
        return runCatching {
            runBlocking {
                WakeOnLan.send(appContext, device.mac, device.broadcast, device.port)
            }
            JSONObject()
                .put("ok", true)
                .put("accepted", true)
                .put("device", device.name)
        }.getOrElse { error ->
            errorResponse("wake_failed", error.message ?: "Could not send Wake-on-LAN packet")
        }
    }

    private fun enforceTermuxCaller() {
        val appContext = requireNotNull(context).applicationContext
        val termuxUid = appContext.packageManager.getApplicationInfo(TERMUX_PACKAGE, 0).uid
        val callerUid = Binder.getCallingUid()
        if (callerUid != termuxUid) {
            throw SecurityException("Only $TERMUX_PACKAGE may access the WoL bridge")
        }
    }

    private fun errorResponse(code: String, message: String) = JSONObject()
        .put("ok", false)
        .put("error", code)
        .put("message", message)

    // ContentProvider abstract CRUD methods are intentionally unsupported.
    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?
    ): Int = 0

    private companion object {
        const val TERMUX_PACKAGE = "com.termux"
        const val METHOD_GET_DEVICES = "get_devices"
        const val METHOD_WAKE_DEVICE = "wake_device"
        const val RESULT_PAYLOAD = "payload"
    }
}
