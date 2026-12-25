package com.snaptext.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.ZeroCornerSize
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.snaptext.ChatIntent
import com.snaptext.ChatTools
import com.snaptext.DiffPart
import com.snaptext.ShareHelper
import com.snaptext.ui.theme.AppShape
import com.snaptext.ui.theme.Progress
import com.snaptext.ui.theme.QuietButton
import com.snaptext.ui.theme.ReadingText
import com.snaptext.ui.theme.Space
import com.snaptext.ui.theme.appTween
import com.snaptext.ui.theme.fieldColors
import kotlinx.coroutines.launch

/** The panel's share of the height: half, or a little more while the keyboard takes space from both. */
@Composable
private fun panelShare(): Float = if (WindowInsets.ime.getBottom(LocalDensity.current) > 0) 0.62f else 0.5f

/** Keeps the result above the open chat panel; the keyboard is already left out. */
@Composable
fun Modifier.aboveChat(): Modifier = wrapContentHeight(Alignment.Top).fillMaxHeight(1f - panelShare())

/** The text being talked about, to read along while the chat is open. */
@Composable
fun ChatSourceText(text: String) {
    SelectionContainer {
        Text(
            text,
            style = ReadingText,
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        )
    }
}

/**
 * The chat on the result screen: covers the lower half, grows to the full screen when pulled up and
 * closes when swiped down. The photo and the text stay visible above it.
 */
@Composable
fun ChatPanel(
    session: ChatSession,
    text: String,
    layoutTable: () -> String,
    onApply: (String) -> Unit,
    onClose: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val deletion = rememberDeletion()
    val half = panelShare()
    var expanded by remember { mutableStateOf(false) }
    val share = remember { Animatable(0f) }
    LaunchedEffect(expanded, half) { share.animateTo(if (expanded) 1f else half, appTween()) }
    fun close() {
        scope.launch {
            share.animateTo(0f, appTween())
            onClose()
        }
    }
    BackHandler { close() }

    val density = LocalDensity.current
    val bottom = maxOf(WindowInsets.navigationBars.getBottom(density), WindowInsets.ime.getBottom(density))
    BoxWithConstraints(Modifier.fillMaxSize().statusBarsPadding(), contentAlignment = Alignment.BottomCenter) {
        val full = (constraints.maxHeight - bottom).toFloat().coerceAtLeast(1f)
        val (height, inset) = with(density) { (full * share.value + bottom).toDp() to bottom.toDp() }
        val drag = rememberDraggableState { dy ->
            scope.launch { share.snapTo((share.value - dy / full).coerceIn(0f, 1f)) }
        }
        Surface(
            modifier = Modifier.fillMaxWidth().height(height),
            shape = AppShape.copy(bottomStart = ZeroCornerSize, bottomEnd = ZeroCornerSize),
            color = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(Modifier.fillMaxSize().padding(bottom = inset)) {
                Column(
                    Modifier.fillMaxWidth().draggable(
                        drag, Orientation.Vertical,
                        onDragStopped = { velocity ->
                            val from = if (expanded) 1f else half
                            val moved = share.value - from
                            when {
                                moved < -0.12f || velocity > FLING -> if (expanded) expanded = false else close()
                                (moved > 0.12f || velocity < -FLING) && !expanded -> expanded = true
                                else -> scope.launch { share.animateTo(from, appTween()) }
                            }
                        },
                    ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier.padding(top = 8.dp).size(width = 32.dp, height = 4.dp)
                            .background(MaterialTheme.colorScheme.outline, CircleShape),
                    )
                    Row(Modifier.fillMaxWidth().padding(start = Space.edge, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("물어보기", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        if (session.messages.isNotEmpty()) {
                            IconButton(onClick = { deletion.gone = Deletion.Gone("대화를 지웠어요", session.clear()) }) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "대화 지우기")
                            }
                        }
                        IconButton(onClick = { expanded = !expanded }) {
                            Icon(
                                if (expanded) Icons.Outlined.ExpandMore else Icons.Outlined.ExpandLess,
                                contentDescription = if (expanded) "절반으로 줄이기" else "전체 화면으로 키우기",
                            )
                        }
                    }
                }
                Conversation(session, text, onApply, Modifier.weight(1f))
                DeletionNotice(deletion, Modifier.padding(horizontal = Space.edge, vertical = 8.dp))
                Questions(session, text) { question, intent -> session.ask(question, intent, text, layoutTable) }
            }
        }
    }
}

private const val FLING = 1200f

@Composable
private fun Conversation(session: ChatSession, text: String, onApply: (String) -> Unit, modifier: Modifier) {
    val list = rememberLazyListState()
    val messages = session.messages
    LaunchedEffect(messages.size, session.status != null) {
        val last = messages.size + (if (session.status != null) 1 else 0) - 1
        // The offset is past the end on purpose: it shows the bottom of a long answer, where the buttons are.
        if (last >= 0) list.animateScrollToItem(last, Int.MAX_VALUE / 2)
    }
    LazyColumn(
        modifier.fillMaxWidth().padding(horizontal = Space.edge),
        state = list,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (messages.isEmpty() && session.status == null) {
            item {
                Text(
                    "읽은 글에서 필요한 것을 뽑아 드려요. 앱 사용법도 물어보세요. 모두 폰 안에서만 처리해요.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        items(messages) { m -> if (m.fromUser) Question(m.text) else Answer(m, text, onApply) }
        session.status?.let { status ->
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Progress(16.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(status, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    QuietButton(onClick = session::stop) { Text("멈춤") }
                }
            }
        }
    }
}

@Composable
private fun Question(text: String) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.widthIn(max = 280.dp)
                .background(MaterialTheme.colorScheme.secondaryContainer, AppShape)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun Answer(m: ChatMessage, currentText: String, onApply: (String) -> Unit) {
    val context = LocalContext.current
    Column(Modifier.fillMaxWidth()) {
        SelectionContainer {
            when (m.style) {
                ChatStyle.TABLE -> TableView(m.text)
                ChatStyle.TRANSLATION -> TranslationView(m.original.orEmpty(), m.text)
                ChatStyle.REWRITE -> RewriteView(m.original.orEmpty(), m.text)
                else -> Text(m.text, style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (m.style != ChatStyle.INFO) {
            // Lines the label up with the answer above it.
            Row(Modifier.offset(x = (-12).dp), verticalAlignment = Alignment.CenterVertically) {
                QuietButton(onClick = { ShareHelper.copyToClipboard(context, m.text) }) { Text("복사") }
                if (m.style == ChatStyle.REWRITE) {
                    // Only while the text is still the one that was rewritten, so later edits are never lost.
                    QuietButton(onClick = { onApply(m.text) }, enabled = currentText == m.original) {
                        Text(if (currentText == m.text) "적용됨" else "적용")
                    }
                }
            }
        }
        if (m.style != ChatStyle.INFO) {
            Text(
                if (m.text.any(Char::isDigit)) "틀릴 수 있어요. 금액·날짜는 원문과 대조해 주세요." else "틀릴 수 있어요.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun TableView(tsv: String) {
    val columns = remember(tsv) { tsv.lines().maxOf { line -> line.count { it == '\t' } + 1 } }
    val rows = remember(tsv) {
        tsv.lines().map { line ->
            val cells = line.split('\t')
            // "합계 | 15,500" skips the quantity column: a closing amount belongs under the other amounts.
            if (cells.size in 2 until columns && cells.last().any(Char::isDigit)) {
                cells.dropLast(1) + List(columns - cells.size) { "" } + cells.last()
            } else {
                cells
            }
        }
    }
    Column(Modifier.fillMaxWidth()) {
        rows.forEach { row ->
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                for (i in 0 until columns) {
                    Text(
                        row.getOrElse(i) { "" },
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = if (i > 0) TextAlign.End else TextAlign.Start,
                        modifier = Modifier.weight(if (i == 0) 2f else 1f).padding(start = if (i > 0) 8.dp else 0.dp),
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

/** Each original line with its translation right under it. */
@Composable
private fun TranslationView(original: String, translated: String) {
    val pairs = remember(original, translated) { original.lines().zip(translated.lines()).filter { it.first.isNotBlank() } }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        pairs.forEach { (from, to) ->
            Column {
                Text(from, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(to, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** The new text with additions highlighted and removals struck through. */
@Composable
private fun RewriteView(original: String, rewritten: String) {
    val parts = remember(original, rewritten) { ChatTools.diff(original.trim(), rewritten) }
    val added = SpanStyle(background = MaterialTheme.colorScheme.secondaryContainer, fontWeight = FontWeight.Bold)
    val removed = SpanStyle(color = MaterialTheme.colorScheme.onSurfaceVariant, textDecoration = TextDecoration.LineThrough)
    Text(
        buildAnnotatedString {
            parts.forEach { part ->
                when (part.op) {
                    DiffPart.Op.SAME -> append(part.text)
                    DiffPart.Op.ADDED -> withStyle(added) { append(part.text) }
                    // A removed line break would be invisible, so it gets a mark of its own.
                    DiffPart.Op.REMOVED -> withStyle(removed) { append(part.text.replace(Regex("\\n+"), "↵")) }
                }
            }
        },
        style = MaterialTheme.typography.bodyMedium,
    )
}

/** The four chips and the input field. */
@Composable
private fun Questions(session: ChatSession, text: String, onAsk: (String, ChatIntent) -> Unit) {
    val chips = remember(text) { ChatTools.chipsFor(ChatTools.kindOf(text)) }
    var input by remember { mutableStateOf("") }
    val idle = session.status == null && text.isNotBlank()
    fun send() {
        val question = input.trim()
        if (question.isEmpty() || !idle) return
        input = ""
        onAsk(question, ChatTools.parse(question))
    }
    Column(Modifier.fillMaxWidth().padding(start = Space.edge, end = Space.edge, bottom = Space.small)) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            chips.forEach { chip ->
                // Narrower than ChoiceChip, so all four fit side by side on a 360dp screen.
                Surface(
                    onClick = { onAsk(chip.label, ChatTools.intentOf(chip)) },
                    enabled = idle,
                    shape = AppShape,
                    color = MaterialTheme.colorScheme.surface,
                    contentColor = if (idle) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                ) {
                    Text(
                        chip.label,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    )
                }
            }
        }
        OutlinedTextField(
            value = input,
            onValueChange = { input = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("직접 물어보기") },
            maxLines = 3,
            colors = fieldColors(),
            textStyle = MaterialTheme.typography.bodyLarge,
            shape = AppShape,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { send() }),
            trailingIcon = {
                IconButton(onClick = { send() }, enabled = idle && input.isNotBlank()) {
                    Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = "보내기")
                }
            },
        )
    }
}
