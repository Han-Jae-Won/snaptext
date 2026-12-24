package com.snaptext.ui

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloseFullscreen
import androidx.compose.material.icons.outlined.Crop
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.CropFree
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material.icons.outlined.Sell
import androidx.compose.material.icons.outlined.Tag
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.GTranslate
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.WrapText
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.snaptext.ui.theme.AppCard
import com.snaptext.ui.theme.AppShape
import com.snaptext.ui.theme.ButtonLabel
import com.snaptext.ui.theme.ChoiceChip
import com.snaptext.ui.theme.OnCamera
import com.snaptext.ui.theme.PrimaryButton
import com.snaptext.ui.theme.Progress
import com.snaptext.ui.theme.QuietButton
import com.snaptext.ui.theme.QuietMenu
import com.snaptext.ui.theme.ReadingText
import com.snaptext.ui.theme.ScreenSurface
import com.snaptext.ui.theme.ScreenTitle
import com.snaptext.ui.theme.SecondaryButton
import com.snaptext.ui.theme.Space
import com.snaptext.ui.theme.appTween
import com.snaptext.ui.theme.fieldColors
import com.snaptext.ui.theme.quietRadioColors
import com.snaptext.CreateLocalDocument
import com.snaptext.HandwritingModel
import com.snaptext.HashTags
import com.snaptext.HistoryStore
import com.snaptext.LocalDocuments
import com.snaptext.PdfContentMode
import com.snaptext.PdfExporter
import com.snaptext.PdfScanText
import com.snaptext.PdfSourcePage
import com.snaptext.ShareHelper
import com.snaptext.ocr.HandwritingChoice
import com.snaptext.ocr.OcrLanguage
import com.snaptext.ocr.Pt
import com.snaptext.ocr.ReadMode
import com.snaptext.ocr.joinLines
import com.snaptext.ocr.joinLinesAsTable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min

/**
 * Shows the photo with the detected lines. Tap a line to toggle it, or drag a box over the
 * photo to keep only the lines inside it. The text below follows the selection and can be edited.
 */
@Composable
fun ResultScreen(
    s: OcrUiState.Done,
    initialMergeParagraphs: Boolean,
    onRetake: () -> Unit,
    onReRecognize: (language: OcrLanguage, tagsOnly: Boolean, mode: ReadMode) -> Unit,
    onUseOriginal: () -> Unit = {},
    handwritingModel: HandwritingModel.State = HandwritingModel.State.Missing,
    onDownloadHandwriting: () -> Unit = {},
    onCancelHandwritingDownload: () -> Unit = {},
    handwritingOfferClosed: Boolean = false,
    onCloseHandwritingOffer: () -> Unit = {},
    onTextUsed: (String) -> Unit,
    onAwaitHistorySave: suspend () -> Unit = {},
    onSendToPc: (String) -> Unit = {},
    returnAfterSend: Boolean = false,
    onReadBoard: suspend (Rect?) -> BoardReading = { BoardReading("") },
) {
    val context = LocalContext.current
    val r = s.result
    val initialTagsOnly = s.tagsOnly
    val pieces = r.pieces
    var mergeParagraphs by remember(r) { mutableStateOf(initialMergeParagraphs) }
    var selected by remember(r) { mutableStateOf(pieces.indices.toSet()) }
    // "# 태그만": the text below holds only the hashtags of the selected lines.
    var tagsOnly by remember(r) { mutableStateOf(initialTagsOnly) }
    val initialText = remember(r) { if (initialTagsOnly) HashTags.join(r.text) else r.text }
    var text by remember(r) { mutableStateOf(initialText) }
    /** [text] was typed in since it last came from the photo. */
    var edited by remember(r) { mutableStateOf(false) }
    /** Typed text has already replaced the text in history. */
    var keptEdit by remember(r) { mutableStateOf(false) }
    // "부분 선택": an adjustable frame in image pixels; only the lines inside it are kept.
    var crop by remember(r) { mutableStateOf<Rect?>(null) }
    var cropHandle by remember { mutableStateOf(CropHandle.NONE) }
    var viewSize by remember { mutableStateOf(IntSize.Zero) }
    // Handwriting that could not really be read: the guess is shown only when asked for.
    val hardToRead = remember(r) { HandwritingChoice.isHardToRead(r) }
    var showGuess by remember(r) { mutableStateOf(false) }
    var photoLarge by remember { mutableStateOf(false) }
    var showSaveDialog by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var showTranslate by remember { mutableStateOf(false) }
    var showAmounts by remember { mutableStateOf(false) }
    var showNouns by remember { mutableStateOf(false) }
    var showRedact by remember { mutableStateOf(false) }
    var showPhotoTranslation by remember { mutableStateOf(false) }
    var extra by remember { mutableStateOf<Extra?>(null) }
    var chatOpen by remember { mutableStateOf(false) }
    val chat = rememberChatSession(s.historyId)
    val speaker = rememberSpeaker()
    val image = remember(s.photo) { s.photo.asImageBitmap() }
    val accent = MaterialTheme.colorScheme.primary

    // History keeps the whole text of the photo, so a tag list never replaces it.
    fun textUsed(used: String) { if (!tagsOnly) onTextUsed(used) }
    fun keepEdit(typed: String) {
        if (tagsOnly) return
        keptEdit = true
        onTextUsed(typed)
    }
    KeepEdits(text, edited, ::keepEdit)
    /** Shows a text made by the app. What was typed before is kept in history first. */
    fun show(next: String) {
        if (edited && text.isNotBlank()) keepEdit(text)
        edited = false
        text = next
    }

    fun recompute(nextSelected: Set<Int>, nextMerge: Boolean) {
        selected = nextSelected
        mergeParagraphs = nextMerge
        val full = joinLines(
            pieces.filterIndexed { i, _ -> i in nextSelected }.map { it.box to it.text },
            mergeParagraphs = nextMerge,
        ).trim()
        show(if (tagsOnly) HashTags.join(full) else full)
    }
    fun showTags(on: Boolean) {
        // The first time, the photo is read again more carefully: a plain reading often misses a #.
        // Handwriting has no such second look; its tags come straight from the text.
        if (on && !s.tagsOnly && !r.handwriting) {
            onReRecognize(s.language, true, ReadMode.PRINT)
            return
        }
        if (edited && text.isNotBlank()) keepEdit(text)
        edited = false
        tagsOnly = on
        recompute(selected, mergeParagraphs)
    }

    val allSelected = pieces.isNotEmpty() && selected.size == pieces.size
    val canReset = text != initialText || !allSelected || tagsOnly != initialTagsOnly || mergeParagraphs != initialMergeParagraphs
    val nextLang = if (s.language == OcrLanguage.KOREAN) OcrLanguage.ENGLISH else OcrLanguage.KOREAN
    val nextLangLabel = if (nextLang == OcrLanguage.ENGLISH) "영문으로 다시 읽기" else "한글+영문 다시 읽기"

    // Image -> view mapping for ContentScale.Fit
    val scale = if (viewSize.width == 0 || viewSize.height == 0 || r.imageWidth == 0 || r.imageHeight == 0) {
        1f
    } else {
        min(viewSize.width.toFloat() / r.imageWidth, viewSize.height.toFloat() / r.imageHeight)
    }
    val offX = (viewSize.width - r.imageWidth * scale) / 2
    val offY = (viewSize.height - r.imageHeight * scale) / 2
    fun toView(p: Pt) = Offset(offX + p.x * scale, offY + p.y * scale)
    fun centerInImage(i: Int): Offset {
        val c = pieces[i].box.corners
        return Offset(c.sumOf { it.x.toDouble() }.toFloat() / 4, c.sumOf { it.y.toDouble() }.toFloat() / 4)
    }
    fun applyCrop(rect: Rect) {
        crop = rect
        recompute(pieces.indices.filter { rect.contains(centerInImage(it)) }.toSet(), mergeParagraphs)
    }
    fun startCrop() {
        val w = r.imageWidth.toFloat()
        val h = r.imageHeight.toFloat()
        val start = if (pieces.isEmpty()) {
            Rect(w * 0.2f, h * 0.2f, w * 0.8f, h * 0.8f)
        } else {
            val cs = pieces.flatMap { it.box.corners }
            val pad = min(w, h) * 0.03f
            Rect(
                max(0f, cs.minOf { it.x } - pad), max(0f, cs.minOf { it.y } - pad),
                min(w, cs.maxOf { it.x } + pad), min(h, cs.maxOf { it.y } + pad),
            )
        }
        applyCrop(start)
    }
    fun stopCrop() {
        crop = null
        recompute(pieces.indices.toSet(), mergeParagraphs)
    }

    fun hit(p: Offset): Int? = pieces.indices.firstOrNull { i ->
        val c = pieces[i].box.corners.map(::toView)
        Rect(c.minOf { it.x }, c.minOf { it.y }, c.maxOf { it.x }, c.maxOf { it.y }).inflate(6f).contains(p)
    }

    // The photo stays small so the text has the room; it grows while a part of it is being picked.
    val photoWeight by animateFloatAsState(if (photoLarge || crop != null) 1.1f else 0.5f, appTween(), label = "photo")
    ScreenSurface(Modifier.imePadding().then(if (chatOpen) Modifier.aboveChat() else Modifier)) {
        Box(
            Modifier.fillMaxWidth().weight(photoWeight)
                .padding(start = Space.edge, end = Space.edge, top = 8.dp)
                .clip(AppShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .onSizeChanged { viewSize = it }
                .pointerInput(r, viewSize) {
                    detectTapGestures { p ->
                        hit(p)?.let { i ->
                            recompute(if (i in selected) selected - i else selected + i, mergeParagraphs)
                        }
                    }
                }
                .pointerInput(r, viewSize) {
                    // Drag a corner or an edge of the frame to resize it, or the middle to move it.
                    detectDragGestures(
                        onDragStart = { p ->
                            val c = crop
                            cropHandle = if (c == null) {
                                CropHandle.NONE
                            } else {
                                pickHandle(
                                    Rect(toView(Pt(c.left, c.top)), toView(Pt(c.right, c.bottom))),
                                    p,
                                    28.dp.toPx(),
                                )
                            }
                        },
                        onDrag = { change, amount ->
                            val c = crop
                            if (c != null && cropHandle != CropHandle.NONE && scale > 0f) {
                                change.consume()
                                applyCrop(
                                    dragCrop(
                                        c, cropHandle, amount.x / scale, amount.y / scale,
                                        r.imageWidth.toFloat(), r.imageHeight.toFloat(), 56.dp.toPx() / scale,
                                    ),
                                )
                            }
                        },
                        onDragEnd = { cropHandle = CropHandle.NONE },
                        onDragCancel = { cropHandle = CropHandle.NONE },
                    )
                },
        ) {
            Image(image, contentDescription = "촬영한 사진", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
            Canvas(Modifier.fillMaxSize()) {
                pieces.forEachIndexed { i, piece ->
                    val c = piece.box.corners.map(::toView)
                    val path = Path().apply {
                        moveTo(c[0].x, c[0].y); c.drop(1).forEach { lineTo(it.x, it.y) }; close()
                    }
                    if (i in selected) {
                        drawPath(path, accent.copy(alpha = 0.25f))
                        drawPath(path, accent, style = Stroke(1.5.dp.toPx()))
                    } else {
                        drawPath(path, Color(0x99FFFFFF), style = Stroke(1.dp.toPx()))
                    }
                }
                crop?.let { c ->
                    val tl = toView(Pt(c.left, c.top))
                    val br = toView(Pt(c.right, c.bottom))
                    drawCropFrame(tl, br)
                }
            }
            if (crop == null) {
                IconButton(
                    onClick = { photoLarge = !photoLarge },
                    modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp).size(40.dp).background(OnCamera.shade, AppShape),
                ) {
                    Icon(
                        if (photoLarge) Icons.Outlined.CloseFullscreen else Icons.Outlined.OpenInFull,
                        contentDescription = if (photoLarge) "사진 작게" else "사진 크게",
                        tint = OnCamera.ink,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            if (s.reRecognizing) {
                Box(Modifier.fillMaxSize().background(OnCamera.shade), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Progress(size = 32.dp, color = OnCamera.ink)
                        if (s.readingHandwriting) {
                            Spacer(Modifier.height(12.dp))
                            Text("손글씨로 다시 읽는 중…", color = OnCamera.ink, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }

        Column(Modifier.fillMaxWidth().weight(1f).padding(horizontal = Space.edge, vertical = 8.dp)) {
            // While chatting, the space above the panel is for the photo and the text only.
            if (chatOpen) {
                ChatSourceText(text)
                return@Column
            }
            if (r.blurry) {
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 4.dp)
                        .background(MaterialTheme.colorScheme.errorContainer, AppShape)
                        .padding(start = 12.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Outlined.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "사진이 흔들렸어요. 다시 찍으면 더 정확해요.",
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    QuietButton(onClick = onRetake) { Text("다시 찍기") }
                }
            }
            s.wantsHandwriting?.let { mode ->
                if (mode == ReadMode.HANDWRITING || !handwritingOfferClosed) {
                    HandwritingOffer(
                        model = handwritingModel,
                        // Edits made while waiting are not thrown away: then the user starts the re-read.
                        autoContinue = text == initialText && !s.reRecognizing,
                        onDownload = onDownloadHandwriting,
                        onCancel = onCancelHandwritingDownload,
                        onRead = { onReRecognize(s.language, tagsOnly, mode) },
                        onClose = if (mode == ReadMode.AUTO) onCloseHandwritingOffer else null,
                    )
                }
            }
            if (r.handwriting) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Outlined.Draw,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "손글씨로 읽음",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    QuietButton(
                        onClick = { onReRecognize(s.language, tagsOnly, ReadMode.PRINT) },
                        enabled = !s.reRecognizing,
                    ) { Text("인쇄로 다시 읽기") }
                }
            }
            // Only the paragraph toggle (or "# 태그만" while it is on) stays visible; everything else lives in the "⋯" menu.
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (pieces.isNotEmpty() && tagsOnly) {
                    ChoiceChip(
                        selected = true,
                        onClick = { showTags(false) },
                        label = { Text("# 태그만") },
                        trailingIcon = { Icon(Icons.Outlined.Close, contentDescription = "전체 글 보기", modifier = Modifier.size(16.dp)) },
                    )
                } else if (pieces.isNotEmpty()) {
                    ChoiceChip(
                        selected = mergeParagraphs,
                        onClick = { recompute(selected, !mergeParagraphs) },
                        label = { Text(if (mergeParagraphs) "문단 합치기" else "원문 줄바꿈") },
                        leadingIcon = { Icon(Icons.Outlined.WrapText, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    )
                }
                if (pieces.isNotEmpty()) {
                    Spacer(Modifier.width(8.dp))
                    ChoiceChip(
                        selected = crop != null,
                        onClick = { if (crop == null) startCrop() else stopCrop() },
                        label = { Text("부분 선택") },
                        leadingIcon = { Icon(Icons.Outlined.Crop, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    )
                }
                Spacer(Modifier.weight(1f))
                Box {
                    IconButton(onClick = { showMenu = true }) {
                        Icon(Icons.Outlined.MoreHoriz, contentDescription = "더 보기")
                    }
                    QuietMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                        DropdownMenuItem(
                            text = { Text(nextLangLabel) },
                            enabled = !s.reRecognizing,
                            leadingIcon = { Icon(Icons.Outlined.Language, contentDescription = null) },
                            onClick = { showMenu = false; onReRecognize(nextLang, tagsOnly, ReadMode.PRINT) },
                        )
                        if (!r.handwriting) {
                            DropdownMenuItem(
                                text = { Text("손글씨로 다시 읽기") },
                                enabled = !s.reRecognizing,
                                leadingIcon = { Icon(Icons.Outlined.Draw, contentDescription = null) },
                                onClick = { showMenu = false; onReRecognize(s.language, tagsOnly, ReadMode.HANDWRITING) },
                            )
                        }
                        if (s.original != null) {
                            DropdownMenuItem(
                                text = { Text("자르기 전 사진으로 읽기") },
                                enabled = !s.reRecognizing,
                                leadingIcon = { Icon(Icons.Outlined.CropFree, contentDescription = null) },
                                onClick = { showMenu = false; onUseOriginal() },
                            )
                        }
                        if (pieces.isNotEmpty()) {
                            DropdownMenuItem(
                                text = { Text(if (allSelected) "선택 해제" else "전체 선택") },
                                leadingIcon = { Icon(Icons.Outlined.SelectAll, contentDescription = null) },
                                onClick = {
                                    showMenu = false
                                    crop = null
                                    recompute(if (allSelected) emptySet() else pieces.indices.toSet(), mergeParagraphs)
                                },
                            )
                        }
                        if (pieces.isNotEmpty() && canReset) {
                            DropdownMenuItem(
                                text = { Text("되돌리기") },
                                leadingIcon = { Icon(Icons.Outlined.Refresh, contentDescription = null) },
                                onClick = {
                                    showMenu = false
                                    crop = null
                                    selected = pieces.indices.toSet()
                                    mergeParagraphs = initialMergeParagraphs
                                    tagsOnly = initialTagsOnly
                                    edited = false
                                    text = initialText
                                    if (keptEdit) onTextUsed(r.text)
                                    keptEdit = false
                                },
                            )
                        }
                        if (selected.isNotEmpty()) {
                            DropdownMenuItem(
                                text = { Text("표로 복사 (엑셀용)") },
                                leadingIcon = { Icon(Icons.Outlined.TableChart, contentDescription = null) },
                                onClick = {
                                    showMenu = false
                                    val table = joinLinesAsTable(
                                        pieces.filterIndexed { i, _ -> i in selected }.map { it.box to it.text },
                                    )
                                    ShareHelper.copyToClipboard(context, table, "표로 복사했어요. 엑셀이나 시트에 붙여 넣으세요.")
                                },
                            )
                        }
                        if (pieces.isNotEmpty()) {
                            DropdownMenuItem(
                                text = { Text(if (tagsOnly) "전체 글 보기" else "# 태그만 뽑기") },
                                leadingIcon = { Icon(Icons.Outlined.Tag, contentDescription = null) },
                                enabled = !s.reRecognizing,
                                onClick = { showMenu = false; showTags(!tagsOnly) },
                            )
                        }
                        if (text.isNotBlank()) {
                            DropdownMenuItem(
                                text = { Text("번역") },
                                leadingIcon = { Icon(Icons.Outlined.Translate, contentDescription = null) },
                                onClick = { showMenu = false; showTranslate = true },
                            )
                        }
                        if (pieces.isNotEmpty()) PhotoToolItems(
                            enabled = !s.reRecognizing,
                            onTranslate = { showMenu = false; showPhotoTranslation = true },
                            onRedact = { showMenu = false; showRedact = true },
                        )
                        if (text.isNotBlank()) {
                            DropdownMenuItem(
                                text = { Text(if (speaker.speaking) "읽기 멈춤" else "소리로 읽기") },
                                leadingIcon = {
                                    Icon(if (speaker.speaking) Icons.Outlined.Stop else Icons.AutoMirrored.Outlined.VolumeUp, contentDescription = null)
                                },
                                onClick = { showMenu = false; speaker.toggle(text) },
                            )
                            DropdownMenuItem(
                                text = { Text("명사만 뽑기") },
                                leadingIcon = { Icon(Icons.Outlined.Sell, contentDescription = null) },
                                onClick = { showMenu = false; showNouns = true },
                            )
                            DropdownMenuItem(
                                text = { Text("금액 계산") },
                                leadingIcon = { Icon(Icons.Outlined.Calculate, contentDescription = null) },
                                onClick = { showMenu = false; showAmounts = true },
                            )
                            DropdownMenuItem(
                                text = { Text("파일로 저장") },
                                leadingIcon = { Icon(Icons.Outlined.SaveAlt, contentDescription = null) },
                                onClick = { showMenu = false; textUsed(text); showSaveDialog = true },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("활용하기") },
                            enabled = !s.reRecognizing,
                            leadingIcon = { Icon(Icons.Outlined.CollectionsBookmark, contentDescription = null) },
                            onClick = { showMenu = false; extra = Extra.CHOOSE },
                        )
                    }
                }
            }

            if (pieces.isEmpty()) {
                Text(
                    "읽은 글자가 없어요. 조금 더 가까이, 밝은 곳에서 찍어 보세요.",
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f).padding(vertical = 12.dp),
                )
            } else if (hardToRead && !showGuess) {
                HardToRead(onShow = { showGuess = true }, modifier = Modifier.weight(1f))
            } else {
                OutlinedTextField(
                    colors = fieldColors(),
                    value = text,
                    onValueChange = { if (it != text) edited = true; text = it },
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    textStyle = ReadingText,
                    placeholder = if (tagsOnly) {
                        { Text("# 태그를 찾지 못했어요. 위의 \"# 태그만\"을 누르면 전체 글이 나와요.") }
                    } else null,
                )
                SmartActionChips(text)
            }
            Spacer(Modifier.height(8.dp))
            // With "보낸 뒤 카메라로 돌아가기", each send closes the result so the next shot is one tap away.
            // A guess nobody has looked at should not be sent.
            val canUse = text.isNotBlank() && (!hardToRead || showGuess)
            fun sent() { if (returnAfterSend) onRetake() }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton(
                    onClick = { textUsed(text); ShareHelper.copyToClipboard(context, text); sent() },
                    enabled = canUse,
                    modifier = Modifier.weight(1f),
                ) { ButtonLabel("복사") }
                SecondaryButton(
                    onClick = { textUsed(text); ShareHelper.openShareSheet(context, text); sent() },
                    enabled = canUse,
                    modifier = Modifier.weight(1f),
                ) { ButtonLabel("공유") }
                IconButton(onClick = { chatOpen = true }, enabled = canUse) {
                    Icon(Icons.Outlined.ChatBubbleOutline, contentDescription = "챗봇에게 물어보기")
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QuietButton(onClick = onRetake, modifier = Modifier.weight(1f)) { Text("다시 찍기") }
                QuietButton(
                    onClick = { textUsed(text); onSendToPc(text); sent() },
                    enabled = canUse,
                    modifier = Modifier.weight(1f),
                ) { Text("PC로") }
            }
        }
    }

    if (chatOpen) {
        ChatPanel(
            session = chat,
            text = text,
            layoutTable = {
                joinLinesAsTable(pieces.filterIndexed { i, _ -> i in selected }.map { it.box to it.text })
            },
            onApply = ::show,
            onClose = { chatOpen = false },
        )
    }

    if (showSaveDialog) {
        val photoFile = s.historyId?.let { HistoryStore.photoFile(context, it) }
        SaveDialog(
            pages = listOf(PdfSourcePage(text = text, photoFile = photoFile, scan = PdfScanText.of(r))),
            editedText = text,
            textEdited = text != r.text,
            onAwaitSave = onAwaitHistorySave,
            onDismiss = { showSaveDialog = false },
        )
    }

    if (showTranslate) {
        TranslateDialog(
            sourceText = text,
            onApply = ::show,
            onDismiss = { showTranslate = false },
        )
    }

    if (showAmounts) AmountDialog(text = text, onDismiss = { showAmounts = false })
    if (showNouns) NounsDialog(text = text, onApply = ::show, onDismiss = { showNouns = false })
    extra?.let { open ->
        ExtraTools(
            open = open,
            onOpen = { extra = it },
            photo = s.photo,
            // A guess nobody has looked at should not be collected.
            text = if (hardToRead && !showGuess) "" else text,
            historyId = s.historyId,
            frame = crop,
            onReadBoard = { onReadBoard(crop) },
            onApply = ::show,
        )
    }
    if (showRedact) {
        RedactScreen(
            photo = s.photo,
            text = if (hardToRead && !showGuess) "" else text,
            readPieces = { pieces },
            onClose = { showRedact = false },
        )
    }
    if (showPhotoTranslation) PhotoTranslateScreen(s.photo, readPieces = { pieces }, onClose = { showPhotoTranslation = false })
}

/** The menu items that work on the photo itself, in a result and in history. */
@Composable
internal fun PhotoToolItems(enabled: Boolean, onTranslate: () -> Unit, onRedact: () -> Unit) {
    DropdownMenuItem(
        text = { Text("사진 위에 번역") },
        enabled = enabled,
        leadingIcon = { Icon(Icons.Outlined.GTranslate, contentDescription = null) },
        onClick = onTranslate,
    )
    DropdownMenuItem(
        text = { Text("개인정보 가리기") },
        enabled = enabled,
        leadingIcon = { Icon(Icons.Outlined.VisibilityOff, contentDescription = null) },
        onClick = onRedact,
    )
}

/**
 * Offers the one-time download of the handwriting model, shows its progress, and goes on to read the photo
 * as soon as it is there. The print reading below stays usable all the while.
 */
@Composable
private fun HandwritingOffer(
    model: HandwritingModel.State,
    autoContinue: Boolean,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onRead: () -> Unit,
    onClose: (() -> Unit)?,
) {
    val waited = remember { mutableStateOf(false) }
    val ready = model == HandwritingModel.State.Ready
    LaunchedEffect(model) {
        if (model is HandwritingModel.State.Downloading) waited.value = true
        if (ready && waited.value && autoContinue) onRead()
    }
    AppCard(Modifier.padding(bottom = 8.dp)) {
        Row(Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            val title: String
            val detail: String
            when (model) {
                is HandwritingModel.State.Downloading -> {
                    title = "손글씨 인식 받는 중… ${(model.progress * 100).toInt()}%"
                    detail = "다 받으면 이 사진을 바로 읽어요."
                }
                HandwritingModel.State.Ready -> {
                    title = "손글씨 인식 준비됨"
                    detail = "이 사진을 손글씨로 다시 읽어요. 고친 글은 새로 읽은 글로 바뀌어요."
                }
                is HandwritingModel.State.Failed -> {
                    title = "손글씨 인식을 못 받았어요"
                    detail = model.reason.message
                }
                HandwritingModel.State.Missing -> {
                    title = "손글씨인가요?"
                    detail = "손글씨 인식 파일(${HandwritingModel.sizeLabel})을 한 번만 받으면 인터넷 없이 쓸 수 있어요. 또박또박 쓴 글씨에 맞춰져 있어요."
                }
            }
            Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                Text(title, style = MaterialTheme.typography.bodyMedium)
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            when (model) {
                is HandwritingModel.State.Downloading -> QuietButton(onClick = onCancel) { Text("취소") }
                HandwritingModel.State.Ready -> QuietButton(onClick = onRead) { Text("읽기") }
                is HandwritingModel.State.Failed -> QuietButton(onClick = onDownload) { Text("다시 받기") }
                HandwritingModel.State.Missing -> QuietButton(onClick = onDownload) { Text("받기") }
            }
            if (onClose != null && model !is HandwritingModel.State.Downloading) {
                IconButton(onClick = onClose) { Icon(Icons.Outlined.Close, contentDescription = "닫기", modifier = Modifier.size(20.dp)) }
            }
        }
    }
}

/** Shown in place of a handwriting reading that is mostly guesses. */
@Composable
private fun HardToRead(onShow: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
        Text("읽기 어려운 글씨예요", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        listOf(
            "밝은 곳에서 그림자가 지지 않게 찍어 보세요.",
            "종이를 정면에서, 글씨가 화면에 가득 차게 찍어 보세요.",
            "또박또박 쓴 글씨일수록 잘 읽어요. 흘려 쓴 글씨는 어려워요.",
        ).forEach { Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 4.dp)) }
        QuietButton(onClick = onShow) { Text("그래도 읽은 글 보기") }
    }
}

/** Displays merged text from multi-page batch capture or a PDF, to copy, share or save. */
@Composable
fun BatchResultScreen(
    s: OcrUiState.BatchDone,
    onClose: () -> Unit,
    onTextUsed: (String) -> Unit = {},
    onSendToPc: (String) -> Unit = {},
) {
    val context = LocalContext.current
    var text by remember(s) { mutableStateOf(s.combinedText) }
    var edited by remember(s) { mutableStateOf(false) }
    KeepEdits(text, edited && !s.tagsOnly, onTextUsed)
    var showSaveDialog by remember { mutableStateOf(false) }

    ScreenSurface(Modifier.imePadding()) {
        val title = when (val total = s.pdfPages) {
            null -> "합친 결과 (${s.pageCount}장)"
            s.pageCount -> "PDF 결과 (${total}쪽)"
            else -> "PDF 결과 (${total}쪽 중 앞 ${s.pageCount}쪽)"
        }
        ScreenTitle(title, onBack = onClose)
        Column(Modifier.fillMaxSize().padding(horizontal = Space.edge, vertical = 8.dp)) {
            OutlinedTextField(
                colors = fieldColors(),
                value = text,
                onValueChange = { if (it != text) edited = true; text = it },
                modifier = Modifier.fillMaxWidth().weight(1f),
                textStyle = ReadingText,
            )
            SmartActionChips(text)
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton(
                    onClick = { ShareHelper.copyToClipboard(context, text) },
                    enabled = text.isNotBlank(),
                    modifier = Modifier.weight(1f),
                ) { ButtonLabel("복사") }
                SecondaryButton(
                    onClick = { ShareHelper.openShareSheet(context, text) },
                    enabled = text.isNotBlank(),
                    modifier = Modifier.weight(1f),
                ) { ButtonLabel("공유") }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QuietButton(
                    onClick = { showSaveDialog = true },
                    enabled = text.isNotBlank() || s.pages.any { it.photoFile?.exists() == true },
                    modifier = Modifier.weight(1f),
                ) { Text("파일로 저장") }
                QuietButton(
                    onClick = { onSendToPc(text) },
                    enabled = text.isNotBlank(),
                    modifier = Modifier.weight(1f),
                ) { Text("PC로") }
            }
        }
    }

    if (showSaveDialog) {
        SaveDialog(
            pages = s.pages,
            editedText = text,
            textEdited = text != s.combinedText,
            // Whoever opened a PDF has the PDF already.
            initialMode = if (s.pdfPages != null) null else PdfContentMode.PHOTO_AND_TEXT,
            onDismiss = { showSaveDialog = false },
        )
    }
}

/** Saves the result as a text file or a PDF into a folder the user picks, or shares that file. */
@Composable
internal fun SaveDialog(
    pages: List<PdfSourcePage>,
    editedText: String,
    textEdited: Boolean,
    initialMode: PdfContentMode? = PdfContentMode.PHOTO_AND_TEXT,
    onAwaitSave: suspend () -> Unit = {},
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val hasPhotos = remember(pages) { pages.any { it.photoFile != null } }
    var fileName by remember { mutableStateOf(PdfExporter.defaultBaseName()) }
    // Null is a plain text file.
    var mode by remember { mutableStateOf(if (hasPhotos || initialMode == null) initialMode else PdfContentMode.TEXT_ONLY) }
    var exporting by remember { mutableStateOf(false) }

    fun saveTo(uri: Uri?) {
        if (uri == null || exporting) return
        exporting = true
        scope.launch {
            onAwaitSave()
            val savedName = withContext(Dispatchers.IO) {
                LocalDocuments.write(context, uri) { out -> PdfExporter.write(out, pages, editedText, textEdited, mode) }
            }
            exporting = false
            if (savedName != null) {
                Toast.makeText(context, "저장했어요 · $savedName", Toast.LENGTH_LONG).show()
                onDismiss()
            } else {
                Toast.makeText(context, "저장하지 못했어요.", Toast.LENGTH_SHORT).show()
            }
        }
    }
    val pickPdf = rememberLauncherForActivityResult(CreateLocalDocument("application/pdf")) { saveTo(it) }
    val pickText = rememberLauncherForActivityResult(CreateLocalDocument("text/plain")) { saveTo(it) }
    fun safeName() = PdfExporter.sanitizeFileName(fileName, extension = if (mode == null) "txt" else "pdf")

    fun doShare() {
        if (exporting) return
        exporting = true
        scope.launch {
            onAwaitSave()
            val file = withContext(Dispatchers.IO) {
                PdfExporter.createShareable(context, safeName(), pages, editedText, textEdited, mode)
            }
            exporting = false
            if (file != null) {
                onDismiss()
                PdfExporter.share(context, file)
            } else {
                Toast.makeText(context, "파일을 만들지 못했어요.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!exporting) onDismiss() },
        title = { Text("파일로 저장") },
        text = {
            Column {
                OutlinedTextField(
                    colors = fieldColors(),
                    value = fileName,
                    onValueChange = { fileName = it },
                    label = { Text("파일 이름") },
                    suffix = { Text(if (mode == null) ".txt" else ".pdf") },
                    singleLine = true,
                    enabled = !exporting,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                val modes = listOf(null) + if (hasPhotos) PdfContentMode.entries else listOf(PdfContentMode.TEXT_ONLY)
                modes.forEach { option ->
                    Row(
                        Modifier.fillMaxWidth()
                            .clickable(enabled = !exporting) { mode = option }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            colors = quietRadioColors(),
                            selected = mode == option,
                            onClick = { if (!exporting) mode = option },
                        )
                        Column {
                            Text(if (option == null) "텍스트 파일" else "PDF · ${option.label}")
                            Text(option?.description ?: "글자만 담긴 가벼운 파일로 저장", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                if (exporting) {
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Progress()
                        Spacer(Modifier.width(8.dp))
                        Text("파일 만드는 중…", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton(onClick = { doShare() }, enabled = !exporting) { Text("공유") }
                PrimaryButton(
                    onClick = { (if (mode == null) pickText else pickPdf).launch(safeName()) },
                    enabled = !exporting,
                ) { Text("저장") }
            }
        },
        dismissButton = {
            QuietButton(onClick = onDismiss, enabled = !exporting) { Text("취소") }
        },
    )
}

/** The selection frame: everything outside dimmed, with handles on corners and edges. */
internal fun DrawScope.drawCropFrame(tl: Offset, br: Offset) {
    val shade = Color(0x88000000)
    // Dim everything outside the frame.
    drawRect(shade, Offset(0f, 0f), Size(size.width, tl.y))
    drawRect(shade, Offset(0f, br.y), Size(size.width, size.height - br.y))
    drawRect(shade, Offset(0f, tl.y), Size(tl.x, br.y - tl.y))
    drawRect(shade, Offset(br.x, tl.y), Size(size.width - br.x, br.y - tl.y))
    drawRect(Color.White, tl, Size(br.x - tl.x, br.y - tl.y), style = Stroke(2.dp.toPx()))
    // Corner handles (L shapes) and edge handles (short bars).
    val arm = 18.dp.toPx()
    val thick = 4.dp.toPx()
    listOf(
        Triple(tl, 1f, 1f), Triple(Offset(br.x, tl.y), -1f, 1f),
        Triple(Offset(tl.x, br.y), 1f, -1f), Triple(br, -1f, -1f),
    ).forEach { (p, dx, dy) ->
        drawLine(Color.White, p, Offset(p.x + dx * arm, p.y), thick)
        drawLine(Color.White, p, Offset(p.x, p.y + dy * arm), thick)
    }
    val midX = (tl.x + br.x) / 2
    val midY = (tl.y + br.y) / 2
    val bar = 10.dp.toPx()
    drawLine(Color.White, Offset(midX - bar, tl.y), Offset(midX + bar, tl.y), thick)
    drawLine(Color.White, Offset(midX - bar, br.y), Offset(midX + bar, br.y), thick)
    drawLine(Color.White, Offset(tl.x, midY - bar), Offset(tl.x, midY + bar), thick)
    drawLine(Color.White, Offset(br.x, midY - bar), Offset(br.x, midY + bar), thick)
}

/** Which part of the selection frame a drag grabbed. */
internal enum class CropHandle { NONE, MOVE, LEFT, TOP, RIGHT, BOTTOM, TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT }

/** Corners win over edges, edges over the middle; [t] is the touch tolerance in view pixels. */
internal fun pickHandle(v: Rect, p: Offset, t: Float): CropHandle {
    fun near(a: Offset) = (a - p).getDistance() < t * 1.3f
    return when {
        near(v.topLeft) -> CropHandle.TOP_LEFT
        near(v.topRight) -> CropHandle.TOP_RIGHT
        near(v.bottomLeft) -> CropHandle.BOTTOM_LEFT
        near(v.bottomRight) -> CropHandle.BOTTOM_RIGHT
        p.y in (v.top - t)..(v.bottom + t) && kotlin.math.abs(p.x - v.left) < t -> CropHandle.LEFT
        p.y in (v.top - t)..(v.bottom + t) && kotlin.math.abs(p.x - v.right) < t -> CropHandle.RIGHT
        p.x in (v.left - t)..(v.right + t) && kotlin.math.abs(p.y - v.top) < t -> CropHandle.TOP
        p.x in (v.left - t)..(v.right + t) && kotlin.math.abs(p.y - v.bottom) < t -> CropHandle.BOTTOM
        v.contains(p) -> CropHandle.MOVE
        else -> CropHandle.NONE
    }
}

/** Moves or resizes [c] (image pixels) by (dx, dy), keeping it inside the image and at least [minSide] big. */
internal fun dragCrop(c: Rect, h: CropHandle, dx: Float, dy: Float, w: Float, hgt: Float, minSide: Float): Rect {
    if (h == CropHandle.MOVE) {
        val nx = (c.left + dx).coerceIn(0f, max(0f, w - c.width))
        val ny = (c.top + dy).coerceIn(0f, max(0f, hgt - c.height))
        return Rect(nx, ny, nx + c.width, ny + c.height)
    }
    // A frame that started smaller than the minimum is first grown around its centre.
    val side = min(minSide, min(w, hgt))
    val gw = max(c.width, side)
    val gh = max(c.height, side)
    var l = (c.center.x - gw / 2).coerceIn(0f, w - gw)
    var t = (c.center.y - gh / 2).coerceIn(0f, hgt - gh)
    var r = l + gw
    var b = t + gh
    if (h == CropHandle.LEFT || h == CropHandle.TOP_LEFT || h == CropHandle.BOTTOM_LEFT) l = clamp(l + dx, 0f, r - side)
    if (h == CropHandle.RIGHT || h == CropHandle.TOP_RIGHT || h == CropHandle.BOTTOM_RIGHT) r = clamp(r + dx, l + side, w)
    if (h == CropHandle.TOP || h == CropHandle.TOP_LEFT || h == CropHandle.TOP_RIGHT) t = clamp(t + dy, 0f, b - side)
    if (h == CropHandle.BOTTOM || h == CropHandle.BOTTOM_LEFT || h == CropHandle.BOTTOM_RIGHT) b = clamp(b + dy, t + side, hgt)
    return Rect(l, t, r, b)
}

/** Like coerceIn, but never throws when the range is empty (a frame smaller than the minimum). */
private fun clamp(v: Float, lo: Float, hi: Float): Float = if (hi < lo) v else v.coerceIn(lo, hi)
