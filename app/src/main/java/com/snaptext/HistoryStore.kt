package com.snaptext

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.OutputStream

/** One saved capture: the photo and the text read from it. */
data class HistoryItem(
    val id: Long,
    val photo: File,
    val textFile: File,
    val pinned: Boolean = false,
    /** The text was read as handwriting. */
    val handwriting: Boolean = false,
    /** More than 1 for a PDF: [photo] is its first page, the text is from all of them. */
    val pages: Int = 1,
) {
    val text: String get() = runCatching { textFile.readText() }.getOrDefault("")
}

/** Keeps captures (photo + text) in the app's private storage. */
class HistoryStore(context: Context) {
    private val settings = SettingsRepository.get(context).settings
    private val dir = File(context.filesDir, "history").apply { mkdirs() }
    private val pinnedFile = File(dir, "pinned.txt")

    /** Reserves a unique id, so a result can show before its files are written with [save]. */
    fun newId(): Long = synchronized(lock) {
        val id = maxOf(System.currentTimeMillis(), lastId + 1)
        lastId = id
        id
    }

    fun save(photo: Bitmap, text: String): Long = newId().also { save(it, photo, text) }

    /** Writes the photo (scaled down to [MAX_PHOTO_SIDE]) and text under a reserved [id]. */
    fun save(id: Long, photo: Bitmap, text: String, handwriting: Boolean = false, pages: Int = 1) {
        val scaled = scaledForStorage(photo)
        try {
            synchronized(lock) {
                File(dir, "$id.jpg").outputStream().use { scaled.compress(Bitmap.CompressFormat.JPEG, 85, it) }
                File(dir, "$id.txt").writeText(text)
                markHandwritingLocked(id, handwriting)
                if (pages > 1) pagesFile(id).writeText(pages.toString())
                trimLocked()
            }
        } finally {
            if (scaled !== photo) scaled.recycle()
        }
    }

    fun updateText(id: Long, text: String) = synchronized(lock) {
        val f = File(dir, "$id.txt")
        if (f.exists()) f.writeText(text)
    }

    /** A re-read replaces the text and how it was read. */
    fun updateReading(id: Long, text: String, handwriting: Boolean) = synchronized(lock) {
        val f = File(dir, "$id.txt")
        if (f.exists()) {
            f.writeText(text)
            markHandwritingLocked(id, handwriting)
        }
    }

    /** An empty file next to the photo marks a capture that was read as handwriting. */
    private fun handwritingFile(id: Long) = File(dir, "$id.hand")

    private fun markHandwritingLocked(id: Long, on: Boolean) {
        if (on) handwritingFile(id).writeText("") else handwritingFile(id).delete()
    }

    /** Holds the number of pages of a PDF; a photo has no such file. */
    private fun pagesFile(id: Long) = File(dir, "$id.pages")

    private fun chatFile(id: Long) = File(dir, "$id.chat.json")

    /** The chat about a capture, as saved by [saveChat]; deleted together with the capture. */
    fun loadChat(id: Long): String? = synchronized(lock) {
        chatFile(id).takeIf { it.exists() }?.let { f -> runCatching { f.readText() }.getOrNull() }
    }

    /** Null removes the chat. */
    fun saveChat(id: Long, json: String?) = synchronized(lock) {
        if (json == null) chatFile(id).delete() else chatFile(id).writeText(json)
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
                    HistoryItem(
                        id, f, File(dir, "$id.txt"),
                        pinned = id in pinned,
                        handwriting = handwritingFile(id).exists(),
                        pages = pagesFile(id).takeIf { it.exists() }?.let { p -> runCatching { p.readText().trim().toInt() }.getOrNull() } ?: 1,
                    )
                }
            }
            .sortedWith(compareByDescending<HistoryItem> { it.pinned }.thenByDescending { it.id })
    }

    private fun deleteLocked(id: Long) {
        File(dir, "$id.jpg").delete()
        File(dir, "$id.txt").delete()
        chatFile(id).delete()
        handwritingFile(id).delete()
        pagesFile(id).delete()
        val pinned = readPinnedLocked()
        if (pinned.remove(id)) writePinnedLocked(pinned)
    }

    /** Deletes the oldest records over the limit the user chose. */
    fun trim() = synchronized(lock) { trimLocked() }

    private fun trimLocked() {
        val limit = settings.value.historyLimit
        if (limit > 0) overLimit(listLocked(), limit).forEach { deleteLocked(it.id) }
    }

    /** The list of pinned records, for a backup. */
    fun pins(): String? = synchronized(lock) { pinnedFile.takeIf { it.exists() }?.readText() }

    /** Hands the files of every record to [use], one at a time, so saving a new photo never waits long. */
    fun eachFile(use: (File) -> Unit) {
        val names = synchronized(lock) { dir.list().orEmpty().filter(Backup::isHistoryFile) }
        for (name in names.sorted()) synchronized(lock) { File(dir, name).takeIf { it.isFile }?.let(use) }
    }

    /** Takes in the records unpacked to [from]; those already here stay as they are. Returns how many are new. */
    fun restore(from: File): Int = synchronized(lock) {
        val files = from.listFiles().orEmpty().filter { Backup.isHistoryFile(it.name) }
        val pins = File(from, pinnedFile.name).takeIf { it.exists() }?.readLines().orEmpty().mapNotNull { it.trim().toLongOrNull() }
        val pinned = readPinnedLocked()
        var added = 0
        files.groupBy { it.name.substringBefore('.') }.forEach { (id, own) ->
            val photo = own.firstOrNull { it.name == "$id.jpg" } ?: return@forEach
            if (File(dir, photo.name).exists()) return@forEach
            // The photo goes last: a record without one is not listed.
            for (f in own - photo + photo) f.copyTo(File(dir, f.name), overwrite = true)
            if (id.toLong() in pins) pinned += id.toLong()
            added++
        }
        writePinnedLocked(pinned)
        added
    }

    companion object {
        /** From this many on, the user is asked whether to keep them all. */
        const val ASK_FROM = 200

        /** The oldest of [items] (newest first) that don't fit in [limit]; pinned ones don't count. */
        fun overLimit(items: List<HistoryItem>, limit: Int) = items.filterNot { it.pinned }.drop(limit)

        /** Long side of saved photos: plenty to read and re-recognise text, about a third of the camera's size. */
        const val MAX_PHOTO_SIDE = 2048
        private val lock = Any()
        private var lastId = 0L

        /** [photo] at the size it is kept in; the same bitmap when it is small enough already. */
        fun scaledForStorage(photo: Bitmap): Bitmap {
            val longest = maxOf(photo.width, photo.height)
            if (longest <= MAX_PHOTO_SIDE) return photo
            val s = MAX_PHOTO_SIDE.toFloat() / longest
            return Bitmap.createScaledBitmap(
                photo, maxOf(1, (photo.width * s).toInt()), maxOf(1, (photo.height * s).toInt()), true,
            )
        }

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
        fun saveToGallery(context: Context, file: File): Boolean =
            saveToGallery(context, "SnapText_${file.nameWithoutExtension}.jpg", "image/jpeg") { out ->
                file.inputStream().use { it.copyTo(out) }
            }

        /** Puts a new image into the phone's gallery (Pictures/SnapText); [write] fills it. */
        fun saveToGallery(context: Context, name: String, mime: String, write: (OutputStream) -> Unit): Boolean {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, name)
                put(MediaStore.Images.Media.MIME_TYPE, mime)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/SnapText")
                }
            }
            val resolver = context.contentResolver
            val uri = runCatching { resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) }.getOrNull()
                ?: return false
            val ok = runCatching { resolver.openOutputStream(uri)?.use(write) != null }.getOrDefault(false)
            if (!ok) runCatching { resolver.delete(uri, null, null) }
            return ok
        }
    }
}
