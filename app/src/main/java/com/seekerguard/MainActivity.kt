package com.seekerguard

import android.Manifest
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.seekerguard.alerts.AlertNotifier
import com.seekerguard.ui.SeekerGuardApp
import com.seekerguard.ui.theme.SeekerguardTheme
import com.seekerguard.widget.SeekerGuardWidgetProvider
import com.solanamobile.seekerconnect.compose.SeekerConnectDialogs

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    private val cameraPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            viewModel.setCameraActive(true)
        } else {
            Toast.makeText(this, "Camera permission needed for QR scanning — paste mint below.", Toast.LENGTH_SHORT).show()
        }
    }

    private val notifPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            viewModel.fireTestNotification()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        handleDeepLinkIntent(intent)

        setContent {
            SeekerguardTheme {
                val state by viewModel.uiState.collectAsStateWithLifecycle()

                SeekerGuardApp(
                    state = state,
                    onSelectTab = { viewModel.selectTab(it) },
                    onRefreshFeed = { viewModel.refreshMarketFeed() },
                    onUpdateScanInput = { viewModel.updateScanInput(it) },
                    onRequestCameraScan = { requestCameraAndScan() },
                    onStopCameraScan = { viewModel.setCameraActive(false) },
                    onQrDetected = { raw -> viewModel.auditToken(raw, triggerHaptic = true) },
                    onAuditToken = { raw -> viewModel.auditToken(raw, triggerHaptic = true) },
                    onSetPulseFilter = { viewModel.setPulseFilter(it) },
                    onArmAlert = { token -> viewModel.armPriceAlert(token) },
                    onRemoveAlert = { id -> viewModel.removeAlert(id) },
                    onFireTestNotification = { requestNotifAndTest() },
                    onConnectWallet = { viewModel.connect(this) },
                    onSignAttestation = { token -> viewModel.signAuditAttestation(this, token) },
                    onDisconnectWallet = { viewModel.disconnect() },
                    onPinWidget = { requestPinHomeWidget() },
                )
                SeekerConnectDialogs(viewModel.dialogs)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleDeepLinkIntent(intent)
    }

    private fun handleDeepLinkIntent(intent: Intent?) {
        val extraMint = intent?.getStringExtra(AlertNotifier.EXTRA_MINT)
        if (!extraMint.isNullOrBlank()) {
            viewModel.selectTab(AppTab.SCAN)
            viewModel.auditToken(extraMint, triggerHaptic = false)
            return
        }
        val uri = intent?.data ?: return
        val mintFromUri = uri.lastPathSegment ?: uri.getQueryParameter("mint")
        if (!mintFromUri.isNullOrBlank()) {
            viewModel.selectTab(AppTab.SCAN)
            viewModel.auditToken(mintFromUri, triggerHaptic = false)
        }
    }

    private fun requestCameraAndScan() {
        val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) {
            viewModel.setCameraActive(true)
        } else {
            cameraPermLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun requestNotifAndTest() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }
        viewModel.fireTestNotification()
    }

    private fun requestPinHomeWidget() {
        val mgr = AppWidgetManager.getInstance(this)
        val provider = ComponentName(this, SeekerGuardWidgetProvider::class.java)
        if (mgr.isRequestPinAppWidgetSupported) {
            mgr.requestPinAppWidget(provider, null, null)
        } else {
            Toast.makeText(
                this,
                "Long-press your Seeker home screen -> Widgets -> SeekerGuard",
                Toast.LENGTH_LONG,
            ).show()
        }
    }
}
