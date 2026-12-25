package com.snaptext

import android.content.Context
import android.graphics.Bitmap
import android.util.AtomicFile
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate

/** A sentence kept from a book. */
data class Quote(val id: Long, val text: String, val book: String, val date: LocalDate)

/** One receipt in the ledger. [sourceId] is the capture it came from, so the same receipt is not added twice. */
data class Expense(val id: Long, val date: LocalDate, val amount: Long, val store: String, val sourceId: Long? = null)

/** [step]: how often in a row it was known when it was due. [due]: when to ask again; null when never answered. */
data class QuizCard(val text: String, val answer: String, val known: Boolean = false, val step: Int = 0, val due: LocalDate? = null)

data class QuizDeck(val id: Long, val title: String, val date: LocalDate, val cards: List<QuizCard>)

/** A coupon to use by [until]. Its photo (with the barcode) is [CollectionStore.couponPhoto]. */
data class Coupon(val id: Long, val name: String, val until: LocalDate, val used: Boolean = false)

/**
 * What the user collected: book sentences, receipts, quiz cards, coupons and corrected words. Kept in the app's private storage, apart from
 * the capture history, so clearing a photo there loses nothing here.
 */
class CollectionStore private constructor(private val context: Context) {
    private val dir = File(context.filesDir, "collection").apply { mkdirs() }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val quotes = Shelf(
        "quotes", { it.id },
        { JSONObject().put("id", it.id).put("text", it.text).put("book", it.book).put("date", it.date.toString()) },
        { Quote(it.getLong("id"), it.getString("text"), it.optString("book"), LocalDate.parse(it.getString("date"))) },
    )
    val expenses = Shelf(
        "expenses", { it.id },
        {
            JSONObject().put("id", it.id).put("date", it.date.toString()).put("amount", it.amount).put("store", it.store)
                .put("source", it.sourceId ?: JSONObject.NULL)
        },
        {
            Expense(
                it.getLong("id"), LocalDate.parse(it.getString("date")), it.getLong("amount"), it.optString("store"),
                if (it.isNull("source")) null else it.getLong("source"),
            )
        },
    )
    val decks = Shelf(
        "quiz", { it.id },
        { deck ->
            val cards = JSONArray()
            deck.cards.forEach {
                cards.put(
                    JSONObject().put("text", it.text).put("answer", it.answer).put("known", it.known)
                        .put("step", it.step).put("due", it.due?.toString() ?: JSONObject.NULL),
                )
            }
            JSONObject().put("id", deck.id).put("title", deck.title).put("date", deck.date.toString()).put("cards", cards)
        },
        { o ->
            val cards = o.getJSONArray("cards")
            QuizDeck(
                o.getLong("id"), o.getString("title"), LocalDate.parse(o.getString("date")),
                (0 until cards.length()).map { i ->
                    cards.getJSONObject(i).let {
                        QuizCard(
                            it.getString("text"), it.getString("answer"), it.optBoolean("known"), it.optInt("step"),
                            if (it.isNull("due")) null else LocalDate.parse(it.getString("due")),
                        )
                    }
                },
            )
        },
    )

    val coupons = Shelf(
        "coupons", { it.id },
        { JSONObject().put("id", it.id).put("name", it.name).put("until", it.until.toString()).put("used", it.used) },
        { Coupon(it.getLong("id"), it.getString("name"), LocalDate.parse(it.getString("until")), it.optBoolean("used")) },
    )

    /** "내 단어장". */
    val words = Shelf(
        "words", { it.id },
        { JSONObject().put("id", it.id).put("wrong", it.wrong).put("right", it.right) },
        { WordFix(it.getLong("id"), it.getString("wrong"), it.getString("right")) },
    )

    /** The words to correct in a reading; none when they can't be loaded, since the reading matters more. */
    suspend fun wordFixes(): List<WordFix> = try {
        words.get()
    } catch (e: java.io.IOException) {
        Log.e(TAG, "Loading the words failed", e)
        emptyList()
    }

    /** False when it could not be saved. */
    suspend fun addWord(wrong: String, right: String): Boolean = words.replace { WordFixes.add(it, wrong, right, newId()) }

    private val shelves get() = listOf(quotes, expenses, decks, coupons, words)
    private val couponDir = File(context.filesDir, "coupons")
    fun couponPhoto(id: Long) = File(couponDir, "$id.jpg")

    suspend fun addCoupon(coupon: Coupon, photo: Bitmap): Boolean = withContext(NonCancellable + Dispatchers.IO) {
        val file = couponPhoto(coupon.id)
        val written = runCatching {
            couponDir.mkdirs()
            val scaled = HistoryStore.scaledForStorage(photo)
            try {
                file.outputStream().use { if (!scaled.compress(Bitmap.CompressFormat.JPEG, 90, it)) error("JPEG") }
            } finally {
                if (scaled !== photo) scaled.recycle()
            }
        }.onFailure { Log.e(TAG, "Saving a coupon photo failed", it) }.isSuccess
        (written && coupons.put(coupon)).also { if (!it) file.delete() }
    }

    /** Like [Shelf.take], with the photo of the coupon. */
    suspend fun takeCoupon(id: Long): (suspend () -> Boolean)? = withContext(NonCancellable + Dispatchers.IO) {
        val file = couponPhoto(id)
        val photo = runCatching { file.readBytes() }.getOrNull()
        val back = coupons.take(id) ?: return@withContext null
        file.delete()
        suspend {
            withContext(NonCancellable + Dispatchers.IO) {
                val written = photo == null || runCatching { file.writeBytes(photo) }.onFailure { Log.e(TAG, "Bringing back a coupon photo failed", it) }.isSuccess
                written && back()
            }
        }
    }

    /** Every shelf as the text of its file, by name. */
    suspend fun export(): Map<String, String> = shelves.associate { it.name to it.export() }
    fun couponPhotos(): List<File> = couponDir.listFiles().orEmpty().filter { Backup.isPhoto(it.name) }

    /** Fails when one of [texts] can't be read; checked before anything is changed. */
    fun check(texts: Map<String, String>) = shelves.forEach { shelf -> texts[shelf.name]?.let(shelf::check) }

    /** Adds what is in a backup and not here yet. Returns how many things are new, or null when saving failed. */
    suspend fun restore(texts: Map<String, String>, photos: File): Int? {
        withContext(Dispatchers.IO) {
            photos.listFiles().orEmpty().filter { Backup.isPhoto(it.name) && !File(couponDir, it.name).exists() }
                .forEach { it.copyTo(File(couponDir, it.name)) }
        }
        var added = 0
        for (shelf in shelves) added += shelf.restore(texts[shelf.name] ?: continue) ?: return null
        return added
    }

    /** One kind of collected thing in one file, newest first. */
    inner class Shelf<T>(
        val name: String,
        private val idOf: (T) -> Long,
        private val encode: (T) -> JSONObject,
        private val decode: (JSONObject) -> T,
    ) {
        private val file = AtomicFile(File(dir, "$name.json"))
        private val turn = Mutex()
        private var loaded = false
        private val _items = MutableStateFlow<List<T>>(emptyList())
        val items: StateFlow<List<T>> = _items

        init {
            scope.launch { runCatching { turn.withLock { load() } }.onFailure { Log.e(TAG, "Loading $name failed", it) } }
        }

        private fun load() {
            if (loaded) return
            if (file.baseFile.exists()) {
                val text = file.readFully().decodeToString()
                _items.value = try {
                    parse(text)
                } catch (e: Exception) {
                    // Unreadable: set aside rather than written over.
                    Log.e(TAG, "$name is damaged", e)
                    file.baseFile.renameTo(File(dir, "$name.${System.currentTimeMillis()}.broken"))
                    emptyList()
                }
            }
            loaded = true
        }

        private fun parse(text: String): List<T> = JSONArray(text).let { all -> (0 until all.length()).map { decode(all.getJSONObject(it)) } }
        private fun format(list: List<T>) = JSONArray().also { a -> list.forEach { a.put(encode(it)) } }.toString()

        /** The items, waiting for the file to be read the first time. */
        suspend fun get(): List<T> = withContext(Dispatchers.IO) {
            turn.withLock { load() }
            _items.value
        }

        suspend fun export(): String = format(get())
        fun check(text: String) { parse(text) }

        /** Adds those of [text] that are not here; null when they could not be saved. */
        suspend fun restore(text: String): Int? {
            val back = parse(text)
            var added = 0
            val ok = change { old ->
                val known = old.mapTo(HashSet(), idOf)
                val new = back.filter { idOf(it) !in known }
                added = new.size
                (old + new).sortedByDescending(idOf)
            }
            return if (ok) added else null
        }

        /** Saves the changed list; false (and nothing changed) when it could not be written. */
        private suspend fun change(next: (List<T>) -> List<T>): Boolean = withContext(NonCancellable + Dispatchers.IO) {
            turn.withLock {
                try {
                    load()
                    val list = next(_items.value)
                    val json = format(list)
                    val out = file.startWrite()
                    try {
                        out.write(json.toByteArray())
                        file.finishWrite(out)
                    } catch (e: Exception) {
                        file.failWrite(out)
                        throw e
                    }
                    _items.value = list
                    if (name == "quotes") QuoteWidget.refresh(context)
                    true
                } catch (e: Exception) {
                    Log.e(TAG, "Saving $name failed", e)
                    false
                }
            }
        }

        /** Adds [items], or replaces those with the same id. */
        suspend fun put(vararg items: T): Boolean = change { old ->
            val new = items.associateBy(idOf)
            val known = old.mapTo(HashSet(), idOf)
            items.filter { idOf(it) !in known } + old.map { new[idOf(it)] ?: it }
        }

        /** Saves what [next] makes of the list, for changes that touch several items at once. */
        suspend fun replace(next: (List<T>) -> List<T>): Boolean = change(next)

        /** Removes one and returns the way to put it back where it was; null when it could not be removed. */
        suspend fun take(id: Long): (suspend () -> Boolean)? {
            var at = -1
            var taken: T? = null
            val ok = change { old ->
                at = old.indexOfFirst { idOf(it) == id }
                taken = old.getOrNull(at)
                old.filterNot { idOf(it) == id }
            }
            val item = taken
            if (!ok || item == null) return null
            return {
                change { now ->
                    if (now.any { idOf(it) == id }) now else now.toMutableList().apply { add(at.coerceAtMost(size), item) }
                }
            }
        }
    }

    companion object {
        private const val TAG = "SnapText"
        private val lastId = java.util.concurrent.atomic.AtomicLong()

        /** Time-based and never handed out twice. */
        fun newId(): Long = lastId.updateAndGet { maxOf(System.currentTimeMillis(), it + 1) }

        @Volatile private var instance: CollectionStore? = null
        fun get(context: Context) = instance ?: synchronized(this) {
            instance ?: CollectionStore(context.applicationContext).also { instance = it }
        }
    }
}
