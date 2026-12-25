package com.snaptext

import android.content.Context
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** One zip file with the history (photos, texts, pins, chats) and everything collected in "도구". Settings are not in it. */
object Backup {
    /** The chosen file is something else, or only part of a backup. */
    class NotABackup : IOException()

    data class Restored(val records: Int, val collected: Int)

    private const val VERSION = 1
    private const val HEAD = "snaptext-backup.txt"
    /** Written last, so a file that was cut short is noticed. */
    private const val END = "end"
    private const val PINS = "pinned.txt"
    private val historyFile = Regex("\\d{1,18}\\.(?:jpg|p\\d{1,3}\\.jpg|txt|hand|pages|parts\\.json|labels|chat\\.json)")
    private val photo = Regex("\\d{1,18}\\.jpg")
    private val shelf = Regex("[a-z]{1,20}\\.json")

    fun isHistoryFile(name: String) = historyFile.matches(name)
    fun isPhoto(name: String) = photo.matches(name)

    /** Only names this app writes itself, so a crafted file can't put anything elsewhere. */
    private fun isOurs(name: String): Boolean {
        val file = name.substringAfter('/')
        return when (name.substringBefore('/', "")) {
            "history" -> isHistoryFile(file) || file == PINS
            "coupons" -> isPhoto(file)
            "collection" -> shelf.matches(file)
            else -> false
        }
    }

    class Writer(out: OutputStream) {
        private val zip = ZipOutputStream(out.buffered())

        init { add(HEAD, "$VERSION") }

        fun add(name: String, text: String) = add(name, text.byteInputStream())
        fun add(name: String, file: File) = file.inputStream().use { add(name, it) }
        private fun add(name: String, from: InputStream) {
            zip.putNextEntry(ZipEntry(name))
            from.copyTo(zip)
            zip.closeEntry()
        }
        fun finish() {
            add(END, "")
            zip.finish()
            zip.flush()
        }
    }

    /** Unpacks a whole backup into the empty folder [dir]. */
    fun unpack(from: InputStream, dir: File) {
        try {
            ZipInputStream(from.buffered()).use { zip ->
                val version = zip.nextEntry?.takeIf { it.name == HEAD }?.let { zip.readBytes().decodeToString().trim().toIntOrNull() }
                if (version == null || version > VERSION) throw NotABackup()
                while (true) {
                    val entry = zip.nextEntry ?: throw NotABackup()
                    if (entry.name == END) return
                    if (!isOurs(entry.name)) continue
                    val file = File(dir, entry.name)
                    file.parentFile?.mkdirs()
                    file.outputStream().use { zip.copyTo(it) }
                }
            }
        } catch (e: ZipException) {
            throw NotABackup()
        } catch (e: IllegalArgumentException) { // a name that is not text
            throw NotABackup()
        } catch (e: java.io.EOFException) {
            throw NotABackup()
        }
    }

    /** False when the file could not be written; nothing is left behind then. */
    suspend fun save(context: Context, to: Uri): Boolean = withContext(Dispatchers.IO) {
        val shelves = CollectionStore.get(context)
        val texts = shelves.export()
        LocalDocuments.write(context, to) { out ->
            Writer(out).run {
                texts.forEach { (name, text) -> add("collection/$name.json", text) }
                shelves.couponPhotos().forEach { add("coupons/${it.name}", it) }
                HistoryStore(context).run {
                    pins()?.let { add("history/$PINS", it) }
                    eachFile { add("history/${it.name}", it) }
                }
                finish()
            }
        } != null
    }

    /** Adds what is in the backup to what is here. Everything is unpacked and checked first. */
    suspend fun restore(context: Context, from: Uri): Restored = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "restore")
        dir.deleteRecursively()
        try {
            dir.mkdirs()
            (context.contentResolver.openInputStream(from) ?: throw IOException("no stream")).use { unpack(it, dir) }
            val texts = File(dir, "collection").listFiles().orEmpty().associate { it.nameWithoutExtension to it.readText() }
            val shelves = CollectionStore.get(context)
            try {
                shelves.check(texts)
            } catch (e: Exception) {
                Log.e("SnapText", "Backup is damaged", e)
                throw NotABackup()
            }
            val history = HistoryStore(context)
            // Old records coming back must not be cleared away by the next photo: ask again how many to keep.
            val settings = SettingsRepository.get(context)
            val incoming = File(dir, "history").list().orEmpty().count(::isPhoto)
            settings.settings.value.historyLimit.let { limit ->
                if (limit > 0 && history.list().count { !it.pinned } + incoming > limit) {
                    settings.update { it.copy(historyLimit = 0, historyLimitChosen = false) }
                }
            }
            val records = history.restore(File(dir, "history"))
            Restored(records, shelves.restore(texts, File(dir, "coupons")) ?: throw IOException("collection not saved"))
        } finally {
            dir.deleteRecursively()
        }
    }
}
