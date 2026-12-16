package com.snaptext.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.WrapText
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.snaptext.ShareHelper
import com.snaptext.ocr.OcrLanguage
import com.snaptext.ocr.Pt
import com.snaptext.ocr.joinLines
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
    val image = remember(s.photo) { s.photo.asImageBitmap() }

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
}

/** Displays merged text from multi-page batch capture. */
@Composable
fun BatchResultScreen(
    s: OcrUiState.BatchDone,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    var text by remember(s) { mutableStateOf(s.combinedText) }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).statusBarsPadding().navigationBarsPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "뒤로") }
            Text("연속 촬영 결과 (${s.pageCount}장)", style = MaterialTheme.typography.titleLarge)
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
                OutlinedButton(onClick = onClose, modifier = Modifier.weight(1f)) { Text("닫기") }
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
}
