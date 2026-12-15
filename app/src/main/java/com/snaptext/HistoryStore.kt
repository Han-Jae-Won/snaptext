package com.snaptext

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File

/** One saved capture: the photo and the text read from it. */
data class HistoryItem(val id: Long, val photo: File, val textFile: File) {
    val text: String get() = runCatching { textFile.readText() }.getOrDefault("")
}

/** Keeps captures (photo + text) in the app's private storage. */
class HistoryStore(context: Context) {
    private val dir = File(context.filesDir, "history").apply { mkdirs() }

    fun save(photo: Bitmap, text: String): Long {
        val id = System.currentTimeMillis()
        File(dir, "$id.jpg").outputStream().use { photo.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        File(dir, "$id.txt").writeText(text)
        trim()
        return id
    }

    fun updateText(id: Long, text: String) {
        val f = File(dir, "$id.txt")
        if (f.exists()) f.writeText(text)
    }

    fun list(): List<HistoryItem> =
        dir.listFiles { f -> f.name.endsWith(".jpg") }.orEmpty()
            .mapNotNull { f -> f.nameWithoutExtension.toLongOrNull()?.let { HistoryItem(it, f, File(dir, "$it.txt")) } }
            .sortedByDescending { it.id }

    fun delete(id: Long) {
        File(dir, "$id.jpg").delete()
        File(dir, "$id.txt").delete()
    }

    private fun trim() {
        list().drop(MAX_ITEMS).forEach { delete(it.id) }
    }

    companion object {
        const val MAX_ITEMS = 200

        fun photoFile(context: Context, id: Long) = File(File(context.filesDir, "history"), "$id.jpg")

        fun thumbnail(file: File, maxSide: Int = 240): Bitmap? {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, bounds)
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= maxSide && bounds.outHeight / (sample * 2) >= maxSide) sample *= 2
            return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
        }

        /** Copies a saved photo into the phone's gallery (Pictures/SnapText). */
        fun saveToGallery(context: Context, file: File): Boolean = runCatching {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "SnapText_${file.nameWithoutExtension}.jpg")
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/SnapText")
                }
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
            resolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } } ?: return false
            true
        }.getOrDefault(false)
    }
}
