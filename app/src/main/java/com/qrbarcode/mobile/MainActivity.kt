package com.qrbarcode.mobile

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.qrbarcode.mobile.ui.AppRoot
import com.qrbarcode.mobile.ui.theme.QrTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The top bar is always a dark accent color, so status bar icons should always be light.
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT))
        val container = (application as QrApp).container
        setContent {
            val settings by container.settings.state.collectAsStateWithLifecycle()
            QrTheme(settings.theme, settings.accent, settings.accentCustom) {
                AppRoot(container)
            }
        }
    }
}
