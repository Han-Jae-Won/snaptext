package com.snaptext

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.snaptext.ui.CameraScreen
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow

/** Volume-key presses, forwarded to the camera screen as shutter presses. */
object ShutterKey {
    internal val presses = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val events: SharedFlow<Unit> = presses
    @Volatile var enabled = false
}

/** An image another app shared to us ("공유 → 스냅텍스트"), waiting to be read. */
object IncomingImage {
    val uri = MutableStateFlow<Uri?>(null)
}

/** One-shot launch actions triggered by Quick Settings tile or launcher shortcuts. */
object LaunchAction {
    const val ACTION_SCAN = "com.snaptext.action.SCAN"
    const val ACTION_QUICK_COPY = "com.snaptext.action.QUICK_COPY"
    const val ACTION_OPEN_GALLERY = "com.snaptext.action.OPEN_GALLERY"

    val pending = MutableStateFlow<String?>(null)
}

private val Brand = Color(0xFF2F6BFF)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handleIntent(intent)
        removeOldTypoFixModel()
        val repo = SettingsRepository.get(this)
        setContent {
            val settings by repo.settings.collectAsStateWithLifecycle()
            val dark = when (settings.theme) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            val context = LocalContext.current
            // Android 12+: follow the wallpaper colours (Material You); older phones keep the brand blue.
            val colors = when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
                    if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
                dark -> darkColorScheme(primary = Color(0xFF8AB0FF))
                else -> lightColorScheme(primary = Brand)
            }
            MaterialTheme(colorScheme = colors) {
                CameraScreen()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_SEND -> {
                val uri: Uri? = if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                // Only content:// from another app's provider; a file:// path or our own provider could
                // make this app open its own private files on another app's behalf.
                if (uri != null && uri.scheme == "content" && uri.authority != "$packageName.fileprovider") {
                    IncomingImage.uri.value = uri
                }
            }
            LaunchAction.ACTION_SCAN,
            LaunchAction.ACTION_QUICK_COPY,
            LaunchAction.ACTION_OPEN_GALLERY,
            -> LaunchAction.pending.value = intent.action
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (ShutterKey.enabled && (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_UP)) {
            if (event.repeatCount == 0) ShutterKey.presses.tryEmit(Unit)
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    /** The removed "다듬기" feature could download a ~1.6GB model; free that space if it is still there. */
    private fun removeOldTypoFixModel() {
        Thread {
            runCatching {
                getExternalFilesDir(null)?.resolve("models")?.takeIf { it.exists() }?.deleteRecursively()
                getSharedPreferences("local_llm", MODE_PRIVATE).edit().clear().apply()
            }
        }.start()
    }
}
