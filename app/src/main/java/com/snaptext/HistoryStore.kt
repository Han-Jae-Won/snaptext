package com.snaptext

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import org.json.JSONArray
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
    /** More than 1 for a PDF or for photos read together: [photo] is the first page, the text is from all of them. */
    val pages: Int = 1,
    /** The photos of all pages when several were read together; empty for one photo, and for a PDF. */
    val photos: List<File> = emptyList(),
    val labels: List<String> = emptyList(),
    /** When the text last changed, so a list of records differs after an edit. */
    val changedAt: Long = 0,
) {
    val text: String get() = runCatching { textFile.readText() }.getOrDefault("")
}

/** Keeps captures (photo + text) in the app's private storage. */
class HistoryStore internal constructor(root: File, private val limit: () -> Int) {
    constructor(context: Context) : this(
        context.filesDir,
        SettingsRepository.get(context).settings.let { settings -> { settings.value.historyLimit } },
    )

    private val dir = File(root, "history").apply { mkdirs() }
    /** Records just deleted, until they can't be brought back any more. */
    private val trash = File(root, "history_deleted")
    private val pinnedFile = File(dir, "pinned.txt")
    private val schemaFile = File(dir, "schema.version")

    init {
        synchronized(lock) { ensureSchemaVersionLocked() }
    }

    /** Current on-disk schema version (0 for legacy unversioned directories before first open). */
    fun schemaVersion(): Int = synchronized(lock) {
        schemaFile.takeIf { it.exists() }?.readText()?.trim()?.toIntOrNull() ?: 0
    }

    /**
     * Migrates older on-disk record layouts to [SCHEMA_VERSION] in one place so existing
     * captures remain readable across app updates.
     */
    private fun ensureSchemaVersionLocked() {
        val current = schemaFile.takeIf { it.exists() }?.readText()?.trim()?.toIntOrNull() ?: 0
        if (current >= SCHEMA_VERSION) return
        // v0 -> v1: legacy records already store photo/text/parts/labels sidecar files.
        // Recording SCHEMA_VERSION marks the directory as verified under the v1 layout.
        dir.mkdirs()
        schemaFile.writeText(SCHEMA_VERSION.toString())
    }

    /** Reserves a unique id, so a result can show before its files are written with [save]. */
    fun newId(): Long = synchronized(lock) {
        val id = maxOf(System.currentTimeMillis(), lastId + 1)
        lastId = id
        id
    }

    fun save(photo: Bitmap, text: String): Long = newId().also { save(it, photo, text) }

    /**
     * Writes the photo (scaled down to [MAX_PHOTO_SIDE]) and text under a reserved [id]. Without [trim] no old
     * record makes room for this one: for pages that end up in one record.
     */
    fun save(id: Long, photo: Bitmap, text: String, handwriting: Boolean = false, pages: Int = 1, trim: Boolean = true) {
        val scaled = scaledForStorage(photo)
        try {
            synchronized(lock) {
                File(dir, "$id.jpg").outputStream().use { scaled.compress(Bitmap.CompressFormat.JPEG, 85, it) }
                File(dir, "$id.txt").writeText(text)
                markHandwritingLocked(id, handwriting)
                if (pages > 1) pagesFile(id).writeText(pages.toString())
                if (trim) trimLocked()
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

    /**
     * Replaces a record's photo and text with the redacted versions and removes any extra page photos,
     * parts metadata, or saved chat that could still hold the unredacted original.
     */
    fun replaceWithRedacted(id: Long, redactedPhoto: Bitmap, maskedText: String) {
        val scaled = scaledForStorage(redactedPhoto)
        try {
            replaceWithRedactedTextAndCleanup(id, maskedText) { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 85, out)
            }
        } finally {
            if (scaled !== redactedPhoto) scaled.recycle()
        }
    }

    internal fun replaceWithRedactedTextAndCleanup(id: Long, maskedText: String, writePhoto: (OutputStream) -> Unit) =
        synchronized(lock) {
            val photo = File(dir, "$id.jpg")
            if (!photo.exists()) return@synchronized
            photo.outputStream().use(writePhoto)
            File(dir, "$id.txt").writeText(maskedText)
            val extraPhotoRegex = Regex("""$id\.p\d+\.jpg""")
            dir.list().orEmpty().filter { extraPhotoRegex.matches(it) }.forEach { File(dir, it).delete() }
            partsFile(id).delete()
            pagesFile(id).delete()
            chatFile(id).delete()
        }

    /** An empty file next to the photo marks a capture that was read as handwriting. */
    private fun handwritingFile(id: Long) = File(dir, "$id.hand")

    private fun markHandwritingLocked(id: Long, on: Boolean) {
        if (on) handwritingFile(id).writeText("") else handwritingFile(id).delete()
    }

    /** Holds the number of pages of a PDF; a photo has no such file. */
    private fun pagesFile(id: Long) = File(dir, "$id.pages")

    /** The text of each page, when several photos were read together. */
    private fun partsFile(id: Long) = File(dir, "$id.parts.json")

    /** The photo of page [index] (from 0). */
    private fun pagePhoto(id: Long, index: Int) = File(dir, if (index == 0) "$id.jpg" else "$id.p$index.jpg")

    /** The texts of the pages of a record with several photos, as they were read; empty for any other record. */
    fun pageTexts(id: Long): List<String> = synchronized(lock) {
        partsFile(id).takeIf { it.exists() }?.let { f ->
            runCatching { JSONArray(f.readText()).let { a -> List(a.length()) { a.getString(it) } } }.getOrNull()
        }.orEmpty()
    }

    /**
     * Turns the records [pageIds] into one new record that holds all of their photos. Returns its id and the photo
     * of each page (null for a page whose record is gone), or null, with nothing changed, when no photo is left.
     */
    fun merge(pageIds: List<Long?>, texts: List<String>, text: String): Pair<Long, List<File?>>? = synchronized(lock) {
        val there = pageIds.indices.filter { i -> pageIds[i]?.let { pagePhoto(it, 0).exists() } == true }
        if (there.isEmpty()) return null
        val id = newId()
        val ids = there.map { pageIds[it]!! }
        val files = groupedNames()
        val labels = ids.flatMap(::readLabelsLocked).distinct()
        val handwriting = ids.any { handwritingFile(it).exists() }
        val pinned = readPinnedLocked()
        // The first photo goes last: until then the pages are still records of their own.
        val photos = arrayOfNulls<File>(pageIds.size)
        File(dir, "$id.txt").writeText(text)
        partsFile(id).writeText(JSONArray(there.map { texts[it] }).toString())
        pagesFile(id).writeText(there.size.toString())
        markHandwritingLocked(id, handwriting)
        writeLabelsLocked(id, labels)
        for (n in there.indices.reversed()) {
            val to = pagePhoto(id, n)
            pagePhoto(ids[n], 0).copyTo(to, overwrite = true)
            photos[there[n]] = to
        }
        if (ids.any { it in pinned }) writePinnedLocked(pinned.apply { add(id) })
        ids.forEach { old -> deleteLocked(old, files[old].orEmpty()) }
        trimLocked()
        id to photos.toList()
    }

    private fun labelsFile(id: Long) = File(dir, "$id.labels")

    private fun readLabelsLocked(id: Long): List<String> =
        labelsFile(id).takeIf { it.exists() }?.let { f -> runCatching { f.readLines().filter(String::isNotBlank) }.getOrNull() }.orEmpty()

    private fun writeLabelsLocked(id: Long, labels: List<String>) {
        if (labels.isEmpty()) labelsFile(id).delete() else labelsFile(id).writeText(labels.joinToString("\n"))
    }

    /** Puts [label] on every record in [ids], or takes it off. */
    fun setLabel(ids: Collection<Long>, label: String, on: Boolean) = synchronized(lock) {
        for (id in ids) {
            if (!pagePhoto(id, 0).exists()) continue
            val before = readLabelsLocked(id)
            writeLabelsLocked(id, if (on) (before + label).distinct() else before - label)
        }
    }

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

    /** Deletes records so that [undoDelete] can still bring them back; those deleted before are gone for good. */
    fun delete(ids: Collection<Long>) = synchronized(lock) {
        emptyTrash()
        trash.mkdirs()
        val pinned = readPinnedLocked()
        val files = groupedNames()
        for (id in ids) {
            // The photo goes first: a record without one is not listed.
            for (name in files[id].orEmpty().sortedByDescending { it == "$id.jpg" }) File(dir, name).renameTo(File(trash, name))
        }
        val gone = ids.filter { it in pinned }
        if (gone.isNotEmpty()) {
            File(trash, pinnedFile.name).writeText(gone.joinToString("\n"))
            writePinnedLocked(pinned.apply { removeAll(gone.toSet()) })
        }
    }

    /** Brings back what the last [delete] took away. */
    fun undoDelete() = synchronized(lock) {
        val pins = File(trash, pinnedFile.name)
        if (pins.exists()) {
            writePinnedLocked(readPinnedLocked().apply { addAll(pins.readLines().mapNotNull { it.toLongOrNull() }) })
            pins.delete()
        }
        trash.list().orEmpty().sortedBy { photoName.matches(it) }.forEach { File(trash, it).renameTo(File(dir, it)) }
        emptyTrash()
    }

    /** After this, deleted records are gone for good. */
    fun emptyTrash() = synchronized(lock) {
        trash.deleteRecursively()
        Unit
    }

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
        return groupedNames().filter { (id, names) -> "$id.jpg" in names }
            .map { (id, names) ->
                val pages = if ("$id.pages" in names) runCatching { pagesFile(id).readText().trim().toInt() }.getOrNull() ?: 1 else 1
                HistoryItem(
                    id, File(dir, "$id.jpg"), File(dir, "$id.txt"),
                    pinned = id in pinned,
                    handwriting = "$id.hand" in names,
                    pages = pages,
                    photos = if ("$id.parts.json" in names) (0 until pages).map { pagePhoto(id, it) }.filter { it.name in names } else emptyList(),
                    labels = if ("$id.labels" in names) readLabelsLocked(id) else emptyList(),
                    changedAt = File(dir, "$id.txt").lastModified(),
                )
            }
            .sortedWith(compareByDescending<HistoryItem> { it.pinned }.thenByDescending { it.id })
    }

    /** The names of all files, by the record they belong to. */
    private fun groupedNames(): Map<Long, Set<String>> =
        dir.list().orEmpty().groupBy { it.substringBefore('.').toLongOrNull() }
            .mapNotNull { (id, names) -> id?.let { it to names.toSet() } }.toMap()

    private fun deleteLocked(id: Long, names: Set<String>) {
        names.forEach { File(dir, it).delete() }
        val pinned = readPinnedLocked()
        if (pinned.remove(id)) writePinnedLocked(pinned)
    }

    /** Deletes the oldest records over the limit the user chose. */
    fun trim() = synchronized(lock) { trimLocked() }

    private fun trimLocked() {
        val limit = limit()
        if (limit <= 0) return
        val over = overLimit(listLocked(), limit)
        if (over.isEmpty()) return
        val files = groupedNames()
        over.forEach { deleteLocked(it.id, files[it.id].orEmpty()) }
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
        /** On-disk history directory layout version. */
        const val SCHEMA_VERSION = 1

        /** From this many on, the user is asked whether to keep them all. */
        const val ASK_FROM = 200

        /** The oldest of [items] (newest first) that don't fit in [limit]; pinned ones don't count. */
        fun overLimit(items: List<HistoryItem>, limit: Int) = items.filterNot { it.pinned }.drop(limit)

        /** Long side of saved photos: plenty to read and re-recognise text, about a third of the camera's size. */
        const val MAX_PHOTO_SIDE = 2048
        /** Labels offered before the user made any. */
        val LABELS = listOf("영수증", "명함", "공부")
        const val MAX_LABEL = 12
        private val photoName = Regex("\\d+\\.jpg")
        private val lock = Any()
        private var lastId = 0L

        /** [photo] at the size it is kept in; the same bitmap when it is small enough already. */
        fun scaledForStorage(photo: Bitmap): Bitmap = BitmapLoader.scaleDownIfNeeded(photo, MAX_PHOTO_SIDE)

        fun photoFile(context: Context, id: Long) = File(File(context.filesDir, "history"), "$id.jpg")

        fun thumbnail(file: File, maxSide: Int = 240): Bitmap? = BitmapLoader.decodeDownsampled(file, maxSide)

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
