package com.soundboard.mobile

import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Parcelable
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.soundboard.mobile.ui.AppRoot
import com.soundboard.mobile.ui.theme.SoundboardTheme

class MainActivity : ComponentActivity() {
    private val container get() = (application as SoundboardApp).container

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // The volume keys change the media volume (what the sounds play at), even when nothing plays.
        volumeControlStream = AudioManager.STREAM_MUSIC
        if (savedInstanceState == null) handleIntent(intent)
        setContent {
            val settings by container.settings.state.collectAsStateWithLifecycle()
            val view = LocalView.current
            DisposableEffect(settings.keepScreenOn) {
                view.keepScreenOn = settings.keepScreenOn
                onDispose { view.keepScreenOn = false }
            }
            SoundboardTheme(settings.theme, settings.wallpaperColors) {
                AppRoot(container)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    /** Audio shared from another app (or opened with this one) gets imported as pads. */
    private fun handleIntent(intent: Intent?) {
        intent ?: return
        val uris: List<Uri> = when (intent.action) {
            Intent.ACTION_SEND -> listOfNotNull(intent.parcelable(Intent.EXTRA_STREAM))
            Intent.ACTION_SEND_MULTIPLE -> intent.parcelableList(Intent.EXTRA_STREAM)
            Intent.ACTION_VIEW -> listOfNotNull(intent.data)
            else -> emptyList()
        }
        if (uris.isNotEmpty()) container.incoming.value = container.incoming.value + uris
    }

    @Suppress("DEPRECATION")
    private inline fun <reified T : Parcelable> Intent.parcelable(key: String): T? =
        if (Build.VERSION.SDK_INT >= 33) getParcelableExtra(key, T::class.java) else getParcelableExtra<T>(key)

    @Suppress("DEPRECATION")
    private inline fun <reified T : Parcelable> Intent.parcelableList(key: String): List<T> =
        (if (Build.VERSION.SDK_INT >= 33) getParcelableArrayListExtra(key, T::class.java) else getParcelableArrayListExtra<T>(key))
            .orEmpty()
}
