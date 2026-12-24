package com.snaptext.ui

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.google.android.gms.tasks.Task
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import com.snaptext.ui.theme.ChoiceChip
import com.snaptext.ui.theme.PrimaryButton
import com.snaptext.ui.theme.Progress
import com.snaptext.ui.theme.QuietButton
import com.snaptext.ui.theme.SecondaryButton
import com.snaptext.ui.theme.quietCheckboxColors
import com.snaptext.AmountKind
import com.snaptext.Amounts
import com.snaptext.ShareHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Awaits a Play services Task without the extra coroutines-play-services dependency. */
suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { cont.resume(it) }
    addOnFailureListener { cont.resumeWithException(it) }
    addOnCanceledListener { cont.cancel() }
}

// ---------------------------------------------------------------- Read aloud

/** Reads text aloud with the phone's built-in text-to-speech (works offline). */
class Speaker(context: Context) {
    private val appContext = context.applicationContext
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    var speaking by mutableStateOf(false)
        private set
    private var ready = false
    private var pending: String? = null
    private val tts: TextToSpeech = TextToSpeech(appContext) { status ->
        main.post {
            ready = status == TextToSpeech.SUCCESS
            if (!ready) {
                Toast.makeText(appContext, "이 폰에서 읽어주기를 쓸 수 없어요.", Toast.LENGTH_SHORT).show()
                speaking = false
            } else {
                pending?.let { speakNow(it) }
            }
            pending = null
        }
    }

    init {
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) {
                if (utteranceId == LAST) main.post { speaking = false }
            }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                main.post { speaking = false }
            }
        })
    }

    fun toggle(text: String) = if (speaking) stop() else speak(text)

    fun speak(text: String) {
        if (text.isBlank()) return
        speaking = true
        if (ready) speakNow(text) else pending = text
    }

    private fun speakNow(text: String) {
        val hangul = text.count { it in '가'..'힣' }
        tts.language = if (hangul * 4 >= text.count(Char::isLetter)) Locale.KOREAN else Locale.US
        val max = TextToSpeech.getMaxSpeechInputLength() - 1
        val chunks = text.split("\n").filter { it.isNotBlank() }.flatMap { it.chunked(max) }
        chunks.forEachIndexed { i, chunk ->
            val id = if (i == chunks.lastIndex) LAST else "c$i"
            tts.speak(chunk, if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, id)
        }
    }

    fun stop() {
        tts.stop()
        speaking = false
    }

    fun shutdown() {
        tts.stop()
        tts.shutdown()
    }

    private companion object {
        const val LAST = "last"
    }
}

@Composable
fun rememberSpeaker(): Speaker {
    val context = LocalContext.current
    val speaker = remember { Speaker(context) }
    DisposableEffect(speaker) { onDispose { speaker.shutdown() } }
    return speaker
}

// ---------------------------------------------------------------- Translate

internal data class Lang(val code: String, val label: String)

internal val targets = listOf(
    Lang(TranslateLanguage.KOREAN, "한국어"),
    Lang(TranslateLanguage.ENGLISH, "English"),
    Lang(TranslateLanguage.JAPANESE, "日本語"),
    Lang(TranslateLanguage.CHINESE, "中文"),
)

/** The language of [text] as an ML Kit code; Korean or English when it can't be told. */
internal suspend fun detectLanguage(text: String): String {
    val client = LanguageIdentification.getClient()
    val tag = try {
        client.identifyLanguage(text.take(1000)).await()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        "und"
    } finally {
        client.close()
    }
    return TranslateLanguage.fromLanguageTag(tag)
        ?: if (text.any { it in '가'..'힣' }) TranslateLanguage.KOREAN else TranslateLanguage.ENGLISH
}

internal fun defaultTarget(source: String) =
    if (source == TranslateLanguage.KOREAN) TranslateLanguage.ENGLISH else TranslateLanguage.KOREAN

internal fun languageLabel(code: String) = targets.firstOrNull { it.code == code }?.label ?: code

/** Translates line by line on the phone, so the line breaks of the original stay where they were. */
internal suspend fun translateLines(text: String, from: String, to: String, onStatus: (String) -> Unit): String {
    val translator = Translation.getClient(
        TranslatorOptions.Builder().setSourceLanguage(from).setTargetLanguage(to).build(),
    )
    try {
        onStatus("번역 데이터 준비 중… (처음 한 번만 약 30MB를 받아요)")
        translator.downloadModelIfNeeded(DownloadConditions.Builder().build()).await()
        onStatus("번역 중…")
        return text.lines().map { line -> if (line.isBlank()) line else translator.translate(line).await() }.joinToString("\n")
    } finally {
        translator.close()
    }
}

/** Offline translation with ML Kit: the language pack (~30MB) downloads once, then works without internet. */
@Composable
fun TranslateDialog(sourceText: String, onApply: (String) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var source by remember { mutableStateOf<String?>(null) }
    var target by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf("언어 확인 중…") }
    var busy by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        val code = detectLanguage(sourceText)
        source = code
        target = defaultTarget(code)
    }

    LaunchedEffect(source, target) {
        val from = source ?: return@LaunchedEffect
        val to = target ?: return@LaunchedEffect
        result = null
        if (from == to) {
            result = sourceText
            busy = false
            return@LaunchedEffect
        }
        busy = true
        try {
            result = translateLines(sourceText, from, to) { status = it }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            status = "번역하지 못했어요. 처음에는 인터넷 연결이 필요해요."
        } finally {
            busy = false
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("번역") },
        text = {
            Column {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    targets.forEach { lang ->
                        ChoiceChip(
                            selected = target == lang.code,
                            onClick = { if (!busy) target = lang.code },
                            label = { Text(lang.label, style = MaterialTheme.typography.bodySmall) },
                        )
                    }
                }
                Spacer(Modifier.size(8.dp))
                val r = result
                if (r == null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (busy) Progress()
                        Spacer(Modifier.width(12.dp))
                        Text(status, style = MaterialTheme.typography.bodyMedium)
                    }
                } else {
                    SelectionContainer {
                        Text(r, modifier = Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()))
                    }
                }
            }
        },
        confirmButton = {
            PrimaryButton(enabled = result != null, onClick = {
                result?.let { ShareHelper.copyToClipboard(context, it, "번역을 복사했어요.") }
            }) { Text("복사") }
        },
        dismissButton = {
            Row {
                QuietButton(enabled = result != null, onClick = { result?.let(onApply); onDismiss() }) { Text("결과에 넣기") }
                QuietButton(onClick = onDismiss) { Text("닫기") }
            }
        },
    )
}

// ---------------------------------------------------------------- Amounts

/** Receipt amounts: tick the lines to add up, then split by the number of people. */
@Composable
fun AmountDialog(text: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val amounts = remember(text) { Amounts.find(text) }
    var picked by remember(text) { mutableStateOf(amounts.indices.filter { amounts[it].kind == AmountKind.ITEM }.toSet()) }
    var people by remember { mutableIntStateOf(1) }
    val receiptTotal = amounts.filter { it.kind == AmountKind.TOTAL }.maxOfOrNull { it.value }
    val sum = if (picked.isNotEmpty()) picked.sumOf { amounts[it].value } else receiptTotal ?: 0L
    val each = Amounts.perPerson(sum, people)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("금액 계산") },
        text = {
            if (amounts.isEmpty()) {
                Text("금액을 찾지 못했어요. \"4,500\"이나 \"4500원\"처럼 적힌 숫자를 찾아요.")
            } else Column {
                LazyColumn(Modifier.heightIn(max = 260.dp)) {
                    itemsIndexed(amounts) { i, a ->
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                picked = if (i in picked) picked - i else picked + i
                            },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(colors = quietCheckboxColors(), checked = i in picked, onCheckedChange = { picked = if (it) picked + i else picked - i })
                            Text(
                                a.line,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (a.kind == AmountKind.ITEM) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                Text("합계 ${Amounts.format(sum)}", fontWeight = FontWeight.Bold)
                if (receiptTotal != null && receiptTotal != sum) {
                    Text("영수증 합계 ${Amounts.format(receiptTotal)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.size(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("나눌 사람", modifier = Modifier.weight(1f))
                    SecondaryButton(onClick = { if (people > 1) people-- }) { Text("−") }
                    Text("${people}명", modifier = Modifier.padding(horizontal = 12.dp))
                    SecondaryButton(onClick = { if (people < 50) people++ }) { Text("+") }
                }
                if (people > 1) Text("1인당 ${Amounts.format(each)}", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = {
            PrimaryButton(enabled = amounts.isNotEmpty(), onClick = {
                val msg = if (people > 1) {
                    "합계 ${Amounts.format(sum)} / ${people}명 · 1인당 ${Amounts.format(each)}"
                } else {
                    "합계 ${Amounts.format(sum)}"
                }
                ShareHelper.copyToClipboard(context, msg, "복사했어요 · $msg")
            }) { Text("복사") }
        },
        dismissButton = { QuietButton(onClick = onDismiss) { Text("닫기") } },
    )
}

// ---------------------------------------------------------------- Nouns

/** "명사만 뽑기": nouns as chips (tap one to leave it out), then copy or put them in the result. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun NounsDialog(text: String, onApply: (String) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var nouns by remember { mutableStateOf<List<com.snaptext.Noun>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var byCount by remember { mutableStateOf(false) }
    var removed by remember { mutableStateOf(emptySet<String>()) }
    LaunchedEffect(text) {
        runCatching {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { com.snaptext.Nouns.extract(text) }
        }.onSuccess { nouns = it }.onFailure { failed = true }
    }
    val shown = nouns.orEmpty().let { list -> if (byCount) list.sortedByDescending { it.count } else list }
    val kept = shown.filter { it.word !in removed }.map { it.word }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("명사만 뽑기") },
        text = {
            Column {
                when {
                    failed -> Text("명사를 뽑지 못했어요.")
                    nouns == null -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Progress()
                        Spacer(Modifier.width(12.dp))
                        Text("사전을 불러오는 중… (처음 한 번만 잠깐 걸려요)", style = MaterialTheme.typography.bodyMedium)
                    }
                    shown.isEmpty() -> Text("명사를 찾지 못했어요.")
                    else -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ChoiceChip(selected = !byCount, onClick = { byCount = false }, label = { Text("나온 순", style = MaterialTheme.typography.bodySmall) })
                            ChoiceChip(selected = byCount, onClick = { byCount = true }, label = { Text("많이 나온 순", style = MaterialTheme.typography.bodySmall) })
                        }
                        Text(
                            "누르면 빼고, 다시 누르면 넣어요.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 4.dp),
                        )
                        androidx.compose.foundation.layout.FlowRow(
                            Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            shown.forEach { n ->
                                val off = n.word in removed
                                ChoiceChip(
                                    selected = !off,
                                    onClick = { removed = if (off) removed - n.word else removed + n.word },
                                    label = {
                                        Text(
                                            if (n.count > 1) "${n.word} ×${n.count}" else n.word,
                                            textDecoration = if (off) androidx.compose.ui.text.style.TextDecoration.LineThrough else null,
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            PrimaryButton(enabled = kept.isNotEmpty(), onClick = {
                ShareHelper.copyToClipboard(context, kept.joinToString("\n"), "명사 ${kept.size}개를 복사했어요.")
            }) { Text("복사") }
        },
        dismissButton = {
            Row {
                QuietButton(enabled = kept.isNotEmpty(), onClick = { onApply(kept.joinToString("\n")); onDismiss() }) { Text("결과에 넣기") }
                QuietButton(onClick = onDismiss) { Text("닫기") }
            }
        },
    )
}
