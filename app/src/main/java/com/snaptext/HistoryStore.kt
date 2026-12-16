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
data class HistoryItem(
    val id: Long,
    val photo: File,
    val textFile: File,
    val pinned: Boolean = false,
) {
    val text: String get() = runCatching { textFile.readText() }.getOrDefault("")
}

/** Keeps captures (photo + text) in the app's private storage. */
class HistoryStore(context: Context) {
    private val dir = File(context.filesDir, "history").apply { mkdirs() }
    private val pinnedFile = File(dir, "pinned.txt")

    fun save(photo: Bitmap, text: String): Long = synchronized(lock) {
        val id = maxOf(System.currentTimeMillis(), lastId + 1)
        lastId = id
        File(dir, "$id.jpg").outputStream().use { photo.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        File(dir, "$id.txt").writeText(text)
        trimLocked()
        id
    }

    fun updateText(id: Long, text: String) = synchronized(lock) {
        val f = File(dir, "$id.txt")
        if (f.exists()) f.writeText(text)
    }

    fun list(): List<HistoryItem> = synchronized(lock) { listLocked() }

    fun delete(id: Long) = synchronized(lock) { deleteLocked(id) }

    fun togglePin(id: Long): Boolean = synchronized(lock) {
        val pinned = readPinnedLocked()
        val nowPinned = if (id in pinned) {
            pinned.remove(id)
            false
        } else {
            pinned.add(id)
            true
        }
        writePinnedLocked(pinned)
        nowPinned
    }

    private fun readPinnedLocked(): MutableSet<Long> =
        if (!pinnedFile.exists()) {
            mutableSetOf()
        } else {
            runCatching { pinnedFile.readLines().mapNotNull { it.trim().toLongOrNull() }.toMutableSet() }
                .getOrDefault(mutableSetOf())
        }

    private fun writePinnedLocked(ids: Set<Long>) {
        if (ids.isEmpty()) {
            pinnedFile.delete()
        } else {
            pinnedFile.writeText(ids.sortedDescending().joinToString("\n"))
        }
    }

    private fun listLocked(): List<HistoryItem> {
        val pinned = readPinnedLocked()
        return dir.listFiles { f -> f.name.endsWith(".jpg") }.orEmpty()
            .mapNotNull { f ->
                f.nameWithoutExtension.toLongOrNull()?.let { id ->
                    HistoryItem(id, f, File(dir, "$id.txt"), pinned = id in pinned)
                }
            }
            .sortedWith(compareByDescending<HistoryItem> { it.pinned }.thenByDescending { it.id })
    }

    private fun deleteLocked(id: Long) {
        File(dir, "$id.jpg").delete()
        File(dir, "$id.txt").delete()
        val pinned = readPinnedLocked()
        if (pinned.remove(id)) writePinnedLocked(pinned)
    }

    private fun trimLocked() {
        listLocked().filterNot { it.pinned }.drop(MAX_ITEMS).forEach { deleteLocked(it.id) }
    }

    companion object {
        const val MAX_ITEMS = 200
        private val lock = Any()
        private var lastId = 0L

        fun photoFile(context: Context, id: Long) = File(File(context.filesDir, "history"), "$id.jpg")

        fun thumbnail(file: File, maxSide: Int = 240): Bitmap? {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= maxSide && bounds.outHeight / (sample * 2) >= maxSide) sample *= 2
            return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
        }

        /** Copies a saved photo into the phone's gallery (Pictures/SnapText). */
        fun saveToGallery(context: Context, file: File): Boolean {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "SnapText_${file.nameWithoutExtension}.jpg")
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/SnapText")
                }
            }
            val resolver = context.contentResolver
            val uri = runCatching { resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) }.getOrNull()
                ?: return false
            val ok = runCatching {
                resolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } } != null
            }.getOrDefault(false)
            if (!ok) runCatching { resolver.delete(uri, null, null) }
            return ok
        }
    }
}
