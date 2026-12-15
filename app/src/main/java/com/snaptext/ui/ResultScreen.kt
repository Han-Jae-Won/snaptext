package com.snaptext.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.unit.sp
import android.widget.Toast
import com.snaptext.HistoryStore
import com.snaptext.ShareHelper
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
    modelLoadMs: Long,
    onRetake: () -> Unit,
    onTextUsed: (String) -> Unit,
) {
    val context = LocalContext.current
    val r = s.result
    val pieces = r.pieces
    var selected by remember(r) { mutableStateOf(pieces.indices.toSet()) }
    var text by remember(r) { mutableStateOf(r.text) }
    var dragStart by remember { mutableStateOf<Offset?>(null) }
    var dragEnd by remember { mutableStateOf<Offset?>(null) }
    var viewSize by remember { mutableStateOf(IntSize.Zero) }
    val image = remember(s.photo) { s.photo.asImageBitmap() }

    LaunchedEffect(selected) {
        text = joinLines(pieces.filterIndexed { i, _ -> i in selected }.map { it.box to it.text }).trim()
    }

    // Image -> view mapping for ContentScale.Fit
    val scale = if (viewSize.width == 0) 1f else min(viewSize.width.toFloat() / r.imageWidth, viewSize.height.toFloat() / r.imageHeight)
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
                .onSizeChanged { viewSize = it }
                .pointerInput(r) {
                    detectTapGestures { p -> hit(p)?.let { i -> selected = if (i in selected) selected - i else selected + i } }
                }
                .pointerInput(r) {
                    detectDragGestures(
                        onDragStart = { dragStart = it; dragEnd = it },
                        onDrag = { change, _ -> dragEnd = change.position },
                        onDragEnd = {
                            val a = dragStart; val b = dragEnd
                            if (a != null && b != null) {
                                val rect = Rect(min(a.x, b.x), min(a.y, b.y), max(a.x, b.x), max(a.y, b.y))
                                val inside = pieces.indices.filter { rect.contains(centerOf(it)) }.toSet()
                                if (inside.isNotEmpty()) selected = inside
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
        }

        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "줄을 탭해서 빼거나 넣고, 사진 위를 드래그하면 그 영역만 골라요",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { selected = pieces.indices.toSet() }) { Text("전체") }
                TextButton(onClick = {
                    val ok = s.historyId?.let { id -> HistoryStore.saveToGallery(context, HistoryStore.photoFile(context, id)) } ?: false
                    Toast.makeText(context, if (ok) "갤러리에 사진을 저장했어요." else "사진 저장에 실패했어요.", Toast.LENGTH_SHORT).show()
                }) { Text("사진 저장") }
            }
            if (pieces.isEmpty()) {
                Text("인식된 텍스트가 없습니다. 조금 더 가까이, 밝은 곳에서 찍어보세요.", modifier = Modifier.padding(vertical = 12.dp))
            } else {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier.fillMaxWidth().height(160.dp),
                    textStyle = MaterialTheme.typography.bodyMedium,
                )
            }
            Text(
                "OCR ${r.timings.totalMs}ms (검출 ${r.timings.detMs} · 방향 ${r.timings.clsMs} · 인식 ${r.timings.recMs}) · " +
                    "촬영 ${s.captureMs}ms · ${r.imageWidth}x${r.imageHeight} · 모델 로딩 ${modelLoadMs}ms",
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 4.dp),
            )
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onRetake, modifier = Modifier.weight(1f)) { Text("다시 찍기") }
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
