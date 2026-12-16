package com.snaptext.ocr

import android.graphics.Bitmap
import android.os.SystemClock
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Google ML Kit on-device text recognition (bundled models, works offline). */
object MlKitOcr {
    // Korean model also reads Latin letters and digits.
    private val korean by lazy { TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build()) }
    // Latin-only model: no Hangul guesses, better for codes, receipts and account numbers.
    private val latin by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    suspend fun recognize(src: Bitmap, lang: OcrLanguage): OcrResult {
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
            text = joinLines(pieces.map { it.box to it.text }, mergeParagraphs = true).trim(),
            pieces = pieces,
            boxCount = pieces.size,
            imageWidth = src.width,
            imageHeight = src.height,
            timings = OcrTimings(0, 0, ms, ms),
        )
    }
}
