package com.snaptext.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.snaptext.HistoryItem
import com.snaptext.TextDiff
import com.snaptext.ui.theme.AppCard
import com.snaptext.ui.theme.AppShape
import com.snaptext.ui.theme.ChoiceChip
import com.snaptext.ui.theme.Progress
import com.snaptext.ui.theme.ReadingText
import com.snaptext.ui.theme.ScreenSurface
import com.snaptext.ui.theme.ScreenTitle
import com.snaptext.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One of the two versions to compare; [name] says which photo it is. */
data class Version(val name: String, val text: String)

/** "바뀐 곳 찾기": what differs between two versions of a document. */
@Composable
fun CompareScreen(before: Version, after: Version, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    // Which one is older is only a guess, so it can be turned around.
    var turned by remember { mutableStateOf(false) }
    var whole by remember { mutableStateOf(false) }
    val old = if (turned) after else before
    val new = if (turned) before else after
    val result by produceState<Pair<TextDiff.Result, List<TextDiff.Part>>?>(null, old, new) {
        value = withContext(Dispatchers.Default) {
            TextDiff.compare(old.text, new.text).let { it to TextDiff.parts(old.text, new.text, it.changes) }
        }
    }
    ScreenSurface {
        ScreenTitle("바뀐 곳 찾기", onBack = onClose)
        val (diff, parts) = result ?: run {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Progress(size = 32.dp) }
            return@ScreenSurface
        }
        Column(Modifier.padding(horizontal = Space.edge)) {
            Text(
                if (diff.changes.isEmpty()) "바뀐 곳을 찾지 못했어요" else "바뀐 곳 ${diff.changes.size}군데",
                style = MaterialTheme.typography.titleMedium,
            )
            Text("${old.name} → ${new.name}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                when {
                    diff.changes.isEmpty() -> "사진에서 읽은 글자끼리 비교했어요. 중요한 문서는 원본도 확인하세요."
                    diff.same < 0.3f -> "겹치는 글이 거의 없어요. 같은 문서의 두 버전이 맞는지 확인해 주세요."
                    else -> "사진을 잘못 읽은 글자도 바뀐 곳으로 나올 수 있어요. 중요한 문서는 원본도 확인하세요."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
            if (diff.changes.isNotEmpty()) {
                Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChoiceChip(selected = !whole, onClick = { whole = false }, label = { Text("바뀐 곳만") })
                    ChoiceChip(selected = whole, onClick = { whole = true }, label = { Text("전체 글") })
                    ChoiceChip(selected = false, onClick = { turned = !turned }, label = { Text("앞뒤 바꾸기") })
                }
            }
        }
        if (whole || diff.changes.isEmpty()) {
            Text(
                marked(parts),
                style = ReadingText,
                modifier = Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Space.edge, vertical = Space.item),
            )
        } else {
            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = Space.edge, vertical = Space.item),
                verticalArrangement = Arrangement.spacedBy(Space.item),
            ) {
                itemsIndexed(diff.changes) { i, change ->
                    AppCard {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                "${i + 1} · " + when {
                                    change.before == null -> "더해짐"
                                    change.after == null -> "빠짐"
                                    else -> "바뀜"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(marked(around(parts, i)), style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            }
        }
    }
}

/** Letters shown on either side of a change. */
private const val CONTEXT = 24

/** The parts of change [index] with a little of the text around it. */
internal fun around(parts: List<TextDiff.Part>, index: Int): List<TextDiff.Part> {
    val first = parts.indexOfFirst { it.change == index }
    val last = parts.indexOfLast { it.change == index }
    if (first < 0) return emptyList()
    fun line(s: String) = s.replace(Regex("\\s+"), " ")
    val left = parts.getOrNull(first - 1)?.takeIf { it.kind == TextDiff.Kind.SAME }?.let {
        val all = line(it.text)
        it.copy(text = (if (all.length > CONTEXT) "…" else "") + all.takeLast(CONTEXT).trimStart())
    }
    val right = parts.getOrNull(last + 1)?.takeIf { it.kind == TextDiff.Kind.SAME }?.let {
        val all = line(it.text)
        it.copy(text = if (all.length > CONTEXT) all.take(CONTEXT) + "…" else all)
    }
    return listOfNotNull(left) + parts.subList(first, last + 1) + listOfNotNull(right)
}

/** Old words struck through, new ones bold on a grey ground: told apart without colour. */
@Composable
private fun marked(parts: List<TextDiff.Part>): AnnotatedString {
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    val ground: Color = MaterialTheme.colorScheme.surfaceContainerHighest
    return remember(parts, soft, ground) {
        buildAnnotatedString {
            parts.forEach { part ->
                when (part.kind) {
                    TextDiff.Kind.SAME -> append(part.text)
                    TextDiff.Kind.REMOVED -> {
                        withStyle(SpanStyle(color = soft, textDecoration = TextDecoration.LineThrough)) { append(part.text) }
                        append(" ")
                    }
                    TextDiff.Kind.ADDED -> withStyle(SpanStyle(fontWeight = FontWeight.Bold, background = ground)) { append(part.text) }
                }
            }
        }
    }
}

/** Picks a record, those without text only when that is no matter. Says [nothing] when there is none. */
@Composable
fun PickRecordScreen(title: String, nothing: String, items: List<HistoryItem>, needsText: Boolean = true, onPick: (HistoryItem) -> Unit, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val texts by produceState<Map<Long, String>?>(null, items) {
        value = withContext(Dispatchers.IO) { items.associate { it.id to it.text } }
    }
    val shown = texts?.let { all -> items.filter { !needsText || !all[it.id].isNullOrBlank() } }
    ScreenSurface {
        ScreenTitle(title, onBack = onClose)
        when {
            shown == null -> Unit
            shown.isEmpty() -> Text(
                nothing,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(horizontal = Space.edge, vertical = Space.item),
            )
            else -> LazyColumn(
                contentPadding = PaddingValues(horizontal = Space.edge, vertical = Space.item),
                verticalArrangement = Arrangement.spacedBy(Space.item),
            ) {
                items(shown, key = { it.id }) { item ->
                    AppCard(Modifier.clickable { onPick(item) }) {
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Thumb(item, Modifier.size(64.dp).clip(AppShape))
                            Column(Modifier.padding(start = 12.dp)) {
                                Text(formatDate(item.id) + kindLabel(item), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(texts?.get(item.id).orEmpty().ifBlank { "읽은 글자 없음" }, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Compares the text on screen with a record that the user picks. [id] is its own record, null for one that has none. */
@Composable
fun CompareTool(text: String, id: Long?, items: List<HistoryItem>, onClose: () -> Unit) {
    var other by remember { mutableStateOf<HistoryItem?>(null) }
    val picked = other
    if (picked == null) {
        PickRecordScreen(
            title = "어느 기록과 비교할까요?",
            nothing = "비교할 기록이 없어요. 다른 버전을 먼저 찍어 주세요.",
            items = remember(items, id) { items.filter { it.id != id } },
            onPick = { other = it },
            onClose = onClose,
        )
        return
    }
    val theirs = recordVersion(picked) ?: return
    val own = Version(if (id == null) "지금 찍은 글" else formatDate(id), text)
    val ownIsNewer = id == null || id > picked.id
    CompareScreen(if (ownIsNewer) theirs else own, if (ownIsNewer) own else theirs, onClose = { other = null })
}

/** Compares two records, the older one first. */
@Composable
fun CompareRecords(a: HistoryItem, b: HistoryItem, onClose: () -> Unit) {
    val before = recordVersion(if (a.id < b.id) a else b) ?: return
    val after = recordVersion(if (a.id < b.id) b else a) ?: return
    CompareScreen(before, after, onClose)
}

/** Null until its text is loaded. */
@Composable
private fun recordVersion(item: HistoryItem): Version? {
    val text by produceState<String?>(null, item) { value = withContext(Dispatchers.IO) { item.text } }
    return text?.let { Version(formatDate(item.id), it) }
}
