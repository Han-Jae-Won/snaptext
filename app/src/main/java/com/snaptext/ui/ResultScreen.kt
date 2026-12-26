package com.snaptext.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import android.graphics.Bitmap
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloseFullscreen
import androidx.compose.material.icons.outlined.Crop
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material.icons.outlined.Search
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
import com.snaptext.HandwritingModel
import com.snaptext.HashTags
import com.snaptext.HistoryItem
import com.snaptext.HistoryStore
import com.snaptext.PdfContentMode
import com.snaptext.PdfScanText
import com.snaptext.PdfSourcePage
import com.snaptext.ShareHelper
import com.snaptext.Tool
import com.snaptext.ocr.CopyTextFormat
import com.snaptext.ocr.DocumentSearch
import com.snaptext.ocr.HandwritingChoice
import com.snaptext.ocr.OcrLanguage
import com.snaptext.ocr.Pt
import com.snaptext.ocr.ReadMode
import com.snaptext.ocr.ResultCandidates
import com.snaptext.ocr.ValueCandidate
import com.snaptext.ocr.joinLines
import com.snaptext.ocr.joinLinesAsTable
import kotlinx.coroutines.Dispatchers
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
    onPickFromGallery: () -> Unit = {},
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
    /** The text was copied, shared or sent to a PC. */
    onSent: () -> Unit = {},
    /** Replaces the record in history with the redacted photo and masked text. */
    onKeepRedactedOnly: ((Bitmap, String) -> Unit)? = null,
    /** What "바뀐 곳 찾기" can compare this with. */
    records: List<HistoryItem> = emptyList(),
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
    /** The text as the app last showed it, before anything was typed. */
    var shownText by remember(r) { mutableStateOf(initialText) }
    /** [text] was typed in since it last came from the photo. */
    var edited by remember(r) { mutableStateOf(false) }
    /** The text of this photo as history has it. */
    var savedText by remember(r) { mutableStateOf(r.text) }
    // "일부만 읽기": an adjustable frame in image pixels; only the lines inside it are kept.
    var crop by remember(r) { mutableStateOf<Rect?>(null) }
    var cropHandle by remember { mutableStateOf(CropHandle.NONE) }
    var viewSize by remember { mutableStateOf(IntSize.Zero) }
    // Handwriting that could not really be read: the guess is shown only when asked for.
    val hardToRead = remember(r) { HandwritingChoice.isHardToRead(r) }
    var showGuess by remember(r) { mutableStateOf(false) }
    var photoLarge by remember { mutableStateOf(false) }
    var showPhotoOnly by remember(r) { mutableStateOf(false) }
    var straightenConfirmed by remember(s.original) { mutableStateOf(false) }
    var showFind by remember(r) { mutableStateOf(false) }
    var findQuery by remember(r) { mutableStateOf("") }
    var findIndex by remember(r) { mutableStateOf(0) }
    val lowConfidenceIndices = remember(pieces) {
        pieces.indices.filter { pieces[it].box.score in 0.01f..0.72f }
    }
    var lowConfFocus by remember(r) { mutableStateOf(0) }
    var focusedPieceIndex by remember(r) { mutableStateOf<Int?>(null) }
    val candidates = remember(text) { ResultCandidates.extract(text) }
    var showCopyMenu by remember { mutableStateOf(false) }
    var showSaveDialog by remember { mutableStateOf(false) }
    var showTranslate by remember { mutableStateOf(false) }
    var showAmounts by remember { mutableStateOf(false) }
    var showNouns by remember { mutableStateOf(false) }
    var showCompare by remember { mutableStateOf(false) }
    var showRedact by remember { mutableStateOf(false) }
    var showPhotoTranslation by remember { mutableStateOf(false) }
    var extra by remember { mutableStateOf<Extra?>(null) }
    var chatOpen by remember { mutableStateOf(false) }
    val chat = rememberChatSession(s.historyId)
    val speaker = rememberSpeaker()
    val image = remember(s.photo) { s.photo.asImageBitmap() }
    val accent = MaterialTheme.colorScheme.primary

    // History keeps the whole text of the photo, so a tag list never replaces it.
    fun textUsed(used: String) {
        if (tagsOnly) return
        savedText = used
        onTextUsed(used)
    }
    KeepEdits(text, edited, ::textUsed)
    val undo = rememberTextUndo(r)
    /** To be called before a change that "되돌리기" can take back. */
    fun beforeChange(change: Change) {
        val before = Snapshot(selected, mergeParagraphs, tagsOnly, crop, text, shownText, edited, savedText)
        undo.before(change) {
            selected = before.selected
            mergeParagraphs = before.mergeParagraphs
            tagsOnly = before.tagsOnly
            crop = before.crop
            text = before.text
            shownText = before.shownText
            edited = before.edited
            if (savedText != before.savedText) {
                savedText = before.savedText
                onTextUsed(before.savedText)
            }
        }
    }
    /** Lines picked again on the photo can be picked back, typed text can't. */
    fun beforePick() { if (edited) beforeChange(Change.PICKED) }
    /** Shows a text made by the app. What was typed before is kept in history first. */
    fun show(next: String) {
        if (edited && text.isNotBlank()) textUsed(text)
        edited = false
        text = next
        shownText = next
    }

    /** A tool made [next] out of the text. */
    fun replace(next: String) {
        if (next != text) beforeChange(Change.REPLACED)
        show(next)
    }

    fun recompute(nextSelected: Set<Int>, nextMerge: Boolean) {
        beforePick()
        selected = nextSelected
        mergeParagraphs = nextMerge
        val full = joinLines(
            pieces.filterIndexed { i, _ -> i in nextSelected }.map { it.box to it.text },
            mergeParagraphs = nextMerge,
        ).trim()
        show(if (tagsOnly) HashTags.join(full) else full)
    }
    fun showTags(on: Boolean) {
        beforePick()
        // The first time, the photo is read again more carefully: a plain reading often misses a #.
        // Handwriting has no such second look; its tags come straight from the text.
        if (on && !s.tagsOnly && !r.handwriting) {
            onReRecognize(s.language, true, ReadMode.PRINT)
            return
        }
        if (edited && text.isNotBlank()) textUsed(text)
        edited = false
        tagsOnly = on
        recompute(selected, mergeParagraphs)
    }

    fun undoAll() {
        beforeChange(Change.REPLACED)
        crop = null
        selected = pieces.indices.toSet()
        mergeParagraphs = initialMergeParagraphs
        tagsOnly = initialTagsOnly
        edited = false
        text = initialText
        shownText = initialText
        if (savedText != r.text) {
            savedText = r.text
            onTextUsed(r.text)
        }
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
        beforePick()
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
        beforePick()
        crop = null
        recompute(pieces.indices.toSet(), mergeParagraphs)
    }

    fun hit(p: Offset): Int? = pieces.indices.firstOrNull { i ->
        val c = pieces[i].box.corners.map(::toView)
        Rect(c.minOf { it.x }, c.minOf { it.y }, c.maxOf { it.x }, c.maxOf { it.y }).inflate(6f).contains(p)
    }

    // With "보낸 뒤 카메라로 돌아가기", each send closes the result so the next shot is one tap away.
    fun sent() {
        onSent()
        if (returnAfterSend) onRetake()
    }
    // A guess nobody has looked at should not be sent or collected.
    val canUse = text.isNotBlank() && (!hardToRead || showGuess)

    /** What "더 하기" offers for this result. */
    fun tools(): List<ToolItem> = buildList {
        val free = !s.reRecognizing
        val hasPieces = pieces.isNotEmpty()
        val hasText = text.isNotBlank()
        add(ToolItem(Tool.LANGUAGE, free, nextLangLabel) { onReRecognize(nextLang, tagsOnly, ReadMode.PRINT) })
        if (!r.handwriting) add(ToolItem(Tool.HANDWRITING, free) { onReRecognize(s.language, tagsOnly, ReadMode.HANDWRITING) })
        if (s.original != null) add(ToolItem(Tool.ORIGINAL, free, onClick = onUseOriginal))
        if (hasPieces) {
            add(
                ToolItem(Tool.SELECT, label = if (allSelected) "선택 해제" else "전체 선택") {
                    beforePick()
                    crop = null
                    recompute(if (allSelected) emptySet() else pieces.indices.toSet(), mergeParagraphs)
                },
            )
        }
        add(ToolItem(Tool.CHAT, canUse) { chatOpen = true })
        add(ToolItem(Tool.TRANSLATE, hasText) { showTranslate = true })
        add(ToolItem(Tool.SPEAK, hasText, if (speaker.speaking) "읽기 멈춤" else "소리로 읽기", inFront = speaker.speaking) { speaker.toggle(text) })
        add(ToolItem(Tool.TAGS, free && hasPieces, if (tagsOnly) "전체 글 보기" else "# 태그만 뽑기") { showTags(!tagsOnly) })
        add(ToolItem(Tool.NOUNS, hasText) { showNouns = true })
        add(ToolItem(Tool.AMOUNTS, hasText) { showAmounts = true })
        if (hasPieces && !tagsOnly) {
            add(ToolItem(Tool.LINES, label = if (mergeParagraphs) "줄바꿈 그대로 보기" else "끊긴 줄 잇기") { recompute(selected, !mergeParagraphs) })
        }
        add(ToolItem(Tool.COMPARE, hasText) { showCompare = true })
        add(ToolItem(Tool.REDACT, free && hasPieces) { showRedact = true })
        add(ToolItem(Tool.PHOTO_TRANSLATION, free && hasPieces) { showPhotoTranslation = true })
        add(ToolItem(Tool.SEND_PC, canUse) { textUsed(text); onSendToPc(text); sent() })
        add(
            ToolItem(Tool.TABLE, selected.isNotEmpty()) {
                val table = joinLinesAsTable(pieces.filterIndexed { i, _ -> i in selected }.map { it.box to it.text })
                ShareHelper.copyToClipboard(context, table, "표로 복사했어요. 엑셀이나 시트에 붙여 넣으세요.")
            },
        )
        add(ToolItem(Tool.FILE, hasText) { textUsed(text); showSaveDialog = true })
        addAll(extraItems(hasPhoto = free, hasText = free && canUse) { extra = it })
    }

    // The photo stays small so the text has the room; it grows while a part of it is being picked or toggled.
    val photoWeight by animateFloatAsState(
        when {
            showPhotoOnly -> 6f
            photoLarge || crop != null -> 1.1f
            else -> 0.5f
        },
        appTween(),
        label = "photo",
    )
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
                            focusedPieceIndex = i
                            val tappedText = pieces[i].text.trim()
                            if (tappedText.isNotEmpty() && !showPhotoOnly) {
                                showFind = true
                                findQuery = tappedText
                                findIndex = 0
                            }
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
                val focusedLow = if (lowConfidenceIndices.isNotEmpty()) lowConfidenceIndices[lowConfFocus % lowConfidenceIndices.size] else -1
                pieces.forEachIndexed { i, piece ->
                    val c = piece.box.corners.map(::toView)
                    val path = Path().apply {
                        moveTo(c[0].x, c[0].y); c.drop(1).forEach { lineTo(it.x, it.y) }; close()
                    }
                    val isLow = i in lowConfidenceIndices
                    val isFocusedLow = i == focusedLow && isLow
                    val isFocusedTap = i == focusedPieceIndex
                    when {
                        isFocusedTap -> {
                            drawPath(path, accent.copy(alpha = 0.42f))
                            drawPath(path, accent, style = Stroke(2.5.dp.toPx()))
                        }
                        isFocusedLow -> {
                            drawPath(path, Color(0x55F59E0B))
                            drawPath(path, Color(0xFFD97706), style = Stroke(2.5.dp.toPx()))
                        }
                        i in selected && isLow -> {
                            drawPath(path, Color(0x28F59E0B))
                            drawPath(path, Color(0xFFD97706).copy(alpha = 0.7f), style = Stroke(1.5.dp.toPx()))
                        }
                        i in selected -> {
                            drawPath(path, accent.copy(alpha = 0.25f))
                            drawPath(path, accent, style = Stroke(1.5.dp.toPx()))
                        }
                        else -> {
                            drawPath(path, Color(0x99FFFFFF), style = Stroke(1.dp.toPx()))
                        }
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
            if (s.private) PrivateNote() else OfflineNote()
            if (candidates.isNotEmpty() && !showPhotoOnly) {
                CandidateCard(
                    candidates = candidates,
                    onPick = { candidate ->
                        showFind = true
                        findQuery = candidate.query
                        findIndex = 0
                        ShareHelper.copyToClipboard(context, candidate.display, "${candidate.kind.label} 후보를 복사했어요.")
                    },
                )
            }
            focusedPieceIndex?.takeIf { it in pieces.indices && !showPhotoOnly }?.let { idx ->
                val isIncluded = idx in selected
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 4.dp)
                        .background(MaterialTheme.colorScheme.secondaryContainer, AppShape)
                        .padding(start = 12.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        pieces[idx].text.trim(),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    QuietButton(onClick = {
                        recompute(if (isIncluded) selected - idx else selected + idx, mergeParagraphs)
                    }) {
                        Text(if (isIncluded) "이 줄 빼기" else "이 줄 넣기")
                    }
                    IconButton(onClick = { focusedPieceIndex = null }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Outlined.Close, contentDescription = "닫기", modifier = Modifier.size(16.dp))
                    }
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
            // Adobe Scan-style non-blocking confirmation bar when perspective/boundary correction ran.
            if (s.original != null && !straightenConfirmed) {
                AppCard(Modifier.padding(bottom = 6.dp)) {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "문서 경계·기울기를 보정했어요",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        QuietButton(onClick = onUseOriginal, enabled = !s.reRecognizing) { Text("원본으로") }
                        QuietButton(onClick = { straightenConfirmed = true }) { Text("확정", fontWeight = FontWeight.Bold) }
                    }
                }
            }
            // Switches for the photo and view mode; everything else is under "더 하기".
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    ChoiceChip(
                        selected = showPhotoOnly,
                        onClick = { showPhotoOnly = !showPhotoOnly },
                        label = { Text(if (showPhotoOnly) "글 보기" else "원본 보기") },
                        leadingIcon = {
                            Icon(
                                if (showPhotoOnly) Icons.Outlined.Description else Icons.Outlined.Image,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                    )
                    if (pieces.isNotEmpty() && !showPhotoOnly) {
                        ChoiceChip(
                            selected = crop != null,
                            onClick = { if (crop == null) startCrop() else stopCrop() },
                            label = { Text("일부만 읽기") },
                            leadingIcon = { Icon(if (crop != null) Icons.Outlined.Check else Icons.Outlined.Crop, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        )
                    }
                    if (text.isNotBlank() && !showPhotoOnly) {
                        ChoiceChip(
                            selected = showFind,
                            onClick = { showFind = !showFind },
                            label = { Text("찾기") },
                            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        )
                    }
                    if (lowConfidenceIndices.isNotEmpty() && !showPhotoOnly) {
                        ChoiceChip(
                            selected = false,
                            onClick = {
                                photoLarge = true
                                lowConfFocus = (lowConfFocus + 1) % lowConfidenceIndices.size
                            },
                            label = { Text("확인 필요 ${lowConfidenceIndices.size}곳") },
                        )
                    }
                    if (pieces.isNotEmpty() && tagsOnly && !showPhotoOnly) {
                        ChoiceChip(
                            selected = true,
                            onClick = { showTags(false) },
                            label = { Text("# 태그만") },
                            trailingIcon = { Icon(Icons.Outlined.Close, contentDescription = "전체 글 보기", modifier = Modifier.size(16.dp)) },
                        )
                    }
                    if (undo.available) QuietButton(onClick = undo::undo) { Text("되돌리기", fontWeight = FontWeight.Bold, maxLines = 1) }
                }
                ToolMenu(
                    items = tools(),
                    onOpenCollection = { extra = Extra.COLLECTION },
                    onUndo = if (pieces.isNotEmpty() && canReset) ::undoAll else null,
                )
            }

            if (showFind && !showPhotoOnly) {
                val matches = remember(text, findQuery) { DocumentSearch.findRanges(text, findQuery) }
                val safeIndex = if (matches.isEmpty()) 0 else findIndex.coerceIn(0, matches.lastIndex)
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    OutlinedTextField(
                        colors = fieldColors(),
                        value = findQuery,
                        onValueChange = { findQuery = it; findIndex = 0 },
                        placeholder = { Text("문서 안에서 낱말 찾기") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        if (findQuery.isBlank()) "" else if (matches.isEmpty()) "0/0" else "${safeIndex + 1}/${matches.size}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    QuietButton(
                        onClick = { if (matches.isNotEmpty()) findIndex = (safeIndex + 1) % matches.size },
                        enabled = matches.size > 1,
                    ) { Text("다음") }
                }
            }

            if (!showPhotoOnly) {
                if (pieces.isEmpty()) {
                    Column(Modifier.weight(1f).padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            "읽은 글자가 없어요. 조금 더 가까이, 밝은 곳에서 찍거나 다른 사진을 골라 보세요.",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PrimaryButton(onClick = onRetake, modifier = Modifier.weight(1f)) { ButtonLabel("다시 촬영하기") }
                            SecondaryButton(onClick = onPickFromGallery, modifier = Modifier.weight(1f)) { ButtonLabel("갤러리에서 다른 사진 고르기") }
                        }
                    }
                } else if (hardToRead && !showGuess) {
                    HardToRead(onShow = { showGuess = true }, modifier = Modifier.weight(1f))
                } else {
                    if (!tagsOnly && text.trim().length in 1..4) {
                        AppCard(Modifier.padding(vertical = 4.dp)) {
                            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("읽은 글자가 아주 적어요. 다시 찍거나 다른 사진을 골라 보세요.", style = MaterialTheme.typography.bodyMedium)
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    SecondaryButton(onClick = onRetake, modifier = Modifier.weight(1f)) { Text("다시 촬영하기") }
                                    SecondaryButton(onClick = onPickFromGallery, modifier = Modifier.weight(1f)) { Text("갤러리 사진 고르기") }
                                }
                            }
                        }
                    }
                    OutlinedTextField(
                        colors = fieldColors(),
                        value = text,
                        onValueChange = {
                            if (it != text) {
                                beforeChange(Change.TYPED)
                                edited = true
                                text = it
                            }
                        },
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        textStyle = ReadingText,
                        placeholder = if (tagsOnly) {
                            { Text("# 태그를 찾지 못했어요. 위의 \"# 태그만\"을 누르면 전체 글이 나와요.") }
                        } else null,
                    )
                    // One card at a time. A private document gets no offer to keep it somewhere.
                    RememberWord(shownText, text, edited) {
                        if (tagsOnly) SmartActionChips(text) else NextSteps(text, s.historyId, s.private, onRedact = { showRedact = true }, onOpen = { extra = it })
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            // The same three in the same place, whatever was read (keeps 2-tap 촬영 → 공유 flow).
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1.2f)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        PrimaryButton(
                            onClick = {
                                textUsed(text)
                                ShareHelper.copyToClipboard(context, CopyTextFormat.format(text, singleLine = false))
                                sent()
                            },
                            enabled = canUse,
                            modifier = Modifier.weight(1f),
                        ) { ButtonLabel("복사") }
                        IconButton(onClick = { showCopyMenu = true }, enabled = canUse, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Outlined.ArrowDropDown, contentDescription = "복사 방식 고르기")
                        }
                    }
                    QuietMenu(expanded = showCopyMenu, onDismissRequest = { showCopyMenu = false }) {
                        DropdownMenuItem(
                            text = { Text(CopyTextFormat.Mode.ORIGINAL.label) },
                            onClick = {
                                showCopyMenu = false
                                textUsed(text)
                                ShareHelper.copyToClipboard(
                                    context,
                                    CopyTextFormat.format(text, CopyTextFormat.Mode.ORIGINAL),
                                    "원본 그대로 복사했어요.",
                                )
                                sent()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(CopyTextFormat.Mode.CLEAN_LINE_BREAKS.label) },
                            onClick = {
                                showCopyMenu = false
                                textUsed(text)
                                ShareHelper.copyToClipboard(
                                    context,
                                    CopyTextFormat.format(text, CopyTextFormat.Mode.CLEAN_LINE_BREAKS),
                                    "줄바꿈을 정리해 복사했어요.",
                                )
                                sent()
                            },
                        )
                    }
                }
                SecondaryButton(
                    onClick = {
                        if (s.private) {
                            showRedact = true
                        } else {
                            textUsed(text)
                            ShareHelper.openShareSheet(context, text)
                            sent()
                        }
                    },
                    enabled = canUse,
                    modifier = Modifier.weight(1f),
                ) { ButtonLabel("공유") }
                SecondaryButton(onClick = onRetake, modifier = Modifier.weight(1.1f)) { ButtonLabel("다시 찍기") }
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
            onApply = ::replace,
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
            canShare = !s.private,
            onDismiss = { showSaveDialog = false },
        )
    }

    if (showTranslate) {
        TranslateDialog(
            sourceText = text,
            onApply = ::replace,
            onDismiss = { showTranslate = false },
        )
    }

    if (showAmounts) AmountDialog(text = text, onDismiss = { showAmounts = false })
    if (showNouns) NounsDialog(text = text, onApply = ::replace, onDismiss = { showNouns = false })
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
            onApply = ::replace,
        )
    }
    if (showCompare) CompareTool(text, s.historyId, records, onClose = { showCompare = false })
    if (showRedact) {
        RedactScreen(
            photo = s.photo,
            text = if (hardToRead && !showGuess) "" else text,
            readPieces = { pieces },
            historyId = s.historyId,
            onKeepOnlyRedacted = onKeepRedactedOnly?.let { replace ->
                { redacted, maskedText ->
                    replace(redacted, maskedText)
                    show(maskedText)
                }
            },
            onClose = { showRedact = false },
        )
    }
    if (showPhotoTranslation) PhotoTranslateScreen(s.photo, readPieces = { pieces }, onClose = { showPhotoTranslation = false })
}

/** All that shows on the result screen and can be changed there. */
private class Snapshot(
    val selected: Set<Int>,
    val mergeParagraphs: Boolean,
    val tagsOnly: Boolean,
    val crop: Rect?,
    val text: String,
    val shownText: String,
    val edited: Boolean,
    val savedText: String,
)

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

/** Says that this document is not kept. */
@Composable
private fun PrivateNote() {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        val soft = MaterialTheme.colorScheme.onSurfaceVariant
        Icon(Icons.Outlined.Lock, contentDescription = null, tint = soft, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Text("기록 안 남김 · 닫으면 사진과 글이 사라져요", color = soft, style = MaterialTheme.typography.bodyMedium)
    }
}

/** Subtle trust line matching the app's offline, no-account promise. */
@Composable
private fun OfflineNote() {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        val soft = MaterialTheme.colorScheme.onSurfaceVariant
        Icon(Icons.Outlined.Lock, contentDescription = null, tint = soft, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(6.dp))
        Text("읽기는 인터넷 없이 폰 안에서 끝났어요", color = soft, style = MaterialTheme.typography.bodySmall)
    }
}

/** Shows extracted date and amount candidates clearly labeled as candidates to verify against the original. */
@Composable
private fun CandidateCard(
    candidates: List<ValueCandidate>,
    onPick: (ValueCandidate) -> Unit,
) {
    AppCard(Modifier.padding(bottom = 6.dp)) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                "날짜·금액 후보 (오인식 확인 필요)",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                candidates.forEach { candidate ->
                    ChoiceChip(
                        selected = false,
                        onClick = { onPick(candidate) },
                        label = { Text("${candidate.kind.label} · ${candidate.display}") },
                    )
                }
            }
        }
    }
}

/** Compact bottom strip for multi-page results: shows page order, reorder arrows, and a persistent '장 추가' button. */
@Composable
private fun BatchThumbnailStrip(
    pages: List<PdfSourcePage>,
    onMovePage: (PdfSourcePage, Int) -> Unit,
    onAddPage: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        pages.forEachIndexed { index, page ->
            val thumb by produceState<Bitmap?>(null, page.photoFile) {
                value = withContext(Dispatchers.IO) { page.photoFile?.let { HistoryStore.thumbnail(it, maxSide = 140) } }
            }
            Column(
                Modifier.clip(AppShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .padding(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.size(width = 52.dp, height = 64.dp).clip(AppShape).background(MaterialTheme.colorScheme.surface)) {
                    thumb?.let {
                        Image(it.asImageBitmap(), contentDescription = "${index + 1}번째 장", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    }
                    Text(
                        "${index + 1}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier.align(Alignment.TopStart).background(Color(0xAA000000)).padding(horizontal = 4.dp, vertical = 1.dp),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { onMovePage(page, -1) }, enabled = index > 0, modifier = Modifier.size(24.dp)) {
                        Icon(Icons.Outlined.ChevronLeft, contentDescription = "앞으로", modifier = Modifier.size(16.dp))
                    }
                    IconButton(onClick = { onMovePage(page, 1) }, enabled = index < pages.lastIndex, modifier = Modifier.size(24.dp)) {
                        Icon(Icons.Outlined.ChevronRight, contentDescription = "뒤로", modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
        Column(
            Modifier.size(width = 64.dp, height = 96.dp)
                .clip(AppShape)
                .background(MaterialTheme.colorScheme.secondaryContainer)
                .clickable(onClick = onAddPage),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(Icons.Outlined.Add, contentDescription = "장 추가", tint = MaterialTheme.colorScheme.onSecondaryContainer)
            Text("장 추가", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
        }
    }
}

/** Displays merged text from multi-page batch capture or a PDF, to copy, share or save. */
@Composable
fun BatchResultScreen(
    s: OcrUiState.BatchDone,
    onClose: () -> Unit,
    onTextUsed: (String) -> Unit = {},
    onSendToPc: (String) -> Unit = {},
    onMovePage: (PdfSourcePage, Int) -> Unit = { _, _ -> },
    onAddPage: () -> Unit = {},
) {
    val context = LocalContext.current
    var text by remember(s) { mutableStateOf(s.combinedText) }
    var edited by remember(s) { mutableStateOf(false) }
    KeepEdits(text, edited && !s.tagsOnly, onTextUsed)
    var showHidden by remember { mutableStateOf(false) }
    var showSaveDialog by remember { mutableStateOf(false) }

    ScreenSurface(Modifier.imePadding()) {
        val title = when (val total = s.pdfPages) {
            null -> "합친 결과 (${s.pageCount}장)"
            s.pageCount -> "PDF 결과 (${total}쪽)"
            else -> "PDF 결과 (${total}쪽 중 앞 ${s.pageCount}쪽)"
        }
        ScreenTitle(title, onBack = onClose)
        Column(Modifier.fillMaxSize().padding(horizontal = Space.edge, vertical = 8.dp)) {
            if (s.private) PrivateNote() else OfflineNote()
            OutlinedTextField(
                colors = fieldColors(),
                value = text,
                onValueChange = { if (it != text) edited = true; text = it },
                modifier = Modifier.fillMaxWidth().weight(1f),
                textStyle = ReadingText,
            )
            RememberWord(s.combinedText, text, edited) { SmartActionChips(text) }
            if (s.pdfPages == null && s.pages.isNotEmpty()) {
                BatchThumbnailStrip(
                    pages = s.pages,
                    onMovePage = onMovePage,
                    onAddPage = onAddPage,
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton(
                    onClick = { ShareHelper.copyToClipboard(context, text) },
                    enabled = text.isNotBlank(),
                    modifier = Modifier.weight(1f),
                ) { ButtonLabel("복사") }
                SecondaryButton(
                    onClick = { if (s.private) showHidden = true else ShareHelper.openShareSheet(context, text) },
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
                ) { Text("컴퓨터로 보내기") }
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
            canShare = !s.private,
            onDismiss = { showSaveDialog = false },
        )
    }
    if (showHidden) ShareHiddenDialog(text, onDismiss = { showHidden = false })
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
