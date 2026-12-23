package com.snaptext.ocr

import android.graphics.Bitmap
import android.os.SystemClock
import com.snaptext.HandwritingFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Second reading of a photo with the downloaded handwriting model. ML Kit always reads first; see [HandwritingChoice]. */
object HandwritingOcr {
    /** The models take a few hundred MB while they run, so photos take turns. */
    private val turn = Mutex()

    /** Reads [src]; boxes come back in its pixels. The files must have been checked ([com.snaptext.HandwritingModel.usableFiles]). */
    suspend fun recognize(src: Bitmap, files: HandwritingFiles, mergeParagraphs: Boolean): OcrResult =
        turn.withLock {
            withContext(Dispatchers.Default) {
                val t0 = SystemClock.elapsedRealtime()
                val image = pixels(src)
                // Opened per photo: loading takes a fraction of a second, and idle models would hold on to the memory.
                val read = HandwritingReader(files.detector, files.recognizer, files.dictionary).use { reader ->
                    reader.read(image) { ensureActive() }
                }
                val pieces = read.scaled(src.width.toFloat() / image.w).map { it.copy(text = fixDigits(it.text)) }
                OcrResult(
                    text = joinLines(pieces.map { it.box to it.text }, mergeParagraphs = mergeParagraphs).trim(),
                    pieces = pieces,
                    boxCount = pieces.size,
                    imageWidth = src.width,
                    imageHeight = src.height,
                    elapsedMs = SystemClock.elapsedRealtime() - t0,
                    // ML Kit's poor reading of handwriting must not count as a shaken photo, so only the sharpness does.
                    blurry = ImageQuality.stats(src).blurVariance < ImageQuality.BLURRY_VARIANCE,
                    handwriting = true,
                )
            }
        }

    private fun pixels(src: Bitmap): RgbImage {
        // Halving first keeps thin strokes: one bilinear step from a full-size photo would skip pixels.
        var work = src
        while (maxOf(work.width, work.height) >= 2 * HandwritingReader.PHOTO_SIDE) work = replaced(work, src, ImageQuality.scaledBy(work, 0.5f))
        work = replaced(work, src, ImageQuality.scaledTo(work, HandwritingReader.PHOTO_SIDE))
        val px = IntArray(work.width * work.height)
        work.getPixels(px, 0, work.width, 0, 0, work.width, work.height)
        val image = RgbImage(px, work.width, work.height)
        if (work !== src) work.recycle()
        return image
    }

    private fun replaced(old: Bitmap, src: Bitmap, new: Bitmap): Bitmap {
        if (old !== src && old !== new) old.recycle()
        return new
    }
}
