package com.example.assistivetouch

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.assistivetouch.overlay.OverlayService
import com.example.assistivetouch.ui.theme.AssistiveTouchTheme

class MainActivity : ComponentActivity() {

    private var hasOverlayPermissionState = mutableStateOf(false)

    private val overlayPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            // After returning from settings, re-check permission
            hasOverlayPermissionState.value = hasOverlayPermission()
            if (hasOverlayPermissionState.value) {
                startOverlayService()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        hasOverlayPermissionState.value = hasOverlayPermission()

        setContent {
            AssistiveTouchTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { _ ->
                    MainScreen(
                        hasPermission = hasOverlayPermissionState.value,
                        onRequestPermission = { requestOverlayPermission() },
                        onStartOverlay = { startOverlayService() },
                        onStopOverlay = { stopOverlayService() }
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        hasOverlayPermissionState.value = hasOverlayPermission()
    }

    private fun hasOverlayPermission(): Boolean {
        return Settings.canDrawOverlays(this)
    }

    private fun requestOverlayPermission() {
        if (hasOverlayPermission()) return
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:$packageName")
        )
        overlayPermissionLauncher.launch(intent)
    }

    private fun startOverlayService() {
        if (!hasOverlayPermission()) {
            requestOverlayPermission()
            return
        }
        val intent = Intent(this, OverlayService::class.java)
        startService(intent)
    }

    private fun stopOverlayService() {
        val intent = Intent(this, OverlayService::class.java)
        stopService(intent)
    }
}

@Composable
private fun MainScreen(
    hasPermission: Boolean,
    onRequestPermission: () -> Unit,
    onStartOverlay: () -> Unit,
    onStopOverlay: () -> Unit
) {
    var started by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = if (hasPermission) "Overlay permission: GRANTED" else "Overlay permission: NOT GRANTED",
            style = MaterialTheme.typography.titleMedium
        )
        Spacer(Modifier.height(16.dp))
        Button(onClick = onRequestPermission, enabled = !hasPermission) {
            Text("Request Overlay Permission")
        }
        Spacer(Modifier.height(16.dp))
        Button(onClick = {
            onStartOverlay()
            started = true
        }, enabled = hasPermission) {
            Text("Start Assistive Touch")
        }
        Spacer(Modifier.height(8.dp))
        Button(onClick = {
            onStopOverlay()
            started = false
        }, enabled = started) {
            Text("Stop Assistive Touch")
        }
        Spacer(Modifier.height(24.dp))
        Text(
            text = "Tap the floating bubble to toggle Volume panel. Drag to move.",
            style = MaterialTheme.typography.bodyMedium
        )
    }
}