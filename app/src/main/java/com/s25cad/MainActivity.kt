package com.s25cad

import android.os.Build
import android.os.Bundle
import android.view.Display
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.view.WindowCompat
import com.s25cad.ui.CadDraftingScreen
import com.s25cad.ui.theme.S25CadTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        requestHighRefreshRate()
        setContent {
            S25CadTheme {
                CadDraftingScreen()
            }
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
