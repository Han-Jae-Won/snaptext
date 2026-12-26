package com.snaptext.ui

import android.graphics.Bitmap
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.snaptext.ui.theme.ChoiceChip
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Handyman
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.snaptext.ui.theme.AppCard
import com.snaptext.ui.theme.AppShape
import com.snaptext.ui.theme.PrimaryButton
import com.snaptext.ui.theme.QuietButton
import com.snaptext.ui.theme.ScreenSurface
import com.snaptext.ui.theme.ScreenTitle
import com.snaptext.ui.theme.SecondaryButton
import com.snaptext.ui.theme.Space
import com.snaptext.ui.theme.fieldColors
import com.snaptext.HistoryItem
import com.snaptext.HistoryStore
import com.snaptext.ShareHelper
import com.snaptext.Tool
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Date

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HistoryScreen(
    vm: OcrViewModel,
    items: List<HistoryItem>,
    askLimit: Boolean,
    onReopen: (HistoryItem) -> Unit,
    onClose: () -> Unit,
) {
    var openId by remember { mutableStateOf<Long?>(null) }
    /** The tool that the open record was picked for. */
    var openWith by remember { mutableStateOf<Tool?>(null) }
    var showTools by remember { mutableStateOf(false) }
    // Up here, so the search is still there after looking at a record.
    var query by remember { mutableStateOf("") }
    var chosen by remember { mutableStateOf<String?>(null) }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val current = openId?.let { id -> items.firstOrNull { it.id == id } }
    if (current != null) {
        fun close() { openId = null; openWith = null }
        BackHandler { close() }
        HistoryDetail(
            item = current,
            all = items,
            vm = vm,
            start = openWith,
            onReopen = { onReopen(current) },
            onClose = ::close,
        )
        return
    }
    if (showTools) {
        ToolsScreen(
            items = items,
            onUse = { tool, item ->
                if (tool == Tool.SEND_PC) {
                    scope.launch { vm.sendToPc(withContext(Dispatchers.IO) { item.text }) }
                } else {
                    openWith = tool
                    openId = item.id
                }
            },
            onClose = { showTools = false },
        )
        return
    }
    var comparing by remember { mutableStateOf<List<HistoryItem>>(emptyList()) }
    if (comparing.size == 2) {
        CompareRecords(comparing[0], comparing[1], onClose = { comparing = emptyList() })
        return
    }
    val context = LocalContext.current
    val deleted by vm.deleted.collectAsStateWithLifecycle()
    // Long-press a row to pick several records, then copy, share or delete them together.
    var picked by remember { mutableStateOf(emptySet<Long>()) }
    val picking = picked.isNotEmpty()
    BackHandler { if (picking) picked = emptySet() else onClose() }
    val texts by produceState(emptyMap<Long, String>(), items) {
        value = withContext(Dispatchers.IO) { items.associate { it.id to it.text } }
    }
    fun pickedText() = items.filter { it.id in picked }.mapNotNull { texts[it.id]?.takeIf(String::isNotBlank) }
        .joinToString("\n\n")
    var labelling by remember { mutableStateOf(false) }
    var pendingDeleteIds by remember { mutableStateOf<Set<Long>?>(null) }
    val labels = remember(items) { usedLabels(items) }
    // The last record with the chosen label may have lost it meanwhile.
    val label = chosen?.takeIf { it in labels }
    val shown = items.filter { item ->
        (label == null || label in item.labels) &&
            (query.isBlank() || texts[item.id]?.contains(query.trim(), ignoreCase = true) == true)
    }
    Box(Modifier.fillMaxSize()) {
        ScreenSurface {
            if (picking) {
                val allPicked = shown.isNotEmpty() && shown.all { it.id in picked }
                Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { picked = emptySet() }) { Icon(Icons.Outlined.Close, contentDescription = "선택 취소") }
                    Text("${picked.size}개 선택", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    QuietButton(onClick = {
                        picked = if (allPicked) emptySet() else shown.map { it.id }.toSet()
                    }) { Text(if (allPicked) "해제" else "전체") }
                    IconButton(onClick = {
                        ShareHelper.copyToClipboard(context, pickedText(), "${picked.size}개 기록을 복사했어요.")
                        picked = emptySet()
                    }) { Icon(Icons.Outlined.ContentCopy, contentDescription = "복사") }
                    IconButton(onClick = {
                        ShareHelper.openShareSheet(context, pickedText())
                        picked = emptySet()
                    }) { Icon(Icons.Outlined.Share, contentDescription = "공유") }
                    IconButton(onClick = { labelling = true }) { Icon(Icons.AutoMirrored.Outlined.Label, contentDescription = "이름표") }
                    IconButton(onClick = { pendingDeleteIds = picked }) {
                        Icon(Icons.Outlined.Delete, contentDescription = "삭제")
                    }
                }
            } else {
                ScreenTitle("최근 기록", onBack = onClose) {
                    if (items.isNotEmpty()) {
                        QuietButton(onClick = { pendingDeleteIds = items.map { it.id }.toSet() }) {
                            Text("전체 삭제")
                        }
                    }
                    QuietButton(onClick = { showTools = true }) {
                        Icon(Icons.Outlined.Handyman, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("도구")
                    }
                }
            }
            if (picked.size == 2) {
                SecondaryButton(
                    onClick = { comparing = items.filter { it.id in picked }; picked = emptySet() },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = Space.edge, vertical = 4.dp),
                ) { Text("두 기록에서 바뀐 곳 찾기") }
            }
            if (items.isNotEmpty()) {
                OutlinedTextField(
                    colors = fieldColors(),
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("기록에서 글자 찾기") },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    trailingIcon = if (query.isNotEmpty()) {
                        {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Outlined.Close, contentDescription = "검색어 지우기")
                            }
                        }
                    } else null,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = Space.edge, vertical = 4.dp),
                )
            }
            if (labels.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = Space.edge),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ChoiceChip(selected = label == null, onClick = { chosen = null }, label = { Text("전체") })
                    labels.forEach { name ->
                        ChoiceChip(selected = name == label, onClick = { chosen = if (name == label) null else name }, label = { Text(name) })
                    }
                }
            }
            if (items.isEmpty()) {
                Box(Modifier.fillMaxSize()) {
                    Text("아직 기록이 없어요. 찍으면 사진과 글자가 여기에 함께 저장돼요.", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.align(Alignment.Center).padding(24.dp))
                }
                return@ScreenSurface
            }
            if (items.isNotEmpty() && shown.isEmpty()) {
                Text("\"$query\"이(가) 들어간 기록이 없어요.", modifier = Modifier.padding(24.dp))
            }
            LazyColumn(
                state = list,
                contentPadding = PaddingValues(horizontal = Space.edge, vertical = Space.item),
                verticalArrangement = Arrangement.spacedBy(Space.item),
            ) {
                if (askLimit && !picking && query.isBlank() && items.count { !it.pinned } > HistoryStore.ASK_FROM) {
                    item(key = "limit") { LimitCard(items.count { !it.pinned }, onChoose = vm::setHistoryLimit) }
                }
                items(shown, key = { it.id }) { item ->
                    val isPicked = item.id in picked
                    fun togglePick() {
                        picked = if (isPicked) picked - item.id else picked + item.id
                    }
                    Row(
                        Modifier.fillMaxWidth()
                            .clip(AppShape)
                            .background(MaterialTheme.colorScheme.surface)
                            .border(
                                1.dp,
                                if (isPicked) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outlineVariant,
                                AppShape,
                            )
                            .combinedClickable(
                                onClick = { if (picking) togglePick() else openId = item.id },
                                onLongClick = { togglePick() },
                            )
                            .padding(start = 16.dp, end = 4.dp, top = 16.dp, bottom = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Thumb(item, Modifier.size(64.dp).clip(AppShape))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(formatDate(item.id) + kindLabel(item) + item.labels.joinToString("") { " · $it" }, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(texts[item.id].orEmpty(), style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(onClick = { vm.togglePinHistory(item.id) }) {
                            Icon(
                                if (item.pinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                                contentDescription = if (item.pinned) "고정 해제" else "상단 고정",
                                tint = if (item.pinned) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                    }
                }
            }
        }
        if (deleted > 0) UndoNotice(if (deleted > 1) "기록 ${deleted}개를 지웠어요" else "기록을 지웠어요", onUndo = vm::undoDelete, modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp))
    }
    if (labelling) {
        LabelDialog(
            picked = items.filter { it.id in picked },
            all = items,
            onLabel = { name, on -> vm.labelHistory(picked, name, on) },
            onDismiss = { labelling = false; picked = emptySet() },
        )
    }
    pendingDeleteIds?.let { ids ->
        val isAll = ids.size == items.size && items.isNotEmpty()
        AlertDialog(
            onDismissRequest = { pendingDeleteIds = null },
            title = { Text(if (isAll) "모든 기록 ${ids.size}개를 삭제할까요?" else "기록 ${ids.size}개를 삭제할까요?") },
            text = { Text("사진과 읽은 글, 대화가 함께 지워지며 삭제하면 되돌릴 수 없어요.") },
            confirmButton = {
                PrimaryButton(
                    onClick = {
                        pendingDeleteIds = null
                        vm.deleteHistory(ids)
                        picked = emptySet()
                    },
                ) { Text("삭제") }
            },
            dismissButton = { QuietButton(onClick = { pendingDeleteIds = null }) { Text("취소") } },
        )
    }
}

/** Asked once, when there are many records. Until then nothing is deleted. */
@Composable
private fun LimitCard(count: Int, onChoose: (Int) -> Unit) {
    AppCard {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 16.dp, bottom = 4.dp)) {
            Text("기록이 ${count}개예요", style = MaterialTheme.typography.titleMedium)
            Text(
                "모두 둘까요, 최근 ${HistoryStore.ASK_FROM}개만 두고 오래된 것부터 지울까요? 고정한 기록은 지우지 않아요. 나중에 설정에서 바꿀 수 있어요.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row {
                QuietButton(onClick = { onChoose(0) }) { Text("모두 두기") }
                QuietButton(onClick = { onChoose(HistoryStore.ASK_FROM) }) { Text("오래된 ${count - HistoryStore.ASK_FROM}개 지우기") }
            }
        }
    }
}

@Composable
internal fun Thumb(item: HistoryItem, modifier: Modifier) {
    val bm by produceState<Bitmap?>(null, item) { value = withContext(Dispatchers.IO) { HistoryStore.thumbnail(item.photo) } }
    Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
        bm?.let { Image(it.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
    }
}

internal fun kindLabel(item: HistoryItem) = when {
    item.photos.size > 1 -> " · 사진 ${item.photos.size}장"
    item.pages > 1 -> " · PDF ${item.pages}쪽"
    item.handwriting -> " · 손글씨"
    else -> ""
}

@Composable
internal fun formatDate(id: Long): String {
    val context = LocalContext.current
    val d = Date(id)
    return DateFormat.getMediumDateFormat(context).format(d) + " " + DateFormat.getTimeFormat(context).format(d)
}
