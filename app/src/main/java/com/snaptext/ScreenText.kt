package com.snaptext

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import com.snaptext.ocr.MlKitOcr
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * "화면 글자 읽기": a Quick Settings tile that reads the text on whatever is on screen right now
 * (an image in a chat, an app that blocks copying) and copies it. Android asks for screen-capture
 * permission each time; nothing is recorded, one frame is read and thrown away.
 */
class ScreenTextTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        val intent = Intent(this, ScreenCaptureActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        if (Build.VERSION.SDK_INT >= 34) {
            val pi = PendingIntent.getActivity(this, 1, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            startActivityAndCollapse(pi)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}

/** Invisible activity that only asks for screen-capture permission, then hands off to [ScreenCaptureService]. */
class ScreenCaptureActivity : ComponentActivity() {
    private val ask = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data
        if (result.resultCode == RESULT_OK && data != null) {
            val service = Intent(this, ScreenCaptureService::class.java)
                .putExtra(ScreenCaptureService.EXTRA_CODE, result.resultCode)
                .putExtra(ScreenCaptureService.EXTRA_DATA, data)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(service) else startService(service)
        }
        finish()
        overridePendingTransitionCompat()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            val mpm = getSystemService(MediaProjectionManager::class.java)
            runCatching { ask.launch(mpm.createScreenCaptureIntent()) }.onFailure { finish() }
        }
    }

    @Suppress("DEPRECATION")
    private fun overridePendingTransitionCompat() = overridePendingTransition(0, 0)
}

/** Grabs one frame of the screen, reads its text with ML Kit, saves it to history and copies it. */
class ScreenCaptureService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val main = Handler(Looper.getMainLooper())

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startAsForeground()
        val code = intent?.getIntExtra(EXTRA_CODE, 0) ?: 0
        val data: Intent? = if (Build.VERSION.SDK_INT >= 33) {
            intent?.getParcelableExtra(EXTRA_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION") intent?.getParcelableExtra(EXTRA_DATA)
        }
        if (data == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        scope.launch {
            try {
                val bitmap = captureOnce(code, data)
                if (bitmap == null) {
                    toast("화면을 가져오지 못했어요.")
                } else {
                    try {
                        readAndCopy(bitmap)
                    } finally {
                        if (!bitmap.isRecycled) bitmap.recycle()
                    }
                }
            } catch (t: Throwable) {
                Log.e(TAG, "Screen text failed", t)
                toast("화면 글자 읽기 실패: ${t.message ?: t.javaClass.simpleName}")
            } finally {
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private suspend fun captureOnce(code: Int, data: Intent): Bitmap? {
        val mpm = getSystemService(MediaProjectionManager::class.java)
        val projection: MediaProjection = mpm.getMediaProjection(code, data) ?: return null
        // Set when the system ends the capture (for example the user stops it), so we stop waiting.
        var onStopped: (() -> Unit)? = null
        projection.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                onStopped?.invoke()
            }
        }, main)
        // Let the permission dialog and the notification shade slide away first.
        delay(450)
        val metrics = screenMetrics()
        val w = metrics.widthPixels
        val h = metrics.heightPixels
        val reader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2)
        var display: VirtualDisplay? = null
        try {
            // Some screens (secure windows, some devices) never deliver a frame: give up instead of waiting forever.
            return withTimeoutOrNull(FRAME_TIMEOUT_MS) {
                suspendCancellableCoroutine<Bitmap?> { cont ->
                    onStopped = { if (cont.isActive) cont.resume(null) }
                    reader.setOnImageAvailableListener({ r ->
                        val image = runCatching { r.acquireLatestImage() }.getOrNull() ?: return@setOnImageAvailableListener
                        r.setOnImageAvailableListener(null, null)
                        val bitmap = image.use { toBitmap(it, w, h) }
                        if (cont.isActive) cont.resume(bitmap)
                    }, main)
                    display = projection.createVirtualDisplay(
                        "snaptext-screen", w, h, metrics.densityDpi,
                        DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, reader.surface, null, main,
                    )
                }
            }
        } finally {
            onStopped = null
            display?.release()
            reader.close()
            projection.stop()
        }
    }

    /**
     * Copies an RGBA frame into a bitmap. Some devices leave out the padding after the last row, so the
     * buffer can be shorter than rowStride × height; then it is padded before the copy.
     */
    private fun toBitmap(image: android.media.Image, w: Int, h: Int): Bitmap {
        val plane = image.planes[0]
        val rowPx = plane.rowStride / plane.pixelStride
        val needed = plane.rowStride * h
        val src = plane.buffer
        val buffer = if (src.remaining() >= needed) src else {
            java.nio.ByteBuffer.allocate(needed).apply {
                put(src)
                rewind()
            }
        }
        val full = Bitmap.createBitmap(rowPx, h, Bitmap.Config.ARGB_8888)
        full.copyPixelsFromBuffer(buffer)
        return if (rowPx == w) full else Bitmap.createBitmap(full, 0, 0, w, h).also { full.recycle() }
    }

    private fun screenMetrics(): DisplayMetrics {
        val wm = getSystemService(WindowManager::class.java)
        val metrics = DisplayMetrics()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.currentWindowMetrics.bounds
            metrics.widthPixels = bounds.width()
            metrics.heightPixels = bounds.height()
            metrics.densityDpi = resources.displayMetrics.densityDpi
        } else {
            @Suppress("DEPRECATION") wm.defaultDisplay.getRealMetrics(metrics)
        }
        return metrics
    }

    private suspend fun readAndCopy(bitmap: Bitmap) {
        val settings = SettingsRepository.get(this).settings.value
        val result = WordFixes.apply(MlKitOcr.recognize(bitmap, settings.language, settings.mergeParagraphs), CollectionStore.get(this).wordFixes())
        val text = result.text
        if (text.isBlank()) {
            toast("화면에서 글자를 찾지 못했어요.")
            return
        }
        if (!settings.privateMode) withContext(Dispatchers.IO) { runCatching { HistoryStore(applicationContext).save(bitmap, text) } }
        ShareHelper.copyToClipboard(this, text, "화면 글자 복사됨 · ${text.length}자")
    }

    private fun toast(msg: String) = main.post { android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_SHORT).show() }

    private fun startAsForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "화면 글자 읽기", NotificationManager.IMPORTANCE_LOW))
        }
        val notification = (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Notification.Builder(this, CHANNEL) else Notification.Builder(this))
            .setSmallIcon(R.drawable.ic_tile_scan)
            .setContentTitle("화면 글자 읽는 중…")
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_CODE = "code"
        const val EXTRA_DATA = "data"
        private const val CHANNEL = "screen_text"
        private const val NOTIFICATION_ID = 42
        private const val TAG = "SnapText"
        private const val FRAME_TIMEOUT_MS = 5_000L
    }
}

