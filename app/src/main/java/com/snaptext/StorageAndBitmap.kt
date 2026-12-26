package com.snaptext

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File

/**
 * Shared bitmap decoding, downsampling, and safe disposal rules used across
 * HistoryStore, PdfExporter, redaction, and multi-page flows to reduce OOM risk.
 */
object BitmapLoader {
    /** Decodes [file] downsampled so neither side is far larger than [maxSide]. */
    fun decodeDownsampled(file: File, maxSide: Int): Bitmap? {
        if (!file.isFile || maxSide <= 0) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= maxSide && bounds.outHeight / (sample * 2) >= maxSide) {
            sample *= 2
        }
        return runCatching {
            BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
        }.getOrNull()
    }

    /** Returns [bitmap] scaled so its longest side is at most [maxSide]; returns [bitmap] itself if already small enough. */
    fun scaleDownIfNeeded(bitmap: Bitmap, maxSide: Int): Bitmap {
        val longest = maxOf(bitmap.width, bitmap.height)
        if (longest <= maxSide || maxSide <= 0) return bitmap
        val ratio = maxSide.toFloat() / longest
        val w = maxOf(1, (bitmap.width * ratio).toInt())
        val h = maxOf(1, (bitmap.height * ratio).toInt())
        return Bitmap.createScaledBitmap(bitmap, w, h, true)
    }

    /** Recycles [bitmap] only if non-null and not already recycled. */
    fun recycleQuietly(bitmap: Bitmap?) {
        if (bitmap != null && !bitmap.isRecycled) bitmap.recycle()
    }
}

/**
 * Shared temporary/private file cleanup rules so cancels, deletions, and redactions
 * leave no stray unredacted copies behind.
 */
object TempFileRules {
    /** Safely deletes each file in [files] if it exists. Returns how many files were deleted. */
    fun deleteFiles(files: Iterable<File?>): Int {
        var count = 0
        for (file in files) {
            if (file != null && file.exists() && runCatching { file.delete() }.getOrDefault(false)) {
                count++
            }
        }
        return count
    }

    /** Deletes all files and subdirectories inside [dir] without removing [dir] itself. */
    fun clearDirectoryContents(dir: File): Int {
        if (!dir.isDirectory) return 0
        var count = 0
        dir.listFiles().orEmpty().forEach { child ->
            if (runCatching { child.deleteRecursively() }.getOrDefault(false)) count++
        }
        return count
    }

    /** Removes previously generated PDF/text files from the app's share cache directory. */
    fun clearShareCache(context: Context): Int = clearDirectoryContents(File(context.cacheDir, "pdf"))
}
