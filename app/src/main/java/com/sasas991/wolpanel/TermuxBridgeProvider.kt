package com.sasas991.wolpanel

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.util.Base64
import com.sasas991.wolpanel.data.DeviceStore
import com.sasas991.wolpanel.net.Pinger
import com.sasas991.wolpanel.net.WakeOnLan
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject

/**
 * Binder IPC for Termux. The exported provider validates the caller UID before
 * accessing the device store or invoking the existing WoL implementation.
 * JSON is Base64-encoded so /system/bin/content can transport it safely.
 */
class TermuxBridgeProvider : ContentProvider() {
    override fun onCreate() = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val response = if (isTermuxCaller()) {
            runCatching {
                when (method) {
                    "get_devices" -> getDevices()
                    "wake_device" -> wakeDevice(arg)
                    else -> errorPayload("unknown_method", "Unsupported method")
                }
            }.getOrElse { error ->
                errorPayload("internal_error", error.message ?: "Android API request failed")
            }
        } else {
            errorPayload("forbidden", "Only the installed Termux app may access this API")
        }
        val encoded = Base64.encodeToString(response.toString().toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        return Bundle().apply { putString("response", encoded) }
    }

    private fun isTermuxCaller(): Boolean {
        val callerUid = Binder.getCallingUid()
        val termuxUid = runCatching {
            @Suppress("DEPRECATION")
            context!!.packageManager.getApplicationInfo("com.termux", 0).uid
        }.getOrNull()
        return termuxUid != null && callerUid == termuxUid
    }

    private fun getDevices(): JSONObject {
        val appContext = context!!
        val devices = DeviceStore(appContext).load()
        val statuses = runBlocking {
            devices.map { device ->
                async(Dispatchers.IO) {
                    Pinger.isOnline(appContext, device.host, device.pingPort)
                }
            }.awaitAll()
        }
        val result = JSONArray()
        devices.forEachIndexed { index, device ->
            result.put(JSONObject()
                .put("name", device.name)
                .put("status", if (statuses[index]) "online" else "offline"))
        }
        return JSONObject().put("ok", true).put("devices", result)
    }

    private fun wakeDevice(name: String?): JSONObject {
        if (name.isNullOrBlank()) {
            return errorPayload("invalid_device_name", "A device name is required")
        }
        val matches = DeviceStore(context!!).load().filter { it.name == name }
        if (matches.isEmpty()) return errorPayload("unknown_device", "No registered device named '$name'")
        if (matches.size > 1) {
            return errorPayload("ambiguous_device", "More than one registered device is named '$name'")
        }
        val device = matches.single()
        return runCatching {
            runBlocking {
                WakeOnLan.send(context!!, device.mac, device.broadcast, device.port)
            }
            JSONObject().put("ok", true).put("accepted", true).put("device", device.name)
        }.getOrElse { error ->
            errorPayload("wake_failed", error.message ?: "Could not send Wake-on-LAN packet")
        }
    }

    private fun errorPayload(code: String, message: String) =
        JSONObject().put("ok", false).put("error", code).put("message", message)

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}
