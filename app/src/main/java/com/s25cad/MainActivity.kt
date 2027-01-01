package com.s25cad

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.Display
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.view.WindowCompat
import com.s25cad.state.SPenStateMonitor
import com.s25cad.ui.CadDraftingScreen
import com.s25cad.ui.theme.S25CadTheme
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {
    private val incomingFileUri = MutableStateFlow<Uri?>(null)
    private lateinit var sPenMonitor: SPenStateMonitor

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sPenMonitor = SPenStateMonitor(this)
        enableEdgeToEdge()
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        requestHighRefreshRate()
        if (savedInstanceState == null) {
            extractCadUri(intent)?.let { incomingFileUri.value = it }
        }
        setContent {
            val externalUri by incomingFileUri.collectAsState()
            val isSPenOut by sPenMonitor.isSPenOut.collectAsState()
            S25CadTheme {
                CadDraftingScreen(
                    incomingExternalUri = externalUri,
                    onConsumeExternalUri = { incomingFileUri.value = null },
                    isSPenOut = isSPenOut,
                    onStylusActivityDetected = { sPenMonitor.onStylusActivityDetected() },
                    onClearStylusFallback = { sPenMonitor.clearStylusFallbackIfDocked() },
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        sPenMonitor.start()
    }

    override fun onStop() {
        sPenMonitor.stop()
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractCadUri(intent)?.let { incomingFileUri.value = it }
    }

    private fun extractCadUri(intent: Intent?): Uri? {
        if (intent == null) return null
        return when (intent.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                } ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
            }
            else -> null
        }
    }

    /** Request 120Hz LTPO mode on Galaxy S25 Ultra for low-latency S Pen drafting. */
    private fun requestHighRefreshRate() {
        val disp: Display? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            display
        } else {
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay
        }
        val bestMode = disp?.supportedModes?.maxByOrNull { it.refreshRate } ?: return
        val params: WindowManager.LayoutParams = window.attributes
        params.preferredDisplayModeId = bestMode.modeId
        params.preferredRefreshRate = bestMode.refreshRate
        window.attributes = params
    }
}
