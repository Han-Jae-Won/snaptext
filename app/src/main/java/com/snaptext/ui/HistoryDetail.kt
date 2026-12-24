package com.snaptext.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material.icons.outlined.Sell
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material.icons.outlined.Tag
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.snaptext.HashTags
import com.snaptext.HistoryItem
import com.snaptext.HistoryStore
import com.snaptext.PdfSourcePage
import com.snaptext.ShareHelper
import com.snaptext.ocr.joinLinesAsTable
import com.snaptext.ui.theme.AppShape
import com.snaptext.ui.theme.ButtonLabel
import com.snaptext.ui.theme.OnCamera
import com.snaptext.ui.theme.PrimaryButton
import com.snaptext.ui.theme.QuietButton
import com.snaptext.ui.theme.QuietMenu
import com.snaptext.ui.theme.ReadingText
import com.snaptext.ui.theme.ScreenSurface
import com.snaptext.ui.theme.SecondaryButton
import com.snaptext.ui.theme.Space
import com.snaptext.ui.theme.fieldColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Tools that open over a record. */
private enum class HistoryTool { TRANSLATE, NOUNS, AMOUNTS, SAVE, REDACT, PHOTO_TRANSLATION, LABELS }

/** One record: its photo and text, with the same tools as right after taking the photo. */
@Composable
internal fun HistoryDetail(
    item: HistoryItem,
    all: List<HistoryItem>,
    vm: OcrViewModel,
    onReopen: () -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var text by remember(item.id) { mutableStateOf("") }
    var edited by remember(item.id) { mutableStateOf(false) }
    LaunchedEffect(item.id) { text = withContext(Dispatchers.IO) { item.text } }
    fun keep(typed: String) = vm.updateHistoryText(item.id, typed)
    KeepEdits(text, edited, ::keep)
    /** Shows a text made by the app; what was typed before is kept first. */
    fun show(next: String) {
        if (edited && text.isNotBlank()) keep(text)
        edited = false
        text = next
    }

    val photos = item.photos.ifEmpty { listOf(item.photo) }
    val pager = rememberPagerState { photos.size }
    val photoFile = photos[pager.currentPage.coerceIn(photos.indices)]
    // The page in view, large enough for the tools that work on the photo.
    val photo by produceState<Bitmap?>(null, photoFile) {
        value = null
        value = withContext(Dispatchers.IO) { HistoryStore.thumbnail(photoFile, maxSide = 1600) }
    }
    var tool by remember { mutableStateOf<HistoryTool?>(null) }
    var extra by remember { mutableStateOf<Extra?>(null) }
    var pages by remember { mutableStateOf<List<PdfSourcePage>?>(null) }
    var showMenu by remember { mutableStateOf(false) }
    var chatOpen by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    val chat = rememberChatSession(item.id)
    val speaker = rememberSpeaker()

    fun work(failed: String, block: suspend () -> Unit) {
        if (working) return
        working = true
        scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                toast(context, failed)
            } finally {
                working = false
            }
        }
    }
    val savePhoto = rememberGallerySave {
        work("사진 저장에 실패했어요.") {
            val ok = withContext(Dispatchers.IO) { HistoryStore.saveToGallery(context, photoFile) }
            toast(context, if (ok) "갤러리에 사진을 저장했어요." else "사진 저장에 실패했어요.")
        }
    }
    fun copyTable(from: Bitmap) = work("표로 만들지 못했어요.") {
        toast(context, "사진에서 칸을 찾는 중…")
        val table = joinLinesAsTable(vm.readPieces(from, item.handwriting).map { it.box to it.text })
        if (table.isBlank()) toast(context, "사진에서 글자를 찾지 못했어요.")
        else ShareHelper.copyToClipboard(context, table, "표로 복사했어요. 엑셀이나 시트에 붙여 넣으세요.")
    }

    ScreenSurface(Modifier.imePadding().then(if (chatOpen) Modifier.aboveChat() else Modifier)) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "뒤로") }
            Text(
                formatDate(item.id) + kindLabel(item),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            IconButton(onClick = { tool = HistoryTool.LABELS }) {
                Icon(
                    Icons.AutoMirrored.Outlined.Label,
                    contentDescription = "이름표",
                    tint = if (item.labels.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                )
            }
            IconButton(onClick = { vm.togglePinHistory(item.id) }) {
                Icon(
                    if (item.pinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                    contentDescription = if (item.pinned) "고정 해제" else "상단 고정",
                    tint = if (item.pinned) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            QuietButton(onClick = { vm.deleteHistory(setOf(item.id)); onClose() }) { Text("삭제") }
        }
        Box(
            Modifier.fillMaxWidth().weight(0.5f).padding(horizontal = Space.edge)
                .clip(AppShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        ) {
            HorizontalPager(pager, Modifier.fillMaxSize()) { i ->
                val shown by produceState<Bitmap?>(null, photos[i]) {
                    value = withContext(Dispatchers.IO) { HistoryStore.thumbnail(photos[i], maxSide = 800) }
                }
                shown?.let { Image(it.asImageBitmap(), contentDescription = "저장된 사진", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) }
            }
            if (photos.size > 1) {
                Text(
                    "${pager.currentPage + 1} / ${photos.size}",
                    color = OnCamera.ink,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(8.dp).background(OnCamera.shade, AppShape).padding(horizontal = 12.dp, vertical = 4.dp),
                )
            }
        }
        Column(Modifier.weight(1f).padding(horizontal = Space.edge, vertical = 8.dp)) {
            // While chatting, the space above the panel is for the photo and the text only.
            if (chatOpen) {
                ChatSourceText(text)
                return@Column
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    item.labels.joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                // Only the first page of a PDF is kept, and pages read together share one text: reading one again would lose the others.
                if (item.pages == 1) QuietButton(onClick = onReopen) { Text("다시 읽기") }
                Box {
                    IconButton(onClick = { showMenu = true }) { Icon(Icons.Outlined.MoreHoriz, contentDescription = "더 보기") }
                    QuietMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                        @Composable
                        fun Entry(icon: ImageVector, label: String, enabled: Boolean = true, onClick: () -> Unit) = DropdownMenuItem(
                            text = { Text(label) },
                            enabled = enabled,
                            leadingIcon = { Icon(icon, contentDescription = null) },
                            onClick = { showMenu = false; onClick() },
                        )
                        val hasText = text.isNotBlank()
                        val ready = photo != null && !working
                        Entry(Icons.Outlined.TableChart, "표로 복사 (엑셀용)", ready) { photo?.let(::copyTable) }
                        Entry(Icons.Outlined.Tag, "# 태그만 뽑기", hasText) {
                            val tags = HashTags.join(text)
                            if (tags.isEmpty()) toast(context, "# 태그를 찾지 못했어요.") else show(tags)
                        }
                        Entry(Icons.Outlined.Translate, "번역", hasText) { tool = HistoryTool.TRANSLATE }
                        PhotoToolItems(
                            enabled = ready,
                            onTranslate = { showMenu = false; tool = HistoryTool.PHOTO_TRANSLATION },
                            onRedact = { showMenu = false; tool = HistoryTool.REDACT },
                        )
                        Entry(
                            if (speaker.speaking) Icons.Outlined.Stop else Icons.AutoMirrored.Outlined.VolumeUp,
                            if (speaker.speaking) "읽기 멈춤" else "소리로 읽기",
                            hasText,
                        ) { speaker.toggle(text) }
                        Entry(Icons.Outlined.Sell, "명사만 뽑기", hasText) { tool = HistoryTool.NOUNS }
                        Entry(Icons.Outlined.Calculate, "금액 계산", hasText) { tool = HistoryTool.AMOUNTS }
                        Entry(Icons.Outlined.SaveAlt, "파일로 저장", hasText && !working) {
                            work(SAVE_FAILED) {
                                pages = vm.historyPages(item)
                                tool = HistoryTool.SAVE
                            }
                        }
                        Entry(Icons.Outlined.Image, "사진 저장", !working, savePhoto)
                        Entry(Icons.Outlined.CollectionsBookmark, "활용하기", ready) { extra = Extra.CHOOSE }
                    }
                }
            }
            OutlinedTextField(
                colors = fieldColors(),
                value = text,
                onValueChange = { if (it != text) edited = true; text = it },
                modifier = Modifier.fillMaxWidth().weight(1f),
                textStyle = ReadingText,
            )
            SmartActionChips(text)
            Spacer(Modifier.height(8.dp))
            val canUse = text.isNotBlank()
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton(onClick = { ShareHelper.copyToClipboard(context, text) }, enabled = canUse, modifier = Modifier.weight(1f)) { ButtonLabel("복사") }
                SecondaryButton(onClick = { ShareHelper.openShareSheet(context, text) }, enabled = canUse, modifier = Modifier.weight(1f)) { ButtonLabel("공유") }
                SecondaryButton(onClick = { vm.sendToPc(text) }, enabled = canUse, modifier = Modifier.weight(1f)) { ButtonLabel("PC로") }
                IconButton(onClick = { chatOpen = true }, enabled = canUse) {
                    Icon(Icons.Outlined.ChatBubbleOutline, contentDescription = "챗봇에게 물어보기")
                }
            }
        }
    }

    if (chatOpen) {
        ChatPanel(session = chat, text = text, layoutTable = { text }, onApply = ::show, onClose = { chatOpen = false })
    }
    val close = { tool = null }
    when (tool) {
        HistoryTool.TRANSLATE -> TranslateDialog(sourceText = text, onApply = ::show, onDismiss = close)
        HistoryTool.NOUNS -> NounsDialog(text = text, onApply = ::show, onDismiss = close)
        HistoryTool.AMOUNTS -> AmountDialog(text = text, onDismiss = close)
        HistoryTool.SAVE -> pages?.let { list ->
            SaveDialog(
                pages = list,
                editedText = text,
                textEdited = text != list.joinToString("\n\n") { it.text },
                initialMode = if (list.any { it.photoFile != null }) com.snaptext.PdfContentMode.PHOTO_AND_TEXT else null,
                onDismiss = close,
            )
        }
        HistoryTool.REDACT -> photo?.let { RedactScreen(it, text, readPieces = { vm.readPieces(it, item.handwriting) }, onClose = close) }
        HistoryTool.PHOTO_TRANSLATION -> photo?.let { PhotoTranslateScreen(it, readPieces = { vm.readPieces(it, item.handwriting) }, onClose = close) }
        HistoryTool.LABELS -> LabelDialog(listOf(item), all, onLabel = { label, on -> vm.labelHistory(setOf(item.id), label, on) }, onDismiss = close)
        null -> Unit
    }
    val open = extra
    val shot = photo
    if (open != null && shot != null) {
        ExtraTools(
            open = open,
            onOpen = { extra = it },
            photo = shot,
            text = text,
            historyId = item.id,
            frame = null,
            onReadBoard = { vm.readBoard(shot, null, vm.settings.value.language) },
            onApply = ::show,
        )
    }
}
