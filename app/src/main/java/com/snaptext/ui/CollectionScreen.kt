package com.snaptext.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.snaptext.Amounts
import com.snaptext.CollectionStore
import com.snaptext.Expense
import com.snaptext.Quiz
import com.snaptext.QuizDeck
import com.snaptext.Quote
import com.snaptext.ShareHelper
import com.snaptext.ui.theme.AppCard
import com.snaptext.ui.theme.ButtonLabel
import com.snaptext.ui.theme.ChoiceChip
import com.snaptext.ui.theme.PrimaryButton
import com.snaptext.ui.theme.QuietButton
import com.snaptext.ui.theme.ReadingText
import com.snaptext.ui.theme.ScreenSurface
import com.snaptext.ui.theme.ScreenTitle
import com.snaptext.ui.theme.SecondaryButton
import com.snaptext.ui.theme.Space
import kotlinx.coroutines.launch
import java.time.YearMonth

private enum class Shelf(val label: String) { QUOTES("책 문장"), LEDGER("가계부"), QUIZ("퀴즈") }

/** Everything collected with "활용하기": book sentences, the ledger, and quiz cards. */
@Composable
fun CollectionScreen(onClose: () -> Unit) {
    val context = LocalContext.current
    val store = remember { CollectionStore.get(context) }
    val quotes by store.quotes.items.collectAsStateWithLifecycle()
    val expenses by store.expenses.items.collectAsStateWithLifecycle()
    val decks by store.decks.items.collectAsStateWithLifecycle()
    var chosen by remember { mutableStateOf<Shelf?>(null) }
    // Opens where something was added last.
    val shelf = chosen ?: listOf(
        Shelf.QUOTES to quotes.firstOrNull()?.id, Shelf.LEDGER to expenses.firstOrNull()?.id, Shelf.QUIZ to decks.firstOrNull()?.id,
    ).maxBy { it.second ?: 0L }.first
    var playing by remember { mutableStateOf<Long?>(null) }
    decks.firstOrNull { it.id == playing }?.let { deck ->
        QuizScreen(deck, store, onClose = { playing = null })
        return
    }
    BackHandler(onBack = onClose)
    ScreenSurface {
        ScreenTitle("모음", onBack = onClose)
        Row(Modifier.padding(horizontal = Space.edge), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Shelf.entries.forEach { ChoiceChip(selected = it == shelf, onClick = { chosen = it }, label = { Text(it.label) }) }
        }
        when (shelf) {
            Shelf.QUOTES -> QuoteList(quotes, store)
            Shelf.LEDGER -> Ledger(expenses, store)
            Shelf.QUIZ -> DeckList(decks, store, onPlay = { playing = it.id })
        }
    }
}

@Composable
private fun Empty(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(Space.edge),
    )
}

@Composable
private fun SmallIcon(icon: ImageVector, label: String, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(icon, contentDescription = label, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
    }
}

/** Nothing here can be brought back, so deleting asks first. */
@Composable
private fun ConfirmDelete(what: String, onDismiss: () -> Unit, delete: suspend () -> Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("지울까요?") },
        text = { Text(what, maxLines = 4, overflow = TextOverflow.Ellipsis) },
        confirmButton = {
            QuietButton(onClick = {
                scope.launch {
                    if (!delete()) toast(context, SAVE_FAILED)
                    onDismiss()
                }
            }) { Text("삭제") }
        },
        dismissButton = { QuietButton(onClick = onDismiss) { Text("취소") } },
    )
}

private val listPadding = PaddingValues(horizontal = Space.edge, vertical = Space.item)

// ---------------------------------------------------------------- Book sentences

private fun Quote.source() = listOf(book, date.label()).filter { it.isNotEmpty() }.joinToString(" · ")
private fun Quote.asText() = if (book.isEmpty()) text else "$text\n- $book"

@Composable
private fun QuoteList(quotes: List<Quote>, store: CollectionStore) {
    val context = LocalContext.current
    var deleting by remember { mutableStateOf<Quote?>(null) }
    if (quotes.isEmpty()) {
        Empty("마음에 드는 문장을 찍고, 결과 화면의 ··· 메뉴에서 \"활용하기\", \"책 문장 모으기\"를 눌러 보세요.")
        return
    }
    LazyColumn(contentPadding = listPadding, verticalArrangement = Arrangement.spacedBy(Space.item)) {
        items(quotes, key = { it.id }) { q ->
            AppCard {
                Text(q.text, style = ReadingText, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp))
                Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        q.source(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    SmallIcon(Icons.Outlined.ContentCopy, "복사") { ShareHelper.copyToClipboard(context, q.asText(), "문장을 복사했어요.") }
                    SmallIcon(Icons.Outlined.Share, "공유") { ShareHelper.openShareSheet(context, q.asText()) }
                    SmallIcon(Icons.Outlined.Delete, "삭제") { deleting = q }
                }
            }
        }
    }
    deleting?.let { q -> ConfirmDelete(q.text, onDismiss = { deleting = null }) { store.quotes.remove(q.id) } }
}

// ---------------------------------------------------------------- Ledger

@Composable
private fun ColumnScope.Ledger(expenses: List<Expense>, store: CollectionStore) {
    val context = LocalContext.current
    if (expenses.isEmpty()) {
        Empty("영수증을 찍고, 결과 화면의 ··· 메뉴에서 \"활용하기\", \"가계부에 적기\"를 눌러 보세요.")
        return
    }
    var chosen by remember { mutableStateOf<YearMonth?>(null) }
    // This month, or the last one with something in it.
    val month = chosen ?: YearMonth.now().let { now ->
        val used = expenses.map { YearMonth.from(it.date) }
        if (now in used) now else used.max()
    }
    val shown = expenses.filter { YearMonth.from(it.date) == month }.sortedWith(compareByDescending<Expense> { it.date }.thenByDescending { it.id })
    var editing by remember { mutableStateOf<Expense?>(null) }
    var deleting by remember { mutableStateOf<Expense?>(null) }

    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { chosen = month.minusMonths(1) }) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, contentDescription = "지난달") }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("${month.year}년 ${month.monthValue}월", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(Amounts.format(shown.sumOf { it.amount }), style = MaterialTheme.typography.titleLarge)
        }
        IconButton(onClick = { chosen = month.plusMonths(1) }) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = "다음 달") }
    }
    if (shown.isEmpty()) {
        Text("이 달에는 적은 영수증이 없어요.", textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.fillMaxWidth().padding(24.dp))
        Spacer(Modifier.weight(1f))
    } else {
        LazyColumn(Modifier.weight(1f), contentPadding = listPadding, verticalArrangement = Arrangement.spacedBy(Space.item)) {
            items(shown, key = { it.id }) { e ->
                AppCard(Modifier.clickable { editing = e }) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(e.store.ifEmpty { "영수증" }, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(e.date.label(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(Amounts.format(e.amount), style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
        QuietButton(
            onClick = {
                val rows = shown.reversed().joinToString("\n") { "${it.date}\t${it.store.replace('\t', ' ')}\t${it.amount}" }
                ShareHelper.copyToClipboard(context, "날짜\t쓴 곳\t금액\n$rows", "표로 복사했어요. 엑셀이나 시트에 붙여 넣으세요.")
            },
            modifier = Modifier.fillMaxWidth().padding(horizontal = Space.edge, vertical = 4.dp),
        ) { Text("표로 복사 (엑셀용)") }
    }

    editing?.let { e ->
        ExpenseDialog(
            title = "고치기", start = e, amount = e.amount, date = e.date, shop = e.store, sourceId = e.sourceId,
            onDelete = { editing = null; deleting = e },
            onDismiss = { editing = null },
        )
    }
    deleting?.let { e ->
        ConfirmDelete("${e.store.ifEmpty { "영수증" }} ${Amounts.format(e.amount)}", onDismiss = { deleting = null }) { store.expenses.remove(e.id) }
    }
}

// ---------------------------------------------------------------- Quiz

@Composable
private fun DeckList(decks: List<QuizDeck>, store: CollectionStore, onPlay: (QuizDeck) -> Unit) {
    var deleting by remember { mutableStateOf<QuizDeck?>(null) }
    if (decks.isEmpty()) {
        Empty("외울 글을 찍고, 결과 화면의 ··· 메뉴에서 \"활용하기\", \"퀴즈 카드\"를 눌러 보세요.")
        return
    }
    LazyColumn(contentPadding = listPadding, verticalArrangement = Arrangement.spacedBy(Space.item)) {
        items(decks, key = { it.id }) { deck ->
            AppCard(Modifier.clickable { onPlay(deck) }) {
                Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(deck.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${deck.date.label()} · ${deck.cards.size}장 중 ${deck.cards.count { it.known }}장 외움",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    SmallIcon(Icons.Outlined.Delete, "삭제") { deleting = deck }
                }
            }
        }
    }
    deleting?.let { d -> ConfirmDelete(d.title, onDismiss = { deleting = null }) { store.decks.remove(d.id) } }
}

/** One card at a time: think, look at the answer, say whether it was known. */
@Composable
private fun QuizScreen(deck: QuizDeck, store: CollectionStore, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // The cards of this round: those not known yet, or all of them once everything is.
    fun unknown() = deck.cards.indices.filterNot { deck.cards[it].known }
    var round by remember { mutableStateOf(unknown().ifEmpty { deck.cards.indices.toList() }) }
    var at by remember { mutableIntStateOf(0) }
    var right by remember { mutableIntStateOf(0) }
    var open by remember { mutableStateOf(false) }
    // Kept here as well, so quick taps don't overwrite each other's mark.
    var cards by remember { mutableStateOf(deck.cards) }

    fun answer(known: Boolean) {
        val i = round[at]
        cards = cards.toMutableList().also { it[i] = it[i].copy(known = known) }
        val changed = deck.copy(cards = cards)
        scope.launch { if (!store.decks.put(changed)) toast(context, SAVE_FAILED) }
        if (known) right++
        open = false
        at++
    }
    fun start(next: List<Int>) {
        round = next
        at = 0
        right = 0
        open = false
    }

    ScreenSurface {
        ScreenTitle(deck.title, onBack = onClose) {
            if (at < round.size) {
                Text(
                    "${at + 1} / ${round.size}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(end = 12.dp),
                )
            }
        }
        Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal = Space.edge, vertical = 8.dp), verticalArrangement = Arrangement.Center) {
            AppCard {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp)) {
                    if (at < round.size) {
                        val card = cards[round[at]]
                        Text(Quiz.hide(card.text, card.answer), style = ReadingText)
                        Spacer(Modifier.height(24.dp))
                        Text(
                            if (open) card.answer else "빈칸에 들어갈 말은?",
                            style = if (open) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyMedium,
                            color = if (open) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Text("${round.size}장 중 ${right}장 맞혔어요", style = MaterialTheme.typography.titleLarge)
                    }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(start = Space.edge, end = Space.edge, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val wide = Modifier.weight(1f)
            val left = cards.indices.filterNot { cards[it].known }
            when {
                at >= round.size && left.isNotEmpty() -> {
                    SecondaryButton(onClick = { start(cards.indices.toList()) }, modifier = wide) { ButtonLabel("처음부터") }
                    PrimaryButton(onClick = { start(left) }, modifier = wide) { ButtonLabel("틀린 것만") }
                }
                at >= round.size -> {
                    SecondaryButton(onClick = { start(cards.indices.toList()) }, modifier = wide) { ButtonLabel("처음부터") }
                    PrimaryButton(onClick = onClose, modifier = wide) { ButtonLabel("끝내기") }
                }
                open -> {
                    SecondaryButton(onClick = { answer(false) }, modifier = wide) { ButtonLabel("몰랐어요") }
                    PrimaryButton(onClick = { answer(true) }, modifier = wide) { ButtonLabel("알았어요") }
                }
                else -> PrimaryButton(onClick = { open = true }, modifier = wide) { ButtonLabel("정답 보기") }
            }
        }
    }
}
