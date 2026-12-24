package com.snaptext.ui

import android.graphics.Bitmap
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.automirrored.outlined.StickyNote2
import androidx.compose.material.icons.outlined.ConfirmationNumber
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.FormatQuote
import androidx.compose.material.icons.outlined.Quiz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.snaptext.Amounts
import com.snaptext.CollectionStore
import com.snaptext.Expense
import com.snaptext.Nouns
import com.snaptext.Quiz
import com.snaptext.QuizCard
import com.snaptext.QuizDeck
import com.snaptext.QuizDraft
import com.snaptext.Quote
import com.snaptext.Quotes
import com.snaptext.Receipts
import com.snaptext.ShareHelper
import com.snaptext.ui.theme.PrimaryButton
import com.snaptext.ui.theme.Progress
import com.snaptext.ui.theme.QuietButton
import com.snaptext.ui.theme.ReadingText
import com.snaptext.ui.theme.SecondaryButton
import com.snaptext.ui.theme.fieldColors
import com.snaptext.ui.theme.quietCheckboxColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset

/** What "활용하기" on the result screen is showing. */
enum class Extra { CHOOSE, SIGNATURE, BOARD, QUOTES, RECEIPT, QUIZ, COUPON, COLLECTION }

internal fun LocalDate.label() = "$year. $monthValue. $dayOfMonth."

/** The features behind the one "활용하기" item, so the result menu grows by a single line. */
@Composable
fun ExtraTools(
    open: Extra,
    onOpen: (Extra?) -> Unit,
    photo: Bitmap,
    text: String,
    historyId: Long?,
    frame: Rect?,
    onReadBoard: suspend () -> BoardReading,
    onApply: (String) -> Unit,
) {
    val close = { onOpen(null) }
    when (open) {
        Extra.CHOOSE -> ChooseDialog(hasText = text.isNotBlank(), onOpen = onOpen, onDismiss = close)
        Extra.SIGNATURE -> SignatureScreen(photo, frame, onClose = close)
        Extra.BOARD -> BoardDialog(onReadBoard, onApply = onApply, onDismiss = close)
        Extra.QUOTES -> QuotesDialog(text, onDismiss = close)
        Extra.RECEIPT -> ReceiptDialog(text, historyId, onDismiss = close)
        Extra.QUIZ -> QuizDialog(text, onDismiss = close)
        Extra.COUPON -> CouponDialog(text, photo, start = null, onDismiss = close)
        Extra.COLLECTION -> CollectionScreen(onClose = close)
    }
}

@Composable
private fun ChooseDialog(hasText: Boolean, onOpen: (Extra?) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("활용하기") },
        text = {
            LazyColumn {
                item { Choice(Icons.Outlined.Draw, "서명 이미지", "배경이 투명한 그림으로 저장") { onOpen(Extra.SIGNATURE) } }
                item { Choice(Icons.AutoMirrored.Outlined.StickyNote2, "칠판 정리", "칠판 글을 메모로") { onOpen(Extra.BOARD) } }
                item { Choice(Icons.Outlined.FormatQuote, "책 문장 모으기", "고른 문장을 날짜와 함께", hasText) { onOpen(Extra.QUOTES) } }
                item { Choice(Icons.AutoMirrored.Outlined.ReceiptLong, "가계부에 적기", "영수증 금액과 날짜를 월별로", hasText) { onOpen(Extra.RECEIPT) } }
                item { Choice(Icons.Outlined.Quiz, "퀴즈 카드", "글을 빈칸 문제로", hasText) { onOpen(Extra.QUIZ) } }
                item { Choice(Icons.Outlined.ConfirmationNumber, "쿠폰 지킴이", "기한이 끝나기 전에 알림") { onOpen(Extra.COUPON) } }
            }
        },
        confirmButton = { QuietButton(onClick = { onOpen(Extra.COLLECTION) }) { Text("모음 보기") } },
        dismissButton = { QuietButton(onClick = onDismiss) { Text("닫기") } },
    )
}

@Composable
private fun Choice(icon: ImageVector, title: String, detail: String, enabled: Boolean = true, onClick: () -> Unit) {
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick).padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = if (enabled) MaterialTheme.colorScheme.onSurface else soft.copy(alpha = 0.5f))
        Spacer(Modifier.width(16.dp))
        Column {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = if (enabled) MaterialTheme.colorScheme.onSurface else soft.copy(alpha = 0.5f))
            Text(if (enabled) detail else "읽은 글이 있어야 해요", style = MaterialTheme.typography.bodySmall, color = soft)
        }
    }
}

// ---------------------------------------------------------------- Board

@Composable
private fun BoardDialog(onRead: suspend () -> BoardReading, onApply: (String) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var reading by remember { mutableStateOf<BoardReading?>(null) }
    var failed by remember { mutableStateOf(false) }
    var memo by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        try {
            reading = onRead().also { memo = it.memo }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            failed = true
        }
    }
    val ready = memo.isNotBlank()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("칠판 정리") },
        text = {
            val r = reading
            Column {
                when {
                    failed -> Text("칠판을 읽지 못했어요. 다시 시도해 주세요.")
                    r == null -> Waiting("칠판을 또렷하게 해서 읽는 중…")
                    r.memo.isBlank() -> Text("칠판에서 글자를 찾지 못했어요. 조금 더 가까이, 정면에서 찍어 보세요.")
                    else -> OutlinedTextField(
                        colors = fieldColors(),
                        value = memo,
                        onValueChange = { memo = it },
                        textStyle = ReadingText,
                        modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
                    )
                }
                val note = when {
                    r == null -> null
                    r.needsHandwriting -> "손으로 쓴 판서는 설정의 \"손글씨 인식\"에서 파일을 받아 두면 더 잘 읽어요."
                    r.unsure -> "읽기 어려운 글씨라 틀린 곳이 있을 수 있어요."
                    else -> null
                }
                if (note != null) Note(note)
            }
        },
        confirmButton = {
            PrimaryButton(enabled = ready, onClick = { ShareHelper.copyToClipboard(context, memo, "메모를 복사했어요."); onDismiss() }) { Text("복사") }
        },
        dismissButton = {
            Row {
                QuietButton(enabled = ready, onClick = { onApply(memo); onDismiss() }) { Text("결과에 넣기") }
                QuietButton(onClick = onDismiss) { Text("닫기") }
            }
        },
    )
}

@Composable
private fun Waiting(what: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Progress()
        Spacer(Modifier.width(12.dp))
        Text(what, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun Note(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 8.dp),
    )
}

// ---------------------------------------------------------------- Book sentences

@Composable
private fun QuotesDialog(text: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { CollectionStore.get(context) }
    val sentences = remember(text) { Quotes.sentences(text) }
    // A photo of just the sentence needs no picking; from a whole page the user chooses.
    var picked by remember(text) { mutableStateOf(if (sentences.size <= 2) sentences.indices.toSet() else emptySet()) }
    // Usually the same book as last time.
    var book by remember { mutableStateOf(store.quotes.items.value.firstOrNull()?.book.orEmpty()) }
    var saving by remember { mutableStateOf(false) }

    fun save() {
        saving = true
        val today = LocalDate.now()
        val quotes = Quotes.join(sentences, picked).map { Quote(CollectionStore.newId(), it, book.trim(), today) }
        scope.launch {
            val ok = store.quotes.put(*quotes.toTypedArray())
            saving = false
            toast(context, if (ok) "모음에 넣었어요." else SAVE_FAILED)
            if (ok) onDismiss()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("책 문장 모으기") },
        text = {
            if (sentences.isEmpty()) {
                Text("모을 문장을 찾지 못했어요.")
            } else Column {
                LazyColumn(Modifier.heightIn(max = 300.dp)) {
                    itemsIndexed(sentences) { i, sentence ->
                        CheckRow(i in picked, { picked = if (it) picked + i else picked - i }) {
                            Text(sentence, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    colors = fieldColors(),
                    value = book,
                    onValueChange = { book = it.take(60) },
                    label = { Text("책 제목 (선택)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = { PrimaryButton(enabled = picked.isNotEmpty() && !saving, onClick = ::save) { Text("모으기") } },
        dismissButton = { QuietButton(onClick = onDismiss) { Text("닫기") } },
    )
}

@Composable
private fun CheckRow(checked: Boolean, onChange: (Boolean) -> Unit, content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(colors = quietCheckboxColors(), checked = checked, onCheckedChange = onChange)
        content()
    }
}

// ---------------------------------------------------------------- Ledger

@Composable
private fun ReceiptDialog(text: String, historyId: Long?, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val store = remember { CollectionStore.get(context) }
    val before = remember { historyId?.let { id -> store.expenses.items.value.firstOrNull { it.sourceId == id } } }
    val guess = remember(text) { Receipts.read(text) }
    ExpenseDialog(
        title = "가계부에 적기",
        start = before,
        amount = before?.amount ?: guess.amount,
        date = before?.date ?: guess.date ?: LocalDate.now(),
        shop = before?.store ?: guess.store,
        sourceId = historyId,
        note = when {
            before != null -> "이미 적은 영수증이에요. 저장하면 내용이 바뀌어요."
            guess.amount == null -> "금액을 찾지 못했어요. 직접 적어 주세요."
            guess.date == null -> "날짜를 찾지 못해 오늘로 넣었어요."
            else -> "영수증과 같은지 확인해 주세요."
        },
        onDismiss = onDismiss,
    )
}

/** Adds a receipt to the ledger, or changes [start]. */
@Composable
internal fun ExpenseDialog(
    title: String,
    start: Expense?,
    amount: Long?,
    date: LocalDate,
    shop: String,
    sourceId: Long?,
    note: String? = null,
    onDelete: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { CollectionStore.get(context) }
    var sum by remember { mutableStateOf(amount?.toString().orEmpty()) }
    var day by remember { mutableStateOf(date) }
    var name by remember { mutableStateOf(shop) }
    var pickDay by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val value = sum.toLongOrNull()?.takeIf { it > 0 }

    fun save() {
        val paid = value ?: return
        saving = true
        val expense = Expense(start?.id ?: CollectionStore.newId(), day, paid, name.trim(), sourceId)
        scope.launch {
            val ok = store.expenses.put(expense)
            saving = false
            if (!ok) {
                toast(context, SAVE_FAILED)
                return@launch
            }
            val month = YearMonth.from(day)
            val total = store.expenses.items.value.filter { YearMonth.from(it.date) == month }.sumOf { it.amount }
            toast(context, "적었어요 · ${month.monthValue}월 합계 ${Amounts.format(total)}")
            onDismiss()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    colors = fieldColors(),
                    value = sum,
                    onValueChange = { new -> sum = new.filter(Char::isDigit).take(9) },
                    label = { Text("금액") },
                    suffix = { Text("원") },
                    supportingText = value?.let { { Text(Amounts.format(it)) } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    colors = fieldColors(),
                    value = name,
                    onValueChange = { name = it.take(Receipts.MAX_STORE) },
                    label = { Text("쓴 곳") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                SecondaryButton(onClick = { pickDay = true }, modifier = Modifier.fillMaxWidth()) { Text("날짜  ${day.label()}") }
                if (note != null) Note(note)
            }
        },
        confirmButton = { PrimaryButton(enabled = value != null && !saving, onClick = ::save) { Text("저장") } },
        dismissButton = {
            Row {
                if (onDelete != null) QuietButton(onClick = onDelete) { Text("삭제") }
                QuietButton(onClick = onDismiss) { Text("닫기") }
            }
        },
    )
    if (pickDay) DayPicker(day, onPick = { day = it; pickDay = false }, onDismiss = { pickDay = false })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DayPicker(day: LocalDate, onPick: (LocalDate) -> Unit, onDismiss: () -> Unit) {
    // The picker counts in UTC days.
    val state = rememberDatePickerState(initialSelectedDateMillis = day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
    val c = MaterialTheme.colorScheme
    val colors = DatePickerDefaults.colors(
        containerColor = c.surface,
        selectedDayContainerColor = c.onSurface, selectedDayContentColor = c.surface,
        selectedYearContainerColor = c.onSurface, selectedYearContentColor = c.surface,
        todayDateBorderColor = c.onSurfaceVariant, todayContentColor = c.onSurface,
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        colors = colors,
        tonalElevation = 0.dp,
        confirmButton = {
            QuietButton(onClick = {
                val ms = state.selectedDateMillis
                if (ms == null) onDismiss() else onPick(Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate())
            }) { Text("확인") }
        },
        dismissButton = { QuietButton(onClick = onDismiss) { Text("취소") } },
    ) { DatePicker(state, colors = colors, showModeToggle = false) }
}

// ---------------------------------------------------------------- Quiz

@Composable
private fun QuizDialog(text: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { CollectionStore.get(context) }
    var drafts by remember { mutableStateOf<List<QuizDraft>?>(null) }
    var title by remember {
        mutableStateOf(text.lines().map(String::trim).firstOrNull { it.count(Char::isLetter) >= 2 }.orEmpty().take(20))
    }
    var saving by remember { mutableStateOf(false) }
    LaunchedEffect(text) {
        drafts = withContext(Dispatchers.Default) {
            // Without the dictionary the words are guessed by their endings.
            Quiz.drafts(text, runCatching { Nouns.extract(text) }.getOrDefault(emptyList()))
        }
    }
    // Per card: which of its words is blanked, or null when the card is left out.
    var choice by remember(drafts) { mutableStateOf<List<Int?>>(drafts.orEmpty().map { 0 }) }
    fun set(i: Int, to: Int?) { choice = choice.toMutableList().also { it[i] = to } }
    val cards = drafts.orEmpty().mapIndexedNotNull { i, d -> choice.getOrNull(i)?.let { QuizCard(d.text, d.answers[it]) } }

    fun save() {
        saving = true
        val today = LocalDate.now()
        val deck = QuizDeck(CollectionStore.newId(), title.trim().ifEmpty { "${today.monthValue}월 ${today.dayOfMonth}일 퀴즈" }, today, cards)
        scope.launch {
            val ok = store.decks.put(deck)
            saving = false
            toast(context, if (ok) "퀴즈 ${cards.size}장을 모음에 넣었어요." else SAVE_FAILED)
            if (ok) onDismiss()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("퀴즈 카드") },
        text = {
            val list = drafts
            when {
                list == null -> Waiting("빈칸을 고르는 중…")
                list.isEmpty() -> Text("문제로 만들 문장을 찾지 못했어요. 문장이 있는 글로 해 보세요.")
                else -> Column {
                    OutlinedTextField(
                        colors = fieldColors(),
                        value = title,
                        onValueChange = { title = it.take(40) },
                        label = { Text("제목") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    LazyColumn(Modifier.heightIn(max = 300.dp)) {
                        itemsIndexed(list) { i, draft ->
                            val at = choice.getOrNull(i)
                            var last by remember { mutableIntStateOf(0) }
                            CheckRow(at != null, { set(i, if (it) last else null) }) {
                                Column(Modifier.weight(1f)) {
                                    val answer = draft.answers[at ?: last]
                                    Text(Quiz.hide(draft.text, answer), style = MaterialTheme.typography.bodyMedium)
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            "정답: $answer",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.weight(1f),
                                        )
                                        if (at != null && draft.answers.size > 1) {
                                            QuietButton(onClick = { last = (at + 1) % draft.answers.size; set(i, last) }) {
                                                Text("다른 낱말", style = MaterialTheme.typography.bodySmall)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { PrimaryButton(enabled = cards.isNotEmpty() && !saving, onClick = ::save) { Text("${cards.size}장 만들기") } },
        dismissButton = { QuietButton(onClick = onDismiss) { Text("닫기") } },
    )
}

internal const val SAVE_FAILED = "저장하지 못했어요. 폰의 저장 공간을 확인해 주세요."

internal fun toast(context: android.content.Context, text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
