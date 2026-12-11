package com.sasas991.wolpanel

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sasas991.wolpanel.ui.WolPanelScreen
import com.sasas991.wolpanel.ui.theme.WolPanelTheme

class MainActivity : ComponentActivity() {
    private val notificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        startLocalApi()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            startLocalApi()
        }
        enableEdgeToEdge()
        setContent {
            WolPanelTheme {
                val vm: WolViewModel = viewModel()
                val devices by vm.devices.collectAsStateWithLifecycle()
                val message by vm.message.collectAsStateWithLifecycle()

                WolPanelScreen(
                    devices = devices,
                    message = message,
                    onWake = vm::wake,
                    onSsh = vm::openSsh,
                    onAdd = vm::addDevice,
                    onUpdate = vm::updateDevice,
                    onRemove = vm::removeDevice,
                    onRefresh = vm::refreshAll,
                    onMessageShown = vm::consumeMessage,
                )
            }
        }
    }

    private fun startLocalApi() {
        val intent = Intent(this, LocalApiService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
    }
}
