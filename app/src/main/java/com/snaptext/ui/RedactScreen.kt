package com.snaptext.ui

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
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
import com.snaptext.PersonalInfo
import com.snaptext.PhotoPainter
import com.snaptext.ShareHelper
import com.snaptext.ocr.OcrPiece
import com.snaptext.ocr.Pt
import com.snaptext.ocr.TextBox
import com.snaptext.ui.theme.AppShape
import com.snaptext.ui.theme.ButtonLabel
import com.snaptext.ui.theme.ChoiceChip
import com.snaptext.ui.theme.OnCamera
import com.snaptext.ui.theme.PrimaryButton
import com.snaptext.ui.theme.Progress
import com.snaptext.ui.theme.QuietButton
import com.snaptext.ui.theme.ScreenSurface
import com.snaptext.ui.theme.ScreenTitle
import com.snaptext.ui.theme.SecondaryButton
import com.snaptext.ui.theme.Space
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min

/**
 * "개인정보 가리기": covers numbers that identify a person, on the photo and in the text, before sharing. Tap a
 * box to uncover it, drag to cover more. [readPieces] gives the lines on the photo and may take a while.
 */
@Composable
fun RedactScreen(
    photo: Bitmap,
    text: String,
    readPieces: suspend () -> List<OcrPiece>,
    historyId: Long? = null,
    onKeepOnlyRedacted: ((Bitmap, String) -> Unit)? = null,
    onClose: () -> Unit,
) {
    BackHandler(onBack = onClose)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val image = remember(photo) { photo.asImageBitmap() }
    var spots by remember { mutableStateOf<List<PersonalInfo.Spot>?>(null) }
    var failed by remember { mutableStateOf(false) }
    val inText = remember(text) { PersonalInfo.find(text) }
    /** Hits left readable. */
    var kept by remember { mutableStateOf(emptySet<String>()) }
    /** Covered by hand, in image pixels. */
    var drawn by remember { mutableStateOf(emptyList<Rect>()) }
    var drawing by remember { mutableStateOf<Rect?>(null) }
    var view by remember { mutableStateOf(IntSize.Zero) }
    var working by remember { mutableStateOf(false) }
    var confirmReplace by remember { mutableStateOf(false) }

    LaunchedEffect(photo) {
        spots = try {
            val pieces = readPieces()
            withContext(Dispatchers.Default) { PersonalInfo.onPhoto(pieces) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            failed = true
            emptyList()
        }
    }

    val found = spots.orEmpty()
    val keysByKind = remember(found, inText) {
        (found.map { it.kind to it.key } + inText.map { it.kind to it.key }).distinct().groupBy({ it.first }, { it.second })
    }
    val hiddenText = remember(text, kept) { PersonalInfo.masked(text, kept) }

    val scale = if (view == IntSize.Zero) 1f else min(view.width.toFloat() / photo.width, view.height.toFloat() / photo.height)
    val off = Offset((view.width - photo.width * scale) / 2, (view.height - photo.height * scale) / 2)
    fun toImage(p: Offset) = Offset(((p.x - off.x) / scale).coerceIn(0f, photo.width.toFloat()), ((p.y - off.y) / scale).coerceIn(0f, photo.height.toFloat()))
    fun toggle(key: String) { kept = if (key in kept) kept - key else kept + key }

    fun covers() = found.filter { it.key !in kept }.flatMap { it.boxes } + drawn.map { r ->
        TextBox(listOf(Pt(r.left, r.top), Pt(r.right, r.top), Pt(r.right, r.bottom), Pt(r.left, r.bottom)), 0f)
    }
    fun use(action: suspend (Bitmap) -> Unit) {
        if (working) return
        working = true
        scope.launch {
            try {
                val boxes = covers()
                val picture = withContext(Dispatchers.Default) { runCatching { PhotoPainter.covered(photo, boxes) }.getOrNull() }
                if (picture == null) toast(context, "사진을 만들지 못했어요.") else action(picture)
            } finally {
                working = false
            }
        }
    }
    val save = rememberGallerySave { use { savePicture(context, it, "가림") } }

    // The gestures outlive a recomposition, so they go through the current functions.
    val onTap by rememberUpdatedState { p: Offset ->
        val at = toImage(p)
        val slack = 8f / scale
        val own = drawn.lastOrNull { it.inflate(slack).contains(at) }
        if (own != null) {
            drawn = drawn - own
        } else {
            found.firstOrNull { spot -> spot.boxes.any { it.bounds().inflate(slack).contains(at) } }?.let { toggle(it.key) }
        }
    }
    val imagePoint by rememberUpdatedState(::toImage)

    ScreenSurface {
        ScreenTitle("개인정보 가리기", onBack = onClose)
        Box(
            Modifier.fillMaxWidth().weight(1f).padding(horizontal = Space.edge)
                .clip(AppShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .onSizeChanged { view = it }
                .pointerInput(Unit) { detectTapGestures { onTap(it) } }
                .pointerInput(Unit) {
                    var from = Offset.Zero
                    detectDragGestures(
                        onDragStart = { from = imagePoint(it); drawing = Rect(from, from) },
                        onDrag = { change, _ ->
                            change.consume()
                            val to = imagePoint(change.position)
                            drawing = Rect(min(from.x, to.x), min(from.y, to.y), max(from.x, to.x), max(from.y, to.y))
                        },
                        onDragEnd = {
                            drawing?.takeIf { it.width > 0f && it.height > 0f }?.let { drawn = drawn + it }
                            drawing = null
                        },
                        onDragCancel = { drawing = null },
                    )
                },
        ) {
            Image(image, contentDescription = "가릴 사진", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
            Canvas(Modifier.fillMaxSize()) {
                fun inView(x: Float, y: Float) = Offset(off.x + x * scale, off.y + y * scale)
                for (spot in found) for (box in spot.boxes) {
                    val path = Path().apply {
                        box.corners.forEachIndexed { i, p -> inView(p.x, p.y).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } }
                        close()
                    }
                    if (spot.key in kept) {
                        drawPath(path, Color.White, style = Stroke(3.dp.toPx()))
                        drawPath(path, Color.Black, style = Stroke(1.dp.toPx()))
                    } else {
                        drawPath(path, Color.Black)
                    }
                }
                for (r in drawn + listOfNotNull(drawing)) {
                    val tl = inView(r.left, r.top)
                    val br = inView(r.right, r.bottom)
                    drawRect(Color.Black, tl, androidx.compose.ui.geometry.Size(br.x - tl.x, br.y - tl.y))
                }
            }
            if (spots == null) {
                Box(Modifier.fillMaxSize().background(OnCamera.shade), contentAlignment = Alignment.Center) { Progress(size = 32.dp, color = OnCamera.ink) }
            }
        }
        Text(
            when {
                spots == null -> "가릴 곳을 찾는 중…"
                failed -> "사진을 읽지 못했어요. 가릴 곳을 손가락으로 끌어 주세요."
                keysByKind.isEmpty() -> "찾은 개인정보가 없어요. 가릴 곳이 있으면 손가락으로 끌어 주세요."
                else -> "빠진 곳이 없는지 꼭 확인하세요. 끌면 더 가리고, 누르면 다시 보여요. 직접 끌어 가린 곳은 사진에만 들어가요."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = Space.edge, vertical = 8.dp),
        )
        if (keysByKind.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = Space.edge),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PersonalInfo.Kind.entries.forEach { kind ->
                    val keys = keysByKind[kind] ?: return@forEach
                    val covered = keys.any { it !in kept }
                    ChoiceChip(
                        selected = covered,
                        onClick = { kept = if (covered) kept + keys else kept - keys.toSet() },
                        label = { Text("${kind.label} ${keys.size}개" + if (covered) " 가림" else "") },
                    )
                }
            }
        }
        if (text.isNotBlank()) {
            Text(
                hiddenText,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.fillMaxWidth().weight(0.35f).padding(horizontal = Space.edge, vertical = 4.dp)
                    .clip(AppShape)
                    .background(MaterialTheme.colorScheme.surface)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, AppShape)
                    .verticalScroll(rememberScrollState())
                    .padding(12.dp),
            )
        }
        val ready = spots != null && !working
        Row(
            Modifier.fillMaxWidth().padding(start = Space.edge, end = Space.edge, top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PrimaryButton(onClick = { use { sharePicture(context, it) } }, enabled = ready, modifier = Modifier.weight(1f)) { ButtonLabel("사진 공유") }
            SecondaryButton(
                onClick = { ShareHelper.openShareSheet(context, hiddenText) },
                enabled = ready && text.isNotBlank(),
                modifier = Modifier.weight(1f),
            ) { ButtonLabel("글 공유") }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = Space.edge), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QuietButton(onClick = save, enabled = ready, modifier = Modifier.weight(1f)) { Text("사진 저장") }
            QuietButton(
                onClick = { ShareHelper.copyToClipboard(context, hiddenText, "가린 글을 복사했어요.") },
                enabled = ready && text.isNotBlank(),
                modifier = Modifier.weight(1f),
            ) { Text("글 복사") }
        }
        if (historyId != null && onKeepOnlyRedacted != null) {
            QuietButton(
                onClick = { confirmReplace = true },
                enabled = ready,
                modifier = Modifier.fillMaxWidth().padding(horizontal = Space.edge, vertical = 2.dp),
            ) { Text("가린 문서만 남기고 원본 지우기") }
        }
    }

    if (confirmReplace && onKeepOnlyRedacted != null) {
        AlertDialog(
            onDismissRequest = { confirmReplace = false },
            title = { Text("원본 사진을 지울까요?") },
            text = { Text("최근 기록의 원본 사진과 글을 지우고, 가린 사진과 글만 남겨요. 지운 원본은 되돌릴 수 없어요.") },
            confirmButton = {
                PrimaryButton(
                    onClick = {
                        confirmReplace = false
                        use { picture ->
                            onKeepOnlyRedacted(picture, hiddenText)
                            toast(context, "가린 문서만 남기고 원본을 지웠어요.")
                            onClose()
                        }
                    },
                ) { Text("원본 지우고 남기기") }
            },
            dismissButton = { QuietButton(onClick = { confirmReplace = false }) { Text("취소") } },
        )
    }
}

private fun TextBox.bounds() = Rect(minX, minY, maxX, maxY)
