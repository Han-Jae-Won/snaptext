package com.snaptext.ocr

import android.graphics.Bitmap
import android.os.SystemClock
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Lightweight live-preview detection result in upright image coordinates. */
data class LiveScanResult(
    val boxes: List<TextBox>,
    val imageWidth: Int,
    val imageHeight: Int,
    val codes: List<LiveCode> = emptyList(),
)

/** A QR code or barcode seen in the live preview. */
data class LiveCode(
    val kind: Kind,
    val value: String,
    val label: String,
    val ssid: String? = null,
    val password: String? = null,
) {
    enum class Kind { URL, WIFI, TEXT }
}

/** Google ML Kit on-device text recognition (bundled models, works offline). */
object MlKitOcr {
    // Korean model also reads Latin letters and digits.
    private val korean by lazy { TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build()) }
    // Latin-only model: no Hangul guesses, better for codes, receipts and account numbers.
    private val latin by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    private val barcodes by lazy { BarcodeScanning.getClient() }

    suspend fun recognize(src: Bitmap, lang: OcrLanguage, mergeParagraphs: Boolean = true): OcrResult {
        val t0 = SystemClock.elapsedRealtime()
        val client = if (lang == OcrLanguage.ENGLISH) latin else korean
        val text = suspendCancellableCoroutine { cont ->
            client.process(InputImage.fromBitmap(src, 0))
                .addOnSuccessListener { cont.resume(it) }
                .addOnFailureListener { cont.resumeWithException(it) }
        }
        val pieces = text.textBlocks.flatMap { it.lines }.mapNotNull { line ->
            val pts = line.cornerPoints ?: return@mapNotNull null
            if (pts.size != 4 || line.text.isBlank()) return@mapNotNull null
            OcrPiece(TextBox(pts.map { Pt(it.x.toFloat(), it.y.toFloat()) }, line.confidence), line.text)
        }
        val ms = SystemClock.elapsedRealtime() - t0
        return OcrResult(
            text = joinLines(pieces.map { it.box to it.text }, mergeParagraphs = mergeParagraphs).trim(),
            pieces = pieces,
            boxCount = pieces.size,
            imageWidth = src.width,
            imageHeight = src.height,
            elapsedMs = ms,
        )
    }

    /** Fast non-blocking box detection for CameraX ImageAnalysis live preview. */
    fun detectLiveAsync(
        bitmap: Bitmap,
        rotationDegrees: Int,
        lang: OcrLanguage,
        onResult: (LiveScanResult) -> Unit,
        onComplete: () -> Unit,
    ) {
        val client = if (lang == OcrLanguage.ENGLISH) latin else korean
        val rotated = rotationDegrees == 90 || rotationDegrees == 270
        val uprightW = if (rotated) bitmap.height else bitmap.width
        val uprightH = if (rotated) bitmap.width else bitmap.height
        val image = InputImage.fromBitmap(bitmap, rotationDegrees)
        // Codes first (fast), then text; the bitmap is freed once both are done.
        barcodes.process(image).continueWith { task ->
            if (task.isSuccessful) task.result.orEmpty().mapNotNull(::toLiveCode) else emptyList()
        }.addOnCompleteListener { codesTask ->
            val codes = if (codesTask.isSuccessful) codesTask.result.orEmpty() else emptyList()
            client.process(image)
                .addOnSuccessListener { text ->
                    val boxes = text.textBlocks.flatMap { it.lines }.mapNotNull { line ->
                        val pts = line.cornerPoints ?: return@mapNotNull null
                        if (pts.size != 4 || line.text.isBlank()) return@mapNotNull null
                        TextBox(pts.map { Pt(it.x.toFloat(), it.y.toFloat()) }, line.confidence)
                    }
                    onResult(LiveScanResult(boxes, uprightW, uprightH, codes))
                }
                .addOnCompleteListener {
                    bitmap.recycle()
                    onComplete()
                }
        }
    }

    private fun toLiveCode(b: Barcode): LiveCode? {
        val raw = b.rawValue?.takeIf { it.isNotBlank() } ?: return null
        b.wifi?.let { w ->
            val ssid = w.ssid.orEmpty()
            return LiveCode(LiveCode.Kind.WIFI, raw, "Wi-Fi 연결 · ${ssid.take(16)}", ssid.ifEmpty { null }, w.password.orEmpty())
        }
        val url = b.url?.url ?: raw.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }
        if (url != null) {
            return LiveCode(LiveCode.Kind.URL, url, "열기 · " + url.removePrefix("https://").removePrefix("http://").take(24))
        }
        return LiveCode(LiveCode.Kind.TEXT, raw, "복사 · ${raw.take(20)}")
    }
}
