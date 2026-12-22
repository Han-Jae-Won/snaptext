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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).statusBarsPadding().navigationBarsPadding()) {
        if (picking) {
            val allPicked = shown.isNotEmpty() && shown.all { it.id in picked }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { picked = emptySet() }) { Icon(Icons.Filled.Close, contentDescription = "선택 취소") }
                Text("${picked.size}개 선택", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                TextButton(onClick = {
                    picked = if (allPicked) emptySet() else shown.map { it.id }.toSet()
                }) { Text(if (allPicked) "해제" else "전체") }
                IconButton(onClick = {
                    ShareHelper.copyToClipboard(context, pickedText(), "${picked.size}개 기록을 복사했어요.")
                    picked = emptySet()
                }) { Icon(Icons.Filled.ContentCopy, contentDescription = "복사") }
                IconButton(onClick = {
                    ShareHelper.openShareSheet(context, pickedText())
                    picked = emptySet()
                }) { Icon(Icons.Filled.Share, contentDescription = "공유") }
                IconButton(onClick = {
                    picked.forEach(vm::deleteHistory)
                    Toast.makeText(context, "${picked.size}개 기록을 지웠어요.", Toast.LENGTH_SHORT).show()
                    picked = emptySet()
                }) { Icon(Icons.Filled.Delete, contentDescription = "삭제", tint = MaterialTheme.colorScheme.error) }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "뒤로") }
                Text("최근 기록", style = MaterialTheme.typography.titleLarge)
            }
        }
        if (items.isNotEmpty()) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("기록에서 글자 찾기") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = if (query.isNotEmpty()) {
                    {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Filled.Close, contentDescription = "검색어 지우기")
                        }
                    }
                } else null,
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        if (items.isEmpty()) {
            Box(Modifier.fillMaxSize()) {
                Text("아직 기록이 없어요. 찍으면 사진과 글자가 여기에 함께 저장돼요.", modifier = Modifier.align(Alignment.Center).padding(24.dp))
            }
            return@Column
        }
        if (items.isNotEmpty() && shown.isEmpty()) {
            Text("\"$query\"이(가) 들어간 기록이 없어요.", modifier = Modifier.padding(24.dp))
        }
        LazyColumn {
            items(shown, key = { it.id }) { item ->
                val isPicked = item.id in picked
                fun togglePick() {
                    picked = if (isPicked) picked - item.id else picked + item.id
                }
                Row(
                    Modifier.fillMaxWidth()
                        .background(if (isPicked) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                        .combinedClickable(
                            onClick = { if (picking) togglePick() else openId = item.id },
                            onLongClick = { togglePick() },
                        )
                        .padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Thumb(item, Modifier.size(64.dp).clip(RoundedCornerShape(8.dp)))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(formatDate(item.id), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(texts[item.id].orEmpty(), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(onClick = { vm.togglePinHistory(item.id) }) {
                        Icon(
                            if (item.pinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                            contentDescription = if (item.pinned) "고정 해제" else "상단 고정",
                            tint = if (item.pinned) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                            },
                        )
                    }
                }
                HorizontalDivider()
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
    val settings by vm.settings.collectAsStateWithLifecycle()
    var saving by remember { mutableStateOf(false) }
    var showSummary by remember { mutableStateOf(false) }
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
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).statusBarsPadding().navigationBarsPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "뒤로") }
            Text(formatDate(item.id), modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            IconButton(
                onClick = { showSummary = true },
                enabled = text.isNotBlank(),
            ) {
                Icon(
                    Icons.Filled.AutoAwesome,
                    contentDescription = "AI 요약",
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
            IconButton(onClick = { vm.togglePinHistory(item.id) }) {
                Icon(
                    if (item.pinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                    contentDescription = if (item.pinned) "고정 해제" else "상단 고정",
                    tint = if (item.pinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = onReopen) { Text("다시 읽기") }
            TextButton(onClick = { vm.deleteHistory(item.id); onClose() }) { Text("삭제", color = MaterialTheme.colorScheme.error) }
        }
        Box(Modifier.fillMaxWidth().weight(1f).background(Color.Black)) {
            photo?.let { Image(it.asImageBitmap(), contentDescription = "저장된 사진", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) }
        }
        Column(Modifier.padding(16.dp)) {
            OutlinedTextField(value = text, onValueChange = { text = it }, modifier = Modifier.fillMaxWidth().height(150.dp))
            SmartActionChips(text)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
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
                Button(onClick = { vm.updateHistoryText(item.id, text); ShareHelper.copyToClipboard(context, text) }, modifier = Modifier.weight(1f)) { Text("복사") }
                Button(onClick = { vm.updateHistoryText(item.id, text); ShareHelper.openShareSheet(context, text) }, modifier = Modifier.weight(1f)) { Text("공유") }
            }
        }
    }

    if (showSummary) {
        AiSummaryDialog(
            sourceText = text,
            apiKey = settings.geminiApiKey,
            onApply = { summary ->
                text = summary
                vm.updateHistoryText(item.id, summary)
            },
            onDismiss = { showSummary = false },
        )
    }
}

@Composable
private fun Thumb(item: HistoryItem, modifier: Modifier) {
    val bm by produceState<Bitmap?>(null, item) { value = withContext(Dispatchers.IO) { HistoryStore.thumbnail(item.photo) } }
    Box(modifier.background(Color.DarkGray)) {
        bm?.let { Image(it.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
    }
}

@Composable
private fun formatDate(id: Long): String {
    val context = LocalContext.current
    val d = Date(id)
    return DateFormat.getMediumDateFormat(context).format(d) + " " + DateFormat.getTimeFormat(context).format(d)
}
