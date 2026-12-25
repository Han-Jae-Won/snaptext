package com.snaptext.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.snaptext.ChatHelp
import com.snaptext.ChatIntent
import com.snaptext.ChatTools
import com.snaptext.HistoryStore
import com.snaptext.SmartActionType
import com.snaptext.SmartActions
import com.snaptext.execute
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** How a message is shown, and what can be done with it. */
enum class ChatStyle {
    /** Plain words from the app: nothing to copy. */
    INFO,
    RESULT,
    /** Tab-separated rows. */
    TABLE,
    /** Shown line by line under [ChatMessage.original]. */
    TRANSLATION,
    /** A new version of [ChatMessage.original], with the changes marked; the user decides whether to use it. */
    REWRITE,
}

data class ChatMessage(
    val fromUser: Boolean,
    val text: String,
    val style: ChatStyle = ChatStyle.INFO,
    val original: String? = null,
)

/** The conversation about one photo, answered on the phone only. Kept on the phone next to that photo's history entry. */
class ChatSession(context: Context, private val historyId: Long?, private val scope: CoroutineScope) {
    private val appContext = context.applicationContext
    private val store = HistoryStore(appContext)

    val messages = mutableStateListOf<ChatMessage>()
    /** What is going on right now, or null when idle. */
    var status by mutableStateOf<String?>(null)
        private set
    private var work: Job? = null
    private val loading = scope.launch {
        val id = historyId ?: return@launch
        val saved = withContext(io) { store.loadChat(id)?.let(::decode) }.orEmpty()
        messages.addAll(0, saved)
    }

    fun ask(question: String, intent: ChatIntent, text: String, layoutTable: () -> String) {
        if (status != null) return
        status = "찾는 중…"
        work = scope.launch {
            try {
                loading.join()
                add(ChatMessage(fromUser = true, text = question))
                answer(question, intent, text, layoutTable)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                info("처리하지 못했어요. 다시 시도해 주세요.")
            } finally {
                status = null
            }
        }
    }

    private suspend fun answer(question: String, intent: ChatIntent, text: String, layoutTable: () -> String) {
        when (intent) {
            is ChatIntent.Help -> info(intent.answer)
            ChatIntent.Summary -> {
                val lines = compute { ChatTools.keySentences(text) }
                if (lines.isEmpty()) {
                    info("뽑을 문장을 찾지 못했어요.")
                } else {
                    result(lines.joinToString("\n") { "- $it" })
                }
            }
            ChatIntent.Table -> {
                val table = compute { ChatTools.table(layoutTable(), text) }
                if (table == null) info("표로 나눌 칸을 찾지 못했어요.") else add(ChatMessage(false, table, ChatStyle.TABLE))
            }
            is ChatIntent.Facts -> {
                val found = compute { ChatTools.factsText(text, intent.kinds) }
                if (found == null) info("${intent.kinds.joinToString("·") { ChatTools.label(it) }} 정보를 찾지 못했어요.") else result(found)
            }
            ChatIntent.Total -> {
                val total = compute { ChatTools.totalText(text) }
                if (total == null) info("금액을 찾지 못했어요.") else result(total)
            }
            ChatIntent.Contact -> {
                val contact = compute { SmartActions.extract(text).firstOrNull { it.type == SmartActionType.CONTACT } }
                if (contact == null) {
                    info("명함 정보를 찾지 못했어요.")
                } else {
                    val e = contact.extras
                    result(listOfNotNull(e["name"], e["company"], e["phone"], e["email"]).joinToString("\n"))
                    SmartActions.execute(appContext, contact)
                }
            }
            is ChatIntent.Translate -> {
                val from = detectLanguage(text)
                val to = intent.target ?: defaultTarget(from)
                if (from == to) {
                    info("이미 ${languageLabel(to)}로 된 글이에요.")
                    return
                }
                val translated = try {
                    translateLines(text, from, to) { status = it }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    info("번역하지 못했어요. 처음에는 인터넷 연결이 필요해요.")
                    return
                }
                add(ChatMessage(false, translated, ChatStyle.TRANSLATION, original = text))
            }
            ChatIntent.TidyLines -> {
                val tidy = compute { ChatTools.tidyLines(text) }
                if (tidy == text.trim()) info("정리할 줄바꿈이 없어요.") else add(ChatMessage(false, tidy, ChatStyle.REWRITE, original = text))
            }
            ChatIntent.Unknown -> info(ChatHelp.CANNOT)
        }
    }

    fun stop() {
        work?.cancel()
        status = null
    }

    /** Deletes the talk and returns the way to bring it back, in front of whatever was said since. */
    fun clear(): suspend () -> Boolean {
        stop()
        val old = messages.toList()
        messages.clear()
        save()
        return {
            messages.addAll(0, old)
            save()
            true
        }
    }

    private fun info(text: String) = add(ChatMessage(false, text))
    private fun result(text: String) = add(ChatMessage(false, text, ChatStyle.RESULT))

    private fun add(message: ChatMessage) {
        messages += message
        if (messages.size > MAX_MESSAGES) messages.removeRange(0, messages.size - MAX_MESSAGES)
        save()
    }

    private suspend fun <T> compute(block: () -> T): T = withContext(Dispatchers.Default) { block() }

    private fun save() {
        val id = historyId ?: return
        val json = if (messages.isEmpty()) null else encode(messages.toList())
        // Outlives the screen, so the last answer is kept when the user leaves right away.
        saver.launch { runCatching { store.saveChat(id, json) } }
    }

    private companion object {
        const val MAX_MESSAGES = 100
        /** One at a time, so an older copy never overwrites a newer one. */
        val io = Dispatchers.IO.limitedParallelism(1)
        val saver = CoroutineScope(SupervisorJob() + io)

        fun encode(messages: List<ChatMessage>): String = JSONArray().apply {
            messages.forEach { m ->
                put(
                    JSONObject().put("user", m.fromUser).put("text", m.text).put("style", m.style.name)
                        .putOpt("original", m.original),
                )
            }
        }.toString()

        fun decode(json: String): List<ChatMessage> = runCatching {
            val array = JSONArray(json)
            List(array.length()) { i ->
                val o = array.getJSONObject(i)
                ChatMessage(
                    fromUser = o.getBoolean("user"),
                    text = o.getString("text"),
                    style = ChatStyle.entries.firstOrNull { it.name == o.optString("style") } ?: ChatStyle.INFO,
                    original = if (o.has("original")) o.getString("original") else null,
                )
            }
        }.getOrDefault(emptyList())
    }
}

@Composable
fun rememberChatSession(historyId: Long?): ChatSession {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    return remember(historyId) { ChatSession(context, historyId, scope) }
}
