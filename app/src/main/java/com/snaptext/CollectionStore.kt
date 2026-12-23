package com.snaptext

import android.content.Context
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

data class QuizCard(val text: String, val answer: String, val known: Boolean = false)

data class QuizDeck(val id: Long, val title: String, val date: LocalDate, val cards: List<QuizCard>)

/**
 * What the user collected: book sentences, receipts and quiz cards. Kept in the app's private storage, apart from
 * the capture history, so clearing a photo there loses nothing here.
 */
class CollectionStore private constructor(context: Context) {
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
            deck.cards.forEach { cards.put(JSONObject().put("text", it.text).put("answer", it.answer).put("known", it.known)) }
            JSONObject().put("id", deck.id).put("title", deck.title).put("date", deck.date.toString()).put("cards", cards)
        },
        { o ->
            val cards = o.getJSONArray("cards")
            QuizDeck(
                o.getLong("id"), o.getString("title"), LocalDate.parse(o.getString("date")),
                (0 until cards.length()).map { i ->
                    cards.getJSONObject(i).let { QuizCard(it.getString("text"), it.getString("answer"), it.optBoolean("known")) }
                },
            )
        },
    )

    /** One kind of collected thing in one file, newest first. */
    inner class Shelf<T>(
        private val name: String,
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
                    val all = JSONArray(text)
                    (0 until all.length()).map { decode(all.getJSONObject(it)) }
                } catch (e: Exception) {
                    // Unreadable: set aside rather than written over.
                    Log.e(TAG, "$name is damaged", e)
                    file.baseFile.renameTo(File(dir, "$name.${System.currentTimeMillis()}.broken"))
                    emptyList()
                }
            }
            loaded = true
        }

        /** Saves the changed list; false (and nothing changed) when it could not be written. */
        private suspend fun change(next: (List<T>) -> List<T>): Boolean = withContext(NonCancellable + Dispatchers.IO) {
            turn.withLock {
                try {
                    load()
                    val list = next(_items.value)
                    val json = JSONArray().also { a -> list.forEach { a.put(encode(it)) } }.toString()
                    val out = file.startWrite()
                    try {
                        out.write(json.toByteArray())
                        file.finishWrite(out)
                    } catch (e: Exception) {
                        file.failWrite(out)
                        throw e
                    }
                    _items.value = list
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

        suspend fun remove(id: Long): Boolean = change { old -> old.filterNot { idOf(it) == id } }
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
