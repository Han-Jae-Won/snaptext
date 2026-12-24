package com.snaptext.ui

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.snaptext.PhotoPainter
import com.snaptext.ShareHelper
import com.snaptext.ocr.OcrPiece
import com.snaptext.ocr.TextBlock
import com.snaptext.ocr.textBlocks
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

/** Translates each block with the offline translator; the result has one entry per block. */
private suspend fun translateBlocks(blocks: List<TextBlock>, from: String, to: String, onStatus: (String) -> Unit): List<String> =
    // One line per block: line breaks inside a block would mix the blocks up.
    translateLines(blocks.joinToString("\n") { it.text.replace('\n', ' ') }, from, to, onStatus).lines()

/**
 * "사진 위에 번역": the photo with its text replaced, in place, by the translation. [readPieces] gives the lines on
 * the photo and may take a while.
 */
@Composable
fun PhotoTranslateScreen(
    photo: Bitmap,
    readPieces: suspend () -> List<OcrPiece>,
    onClose: () -> Unit,
    translate: suspend (List<TextBlock>, String, String, (String) -> Unit) -> List<String> = ::translateBlocks,
    detect: suspend (String) -> String = ::detectLanguage,
) {
    BackHandler(onBack = onClose)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var blocks by remember { mutableStateOf<List<TextBlock>?>(null) }
    var source by remember { mutableStateOf<String?>(null) }
    var target by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var picture by remember { mutableStateOf<Bitmap?>(null) }
    var translation by remember { mutableStateOf("") }
    /** What is going on, or what went wrong once [busy] is false. */
    var status by remember { mutableStateOf<String?>("사진의 글을 읽는 중…") }
    var busy by remember { mutableStateOf(true) }
    var showOriginal by remember { mutableStateOf(false) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var shift by remember { mutableStateOf(Offset.Zero) }
    var working by remember { mutableStateOf(false) }

    LaunchedEffect(photo) {
        try {
            val read = readPieces()
            val found = withContext(Dispatchers.Default) { textBlocks(read) }
            if (found.isEmpty()) {
                status = "번역할 글자를 찾지 못했어요."
                busy = false
                return@LaunchedEffect
            }
            val from = detect(found.joinToString("\n") { it.text })
            blocks = found
            source = from
            target = defaultTarget(from)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            status = "사진을 읽지 못했어요."
            busy = false
        }
    }
    LaunchedEffect(blocks, source, target, attempt) {
        val all = blocks ?: return@LaunchedEffect
        val from = source ?: return@LaunchedEffect
        val to = target ?: return@LaunchedEffect
        busy = true
        picture = null
        translation = ""
        try {
            status = "번역 중…"
            val translated = translate(all, from, to) { status = it }
            check(translated.size == all.size)
            picture = withContext(Dispatchers.Default) { PhotoPainter.translated(photo, all.zip(translated)) }
            translation = translated.joinToString("\n")
            status = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            status = "번역하지 못했어요. 처음에는 인터넷 연결이 필요해요."
        }
        busy = false
    }

    fun use(action: suspend (Bitmap) -> Unit) {
        val done = picture ?: return
        if (working) return
        working = true
        scope.launch { try { action(done) } finally { working = false } }
    }
    val save = rememberGallerySave { use { savePicture(context, it, "번역") } }
    val image = remember(photo) { photo.asImageBitmap() }
    val shown = remember(picture) { picture?.asImageBitmap() }

    ScreenSurface {
        ScreenTitle("사진 위에 번역", onBack = onClose) {
            QuietButton(onClick = { showOriginal = !showOriginal }, enabled = picture != null) { Text(if (showOriginal) "번역 보기" else "원래 글 보기") }
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = Space.edge),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // The photo's own language would change nothing.
            targets.filter { it.code != source }.forEach { lang ->
                ChoiceChip(
                    selected = target == lang.code,
                    onClick = { target = lang.code; showOriginal = false },
                    enabled = !busy && blocks != null,
                    label = { Text(lang.label) },
                )
            }
        }
        Box(
            Modifier.fillMaxWidth().weight(1f).padding(horizontal = Space.edge, vertical = 8.dp)
                .clip(AppShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, by, _ ->
                        zoom = (zoom * by).coerceIn(1f, 6f)
                        val maxX = size.width * (zoom - 1) / 2
                        val maxY = size.height * (zoom - 1) / 2
                        shift = Offset((shift.x + pan.x).coerceIn(-maxX, maxX), (shift.y + pan.y).coerceIn(-maxY, maxY))
                    }
                },
        ) {
            Image(
                if (showOriginal) image else shown ?: image,
                contentDescription = if (showOriginal || shown == null) "찍은 사진" else "번역된 사진",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    scaleX = zoom
                    scaleY = zoom
                    translationX = shift.x
                    translationY = shift.y
                },
            )
            status?.let { message ->
                Column(
                    Modifier.fillMaxSize().background(OnCamera.shade).padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (busy) {
                        Progress(size = 32.dp, color = OnCamera.ink)
                        Spacer(Modifier.height(12.dp))
                    }
                    Text(message, color = OnCamera.ink, style = MaterialTheme.typography.bodyMedium)
                    if (!busy && blocks != null) QuietButton(onClick = { attempt++ }, color = OnCamera.ink) { Text("다시 해 보기") }
                }
            }
        }
        Text(
            "두 손가락으로 벌리면 커져요. 폰 안에서 번역해서 어색한 곳이 있을 수 있어요.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = Space.edge),
        )
        val ready = picture != null && !working
        Row(
            Modifier.fillMaxWidth().padding(start = Space.edge, end = Space.edge, top = 8.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PrimaryButton(onClick = { use { sharePicture(context, it) } }, enabled = ready, modifier = Modifier.weight(1f)) { ButtonLabel("사진 공유") }
            SecondaryButton(onClick = save, enabled = ready, modifier = Modifier.weight(1f)) { ButtonLabel("저장") }
            SecondaryButton(
                onClick = { ShareHelper.copyToClipboard(context, translation, "번역을 복사했어요.") },
                enabled = ready,
                modifier = Modifier.weight(1f),
            ) { ButtonLabel("글 복사") }
        }
    }
}
