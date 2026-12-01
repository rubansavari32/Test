package com.rubansavari.healthsync

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import com.rubansavari.healthsync.data.HealthRepo
import com.rubansavari.healthsync.ui.AppTheme
import com.rubansavari.healthsync.ui.DashboardScreen

class MainActivity : ComponentActivity() {

    private val vm: MainViewModel by viewModels()

    private val requestHealth =
        registerForActivityResult(PermissionController.createRequestPermissionResultContract()) { granted ->
            vm.onPermissionsResult(granted)
            // Ask for notifications afterwards so the two system dialogs don't collide.
            if (Build.VERSION.SDK_INT >= 33) requestNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

    private val requestNotifications =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    private val exportFile =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri != null) {
                runCatching {
                    contentResolver.openOutputStream(uri)?.use { it.write(vm.exportJson().toByteArray()) }
                }.onSuccess { toast("Saved. Import it on the workout page.") }
                    .onFailure { toast("Couldn't save: ${it.message}") }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AppTheme {
                DashboardScreen(
                    vm = vm,
                    onConnect = { connect() },
                    onInstallHealthConnect = { installHealthConnect() },
                    onOpenHealthConnect = { openHealthConnect() },
                    onOpenSamsungHealth = { openSamsungHealth() },
                    onExport = { exportFile.launch("gw7-sync.json") },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        vm.checkStatus()
        vm.startLive()
    }

    override fun onPause() {
        super.onPause()
        vm.stopLive()
    }

    private fun connect() {
        try {
            requestHealth.launch(HealthRepo.ALL_PERMISSIONS)
        } catch (e: ActivityNotFoundException) {
            installHealthConnect()
        }
    }

    private fun installHealthConnect() {
        val uri = Uri.parse("market://details?id=${HealthRepo.PROVIDER}&url=healthconnect%3A%2F%2Fonboarding")
        val intent = Intent(Intent.ACTION_VIEW, uri).setPackage("com.android.vending")
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=${HealthRepo.PROVIDER}")))
        }
    }

    private fun openHealthConnect() {
        try {
            startActivity(Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS))
        } catch (e: ActivityNotFoundException) {
            toast("Health Connect isn't available on this phone")
        }
    }

    private fun openSamsungHealth() {
        val intent = packageManager.getLaunchIntentForPackage(HealthRepo.SAMSUNG_HEALTH)
        if (intent != null) startActivity(intent) else toast("Samsung Health isn't installed")
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
}
