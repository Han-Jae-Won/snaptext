package com.snaptext.ocr

import android.graphics.Bitmap
import android.os.SystemClock
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Google ML Kit on-device Korean (+ Latin) text recognition, returning the same result shape as [OcrEngine]. */
object MlKitOcr {
    private val recognizer by lazy { TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build()) }

    suspend fun recognize(src: Bitmap): OcrResult {
        val t0 = SystemClock.elapsedRealtime()
        val text = suspendCancellableCoroutine { cont ->
            recognizer.process(InputImage.fromBitmap(src, 0))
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
