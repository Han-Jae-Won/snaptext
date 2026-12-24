package com.snaptext.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import android.text.format.DateFormat
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.core.content.ContextCompat
import com.snaptext.ui.theme.AppCard
import com.snaptext.ui.theme.AppShape
import com.snaptext.ui.theme.ButtonLabel
import com.snaptext.ui.theme.PrimaryButton
import com.snaptext.ui.theme.QuietButton
import com.snaptext.ui.theme.ReadingText
import com.snaptext.ui.theme.ScreenSurface
import com.snaptext.ui.theme.ScreenTitle
import com.snaptext.ui.theme.SecondaryButton
import com.snaptext.ui.theme.Space
import com.snaptext.ui.theme.fieldColors
import com.snaptext.HistoryItem
import com.snaptext.HistoryStore
import com.snaptext.ShareHelper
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
    val current = openId?.let { id -> items.firstOrNull { it.id == id } }
    if (current != null) {
        BackHandler { openId = null }
        HistoryDetail(
            item = current,
            vm = vm,
            onReopen = { onReopen(current) },
            onClose = { openId = null },
        )
        return
    }
    var showCollection by remember { mutableStateOf(false) }
    if (showCollection) {
        CollectionScreen(onClose = { showCollection = false })
        return
    }
    val context = LocalContext.current
    // Long-press a row to pick several records, then copy, share or delete them together.
    var picked by remember { mutableStateOf(emptySet<Long>()) }
    val picking = picked.isNotEmpty()
    BackHandler { if (picking) picked = emptySet() else onClose() }
    val texts by produceState(emptyMap<Long, String>(), items) {
        value = withContext(Dispatchers.IO) { items.associate { it.id to it.text } }
    }
    fun pickedText() = items.filter { it.id in picked }.mapNotNull { texts[it.id]?.takeIf(String::isNotBlank) }
        .joinToString("\n\n")
    var query by remember { mutableStateOf("") }
    val shown = if (query.isBlank()) items else items.filter { texts[it.id]?.contains(query.trim(), ignoreCase = true) == true }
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
                IconButton(onClick = {
                    picked.forEach(vm::deleteHistory)
                    Toast.makeText(context, "${picked.size}개 기록을 지웠어요.", Toast.LENGTH_SHORT).show()
                    picked = emptySet()
                }) { Icon(Icons.Outlined.Delete, contentDescription = "삭제") }
            }
        } else {
            ScreenTitle("최근 기록", onBack = onClose) {
                QuietButton(onClick = { showCollection = true }) { Text("모음") }
            }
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
                        Text(formatDate(item.id) + kindLabel(item), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
private fun HistoryDetail(
    item: HistoryItem,
    vm: OcrViewModel,
    onReopen: () -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    var text by remember(item.id) { mutableStateOf("") }
    LaunchedEffect(item.id) { text = withContext(Dispatchers.IO) { item.text } }
    val photo by produceState<Bitmap?>(null, item.id) {
        value = withContext(Dispatchers.IO) { HistoryStore.thumbnail(item.photo, maxSide = 1600) }
    }
    fun savePhoto() {
        if (saving) return
        saving = true
        scope.launch {
            val ok = withContext(Dispatchers.IO) { HistoryStore.saveToGallery(context, item.photo) }
            saving = false
            Toast.makeText(context, if (ok) "갤러리에 사진을 저장했어요." else "사진 저장에 실패했어요.", Toast.LENGTH_SHORT).show()
        }
    }
    val storagePermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            savePhoto()
        } else {
            Toast.makeText(context, "사진을 저장하려면 저장소 권한이 필요해요.", Toast.LENGTH_SHORT).show()
        }
    }
    ScreenSurface(Modifier.imePadding()) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "뒤로") }
            Text(
                formatDate(item.id) + kindLabel(item),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            IconButton(onClick = { vm.togglePinHistory(item.id) }) {
                Icon(
                    if (item.pinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                    contentDescription = if (item.pinned) "고정 해제" else "상단 고정",
                    tint = if (item.pinned) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            QuietButton(onClick = { vm.deleteHistory(item.id); onClose() }) { Text("삭제") }
        }
        Box(
            Modifier.fillMaxWidth().weight(0.5f).padding(horizontal = Space.edge)
                .clip(AppShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        ) {
            photo?.let { Image(it.asImageBitmap(), contentDescription = "저장된 사진", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) }
        }
        Column(Modifier.weight(1f).padding(horizontal = Space.edge, vertical = 12.dp)) {
            OutlinedTextField(colors = fieldColors(), value = text, onValueChange = { text = it }, modifier = Modifier.fillMaxWidth().weight(1f), textStyle = ReadingText)
            SmartActionChips(text)
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton(
                    onClick = { vm.updateHistoryText(item.id, text); ShareHelper.copyToClipboard(context, text) },
                    modifier = Modifier.weight(1f),
                ) { ButtonLabel("복사") }
                SecondaryButton(
                    onClick = { vm.updateHistoryText(item.id, text); ShareHelper.openShareSheet(context, text) },
                    modifier = Modifier.weight(1f),
                ) { ButtonLabel("공유") }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                // Only the first page of a PDF is kept, so reading it again would lose the other pages.
                if (item.pages == 1) {
                    QuietButton(onClick = onReopen, modifier = Modifier.weight(1f)) { Text("다시 읽기") }
                }
                QuietButton(
                    onClick = {
                        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
                            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
                        ) {
                            storagePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                        } else {
                            savePhoto()
                        }
                    },
                    enabled = !saving,
                    modifier = Modifier.weight(1f),
                ) { Text("사진 저장") }
            }
        }
    }
}

@Composable
private fun Thumb(item: HistoryItem, modifier: Modifier) {
    val bm by produceState<Bitmap?>(null, item) { value = withContext(Dispatchers.IO) { HistoryStore.thumbnail(item.photo) } }
    Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
        bm?.let { Image(it.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
    }
}

private fun kindLabel(item: HistoryItem) = when {
    item.pages > 1 -> " · PDF ${item.pages}쪽"
    item.handwriting -> " · 손글씨"
    else -> ""
}

@Composable
private fun formatDate(id: Long): String {
    val context = LocalContext.current
    val d = Date(id)
    return DateFormat.getMediumDateFormat(context).format(d) + " " + DateFormat.getTimeFormat(context).format(d)
}
