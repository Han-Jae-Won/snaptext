package com.snaptext.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Spellcheck
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.WrapText
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.snaptext.GeminiSummarizer
import com.snaptext.HistoryStore
import com.snaptext.LocalLlmProofreader
import com.snaptext.OnDeviceProofreader
import com.snaptext.OnDeviceUnavailableException
import com.snaptext.PdfContentMode
import com.snaptext.PdfExporter
import com.snaptext.PdfSourcePage
import com.snaptext.ShareHelper
import com.snaptext.ocr.OcrLanguage
import com.snaptext.ocr.Pt
import com.snaptext.ocr.joinLines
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
    geminiApiKey: String,
    onRetake: () -> Unit,
    onReRecognize: (OcrLanguage) -> Unit,
    onTextUsed: (String) -> Unit,
) {
    val context = LocalContext.current
    val r = s.result
    val pieces = r.pieces
    var mergeParagraphs by remember(r) { mutableStateOf(initialMergeParagraphs) }
    var selected by remember(r) { mutableStateOf(pieces.indices.toSet()) }
    var text by remember(r) { mutableStateOf(r.text) }
    var dragStart by remember { mutableStateOf<Offset?>(null) }
    var dragEnd by remember { mutableStateOf<Offset?>(null) }
    var viewSize by remember { mutableStateOf(IntSize.Zero) }
    var showPdfDialog by remember { mutableStateOf(false) }
    var showSummaryDialog by remember { mutableStateOf(false) }
    var polishing by remember(r) { mutableStateOf(false) }
    var polishLabel by remember { mutableStateOf("다듬는 중…") }
    var askModelDownload by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val image = remember(s.photo) { s.photo.asImageBitmap() }

    // Optional LLM typo fix: runs only when the user taps "다듬기". No API key needed:
    // 1) Gemini Nano built into newer phones, 2) a small model downloaded once (asks first),
    // 3) Gemini API only if the user set a key and chose it instead of downloading.
    fun finishPolish(source: String, result: Result<String>) {
        result
            .onSuccess { fixed ->
                if (text == source) {
                    text = fixed
                    onTextUsed(fixed)
                }
                val msg = if (fixed == source.trim()) "고칠 오타가 없어요." else "오타를 다듬었어요. 되돌리기로 원문 복원"
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            }
            .onFailure { Toast.makeText(context, it.message ?: "다듬기에 실패했어요.", Toast.LENGTH_LONG).show() }
        polishing = false
    }

    suspend fun downloadThenPolish(source: String): Result<String> {
        val downloaded = LocalLlmProofreader.download(context) { p ->
            polishLabel = if (p != null) "모델 받는 중 $p%" else "모델 받는 중…"
        }
        downloaded.exceptionOrNull()?.let { return Result.failure(it) }
        polishLabel = "다듬는 중…"
        return LocalLlmProofreader.proofread(context, source)
    }

    fun polish() {
        val source = text
        polishing = true
        polishLabel = "다듬는 중…"
        scope.launch {
            var result = OnDeviceProofreader.proofread(
                context,
                source,
                english = s.language == OcrLanguage.ENGLISH,
                onDownloading = { polishLabel = "AI 모델 받는 중…" },
            )
            if (result.exceptionOrNull() is OnDeviceUnavailableException) {
                result = when {
                    LocalLlmProofreader.isDownloaded(context) -> LocalLlmProofreader.proofread(context, source)
                    LocalLlmProofreader.isDownloading(context) -> downloadThenPolish(source)
                    else -> {
                        polishing = false
                        askModelDownload = true
                        return@launch
                    }
                }
            }
            finishPolish(source, result)
        }
    }

    fun startModelDownload() {
        val source = text
        polishing = true
        polishLabel = "모델 받는 중…"
        scope.launch { finishPolish(source, downloadThenPolish(source)) }
    }

    fun polishWithCloud() {
        val source = text
        polishing = true
        polishLabel = "다듬는 중…"
        scope.launch { finishPolish(source, GeminiSummarizer.proofread(geminiApiKey, source)) }
    }

    fun recompute(nextSelected: Set<Int>, nextMerge: Boolean) {
        selected = nextSelected
        mergeParagraphs = nextMerge
        text = joinLines(
            pieces.filterIndexed { i, _ -> i in nextSelected }.map { it.box to it.text },
            mergeParagraphs = nextMerge,
        ).trim()
    }

    val allSelected = pieces.isNotEmpty() && selected.size == pieces.size
    val canReset = text != r.text || !allSelected || mergeParagraphs != initialMergeParagraphs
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
    fun centerOf(i: Int): Offset {
        val c = pieces[i].box.corners
        return toView(Pt(c.sumOf { it.x.toDouble() }.toFloat() / 4, c.sumOf { it.y.toDouble() }.toFloat() / 4))
    }
    fun hit(p: Offset): Int? = pieces.indices.firstOrNull { i ->
        val c = pieces[i].box.corners.map(::toView)
        Rect(c.minOf { it.x }, c.minOf { it.y }, c.maxOf { it.x }, c.maxOf { it.y }).inflate(6f).contains(p)
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).statusBarsPadding().navigationBarsPadding()) {
        Box(
            Modifier.fillMaxWidth().weight(1f).background(Color.Black)
                .onSizeChanged {
                    viewSize = it
                    dragStart = null
                    dragEnd = null
                }
                .pointerInput(r, viewSize) {
                    detectTapGestures { p ->
                        hit(p)?.let { i ->
                            recompute(if (i in selected) selected - i else selected + i, mergeParagraphs)
                        }
                    }
                }
                .pointerInput(r, viewSize) {
                    detectDragGestures(
                        onDragStart = { dragStart = it; dragEnd = it },
                        onDrag = { change, _ -> dragEnd = change.position },
                        onDragEnd = {
                            val a = dragStart; val b = dragEnd
                            if (a != null && b != null) {
                                val rect = Rect(min(a.x, b.x), min(a.y, b.y), max(a.x, b.x), max(a.y, b.y))
                                val inside = pieces.indices.filter { rect.contains(centerOf(it)) }.toSet()
                                if (inside.isNotEmpty()) recompute(inside, mergeParagraphs)
                            }
                            dragStart = null; dragEnd = null
                        },
                        onDragCancel = { dragStart = null; dragEnd = null },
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
                        drawPath(path, Color(0x403D8BFF))
                        drawPath(path, Color(0xFF3D8BFF), style = Stroke(1.5.dp.toPx()))
                    } else {
                        drawPath(path, Color(0x99FFFFFF), style = Stroke(1.dp.toPx()))
                    }
                }
                val a = dragStart; val b = dragEnd
                if (a != null && b != null) {
                    val tl = Offset(min(a.x, b.x), min(a.y, b.y))
                    val size = Size(kotlin.math.abs(a.x - b.x), kotlin.math.abs(a.y - b.y))
                    drawRect(Color(0x30FFD54F), tl, size)
                    drawRect(Color(0xFFFFD54F), tl, size, style = Stroke(2.dp.toPx()))
                }
            }
            if (s.reRecognizing) {
                Box(Modifier.fillMaxSize().background(Color(0x66000000)), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Color.White)
                }
            }
        }

        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (pieces.isNotEmpty()) {
                    FilterChip(
                        selected = mergeParagraphs,
                        onClick = { recompute(selected, !mergeParagraphs) },
                        label = { Text(if (mergeParagraphs) "문단 합치기" else "원문 줄바꿈") },
                        leadingIcon = { Icon(Icons.Filled.WrapText, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    )
                }
                AssistChip(
                    onClick = { onReRecognize(nextLang) },
                    enabled = !s.reRecognizing,
                    label = { Text(nextLangLabel) },
                    leadingIcon = { Icon(Icons.Filled.Translate, contentDescription = null, modifier = Modifier.size(16.dp)) },
                )
                if (pieces.isNotEmpty()) {
                    AssistChip(
                        onClick = {
                            val next = if (allSelected) emptySet() else pieces.indices.toSet()
                            recompute(next, mergeParagraphs)
                        },
                        label = { Text(if (allSelected) "선택 해제" else "전체 선택") },
                        leadingIcon = { Icon(Icons.Filled.SelectAll, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    )
                }
                if (pieces.isNotEmpty() && canReset) {
                    AssistChip(
                        onClick = {
                            selected = pieces.indices.toSet()
                            mergeParagraphs = initialMergeParagraphs
                            text = r.text
                        },
                        label = { Text("되돌리기") },
                        leadingIcon = { Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    )
                }
                if (text.isNotBlank()) {
                    AssistChip(
                        onClick = { polish() },
                        enabled = !polishing && !s.reRecognizing,
                        label = { Text(if (polishing) polishLabel else "다듬기") },
                        leadingIcon = {
                            if (polishing) {
                                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Filled.Spellcheck, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                        },
                    )
                    AssistChip(
                        onClick = { onTextUsed(text); showSummaryDialog = true },
                        label = { Text("AI 요약") },
                        leadingIcon = { Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    )
                    AssistChip(
                        onClick = { onTextUsed(text); showPdfDialog = true },
                        label = { Text("PDF") },
                        leadingIcon = { Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    )
                }
            }

            if (pieces.isEmpty()) {
                Text("인식된 텍스트가 없습니다. 조금 더 가까이, 밝은 곳에서 찍어보세요.", modifier = Modifier.padding(vertical = 12.dp))
            } else {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier.fillMaxWidth().height(150.dp),
                    textStyle = MaterialTheme.typography.bodyMedium,
                )
                SmartActionChips(text)
            }
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onRetake, modifier = Modifier.weight(1f)) { Text("다시") }
                Button(
                    onClick = { onTextUsed(text); ShareHelper.copyToClipboard(context, text) },
                    enabled = text.isNotBlank(),
                    modifier = Modifier.weight(1f),
                ) { Text("복사") }
                Button(
                    onClick = { onTextUsed(text); ShareHelper.openShareSheet(context, text) },
                    enabled = text.isNotBlank(),
                    modifier = Modifier.weight(1f),
                ) { Text("공유") }
            }
        }
    }

    if (showPdfDialog) {
        val photoFile = s.historyId?.let { HistoryStore.photoFile(context, it) }
        PdfExportDialog(
            pages = listOf(PdfSourcePage(text = text, photoFile = photoFile)),
            editedText = text,
            textEdited = text != r.text,
            onDismiss = { showPdfDialog = false },
        )
    }

    if (askModelDownload) {
        AlertDialog(
            onDismissRequest = { askModelDownload = false },
            title = { Text("다듬기 AI 모델 받기") },
            text = {
                Text(
                    "이 폰에는 기기 내장 AI가 없어서, 오타 교정용 작은 AI 모델(${LocalLlmProofreader.APPROX_SIZE_LABEL})을 " +
                        "한 번 받아야 해요. 받은 뒤에는 인터넷 없이 폰 안에서만 동작해요.\n\n" +
                        "와이파이에서 받는 걸 권장해요. 설정에서 언제든 삭제할 수 있어요.",
                )
            },
            confirmButton = {
                Button(onClick = {
                    askModelDownload = false
                    startModelDownload()
                }) { Text("받기") }
            },
            dismissButton = {
                Row {
                    if (geminiApiKey.isNotBlank()) {
                        TextButton(onClick = {
                            askModelDownload = false
                            polishWithCloud()
                        }) { Text("Gemini 키로") }
                    }
                    TextButton(onClick = { askModelDownload = false }) { Text("취소") }
                }
            },
        )
    }

    if (showSummaryDialog) {
        AiSummaryDialog(
            sourceText = text,
            apiKey = geminiApiKey,
            onApply = { summary ->
                text = summary
                onTextUsed(summary)
            },
            onDismiss = { showSummaryDialog = false },
        )
    }
}

/** Displays merged text from multi-page batch capture, with AI summary and PDF export & share. */
@Composable
fun BatchResultScreen(
    s: OcrUiState.BatchDone,
    geminiApiKey: String,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    var text by remember(s) { mutableStateOf(s.combinedText) }
    var showPdfDialog by remember { mutableStateOf(false) }
    var showSummaryDialog by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).statusBarsPadding().navigationBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "뒤로") }
            Text("연속 촬영 결과 (${s.pageCount}장)", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            TextButton(
                onClick = { showSummaryDialog = true },
                enabled = text.isNotBlank(),
            ) {
                Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("AI 요약")
            }
        }
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp)) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier.fillMaxWidth().weight(1f),
                textStyle = MaterialTheme.typography.bodyMedium,
            )
            SmartActionChips(text)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { showPdfDialog = true },
                    enabled = text.isNotBlank() || s.pages.any { it.photoFile?.exists() == true },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("PDF")
                }
                Button(
                    onClick = { ShareHelper.copyToClipboard(context, text) },
                    enabled = text.isNotBlank(),
                    modifier = Modifier.weight(1f),
                ) { Text("복사") }
                Button(
                    onClick = { ShareHelper.openShareSheet(context, text) },
                    enabled = text.isNotBlank(),
                    modifier = Modifier.weight(1f),
                ) { Text("공유") }
            }
        }
    }

    if (showPdfDialog) {
        PdfExportDialog(
            pages = s.pages,
            editedText = text,
            textEdited = text != s.combinedText,
            onDismiss = { showPdfDialog = false },
        )
    }

    if (showSummaryDialog) {
        AiSummaryDialog(
            sourceText = text,
            apiKey = geminiApiKey,
            onApply = { summary -> text = summary },
            onDismiss = { showSummaryDialog = false },
        )
    }
}

@Composable
private fun PdfExportDialog(
    pages: List<PdfSourcePage>,
    editedText: String,
    textEdited: Boolean,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val hasPhotos = remember(pages) { pages.any { it.photoFile?.exists() == true } }
    var fileName by remember { mutableStateOf(PdfExporter.defaultBaseName()) }
    var mode by remember { mutableStateOf(if (hasPhotos) PdfContentMode.PHOTO_AND_TEXT else PdfContentMode.TEXT_ONLY) }
    var exporting by remember { mutableStateOf(false) }

    fun doSave() {
        if (exporting) return
        exporting = true
        scope.launch {
            val savedName = withContext(Dispatchers.IO) {
                PdfExporter.saveToDownloads(context, fileName, pages, editedText, textEdited, mode)
            }
            exporting = false
            if (savedName != null) {
                Toast.makeText(context, "다운로드/SnapText에 저장됨 · $savedName", Toast.LENGTH_LONG).show()
                onDismiss()
            } else {
                Toast.makeText(context, "PDF 저장에 실패했어요.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun doShare() {
        if (exporting) return
        exporting = true
        scope.launch {
            val file = withContext(Dispatchers.IO) {
                PdfExporter.createShareablePdf(context, fileName, pages, editedText, textEdited, mode)
            }
            exporting = false
            if (file != null) {
                onDismiss()
                PdfExporter.sharePdf(context, file)
            } else {
                Toast.makeText(context, "PDF 생성에 실패했어요.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val storagePermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            doSave()
        } else {
            Toast.makeText(context, "PDF를 저장하려면 저장소 권한이 필요해요.", Toast.LENGTH_SHORT).show()
        }
    }

    AlertDialog(
        onDismissRequest = { if (!exporting) onDismiss() },
        title = { Text("PDF로 저장") },
        text = {
            Column {
                OutlinedTextField(
                    value = fileName,
                    onValueChange = { fileName = it },
                    label = { Text("파일 이름") },
                    suffix = { Text(".pdf") },
                    singleLine = true,
                    enabled = !exporting,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                val modes = if (hasPhotos) PdfContentMode.entries else listOf(PdfContentMode.TEXT_ONLY)
                modes.forEach { option ->
                    Row(
                        Modifier.fillMaxWidth()
                            .clickable(enabled = !exporting) { mode = option }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = mode == option,
                            onClick = { if (!exporting) mode = option },
                        )
                        Column {
                            Text(option.label)
                            Text(option.description, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                if (exporting) {
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("PDF 만드는 중…", fontSize = 13.sp)
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { doShare() }, enabled = !exporting) { Text("공유") }
                Button(
                    onClick = {
                        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
                            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
                        ) {
                            storagePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                        } else {
                            doSave()
                        }
                    },
                    enabled = !exporting,
                ) { Text("저장") }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !exporting) { Text("취소") }
        },
    )
}
