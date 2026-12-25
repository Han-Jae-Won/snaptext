package com.snaptext

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.snaptext.ui.CameraScreen
import com.snaptext.ui.theme.SnapTextTheme
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow

/** Volume-key presses, forwarded to the camera screen as shutter presses. */
object ShutterKey {
    internal val presses = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val events: SharedFlow<Unit> = presses
    @Volatile var enabled = false
}

/** Images or a PDF from another app ("공유 → 스냅텍스트" or opened with it), waiting to be read. */
object IncomingFiles {
    val uris = MutableStateFlow<List<Uri>>(emptyList())
}

/** One-shot launch actions triggered by Quick Settings tile or launcher shortcuts. */
object LaunchAction {
    const val ACTION_SCAN = "com.snaptext.action.SCAN"
    const val ACTION_QUICK_COPY = "com.snaptext.action.QUICK_COPY"
    const val ACTION_OPEN_GALLERY = "com.snaptext.action.OPEN_GALLERY"
    const val ACTION_FIND = "com.snaptext.action.FIND"
    // From the widget and the reminders: a shelf of "도구".
    const val ACTION_QUOTES = "com.snaptext.action.QUOTES"
    const val ACTION_QUIZ = "com.snaptext.action.QUIZ"
    const val ACTION_COUPONS = "com.snaptext.action.COUPONS"

    val pending = MutableStateFlow<String?>(null)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handleIntent(intent)
        val repo = SettingsRepository.get(this)
        // An app that was stopped by hand lost its alarm.
        Reminders.schedule(this)
        setContent {
            val settings by repo.settings.collectAsStateWithLifecycle()
            // Keeps private documents out of screenshots and the list of recent apps.
            LaunchedEffect(settings.privateMode) {
                if (settings.privateMode) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
            val dark = when (settings.theme) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            SnapTextTheme(dark = dark) {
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
                receive(listOfNotNull(uri))
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val uris: List<Uri>? = if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION") intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
                }
                receive(uris.orEmpty())
            }
            Intent.ACTION_VIEW -> receive(listOfNotNull(intent.data))
            LaunchAction.ACTION_SCAN,
            LaunchAction.ACTION_QUICK_COPY,
            LaunchAction.ACTION_OPEN_GALLERY,
            LaunchAction.ACTION_FIND,
            LaunchAction.ACTION_QUOTES,
            LaunchAction.ACTION_QUIZ,
            LaunchAction.ACTION_COUPONS,
            -> LaunchAction.pending.value = intent.action
        }
    }

    private fun receive(uris: List<Uri>) {
        // Only content:// from another app's provider; a file:// path or our own provider could
        // make this app open its own private files on another app's behalf.
        val others = uris.filter { it.scheme == "content" && it.authority != "$packageName.fileprovider" }
        if (others.isNotEmpty()) IncomingFiles.uris.value = others
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (ShutterKey.enabled && (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_UP)) {
            if (event.repeatCount == 0) ShutterKey.presses.tryEmit(Unit)
            return true
        }
        return super.onKeyDown(keyCode, event)
    }
}
