package com.snaptext.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.snaptext.HistoryStore
import com.snaptext.ShareHelper
import com.snaptext.ocr.SignatureCut
import com.snaptext.ui.theme.AppShape
import com.snaptext.ui.theme.ButtonLabel
import com.snaptext.ui.theme.ChoiceChip
import com.snaptext.ui.theme.PrimaryButton
import com.snaptext.ui.theme.Progress
import com.snaptext.ui.theme.ScreenSurface
import com.snaptext.ui.theme.ScreenTitle
import com.snaptext.ui.theme.SecondaryButton
import com.snaptext.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min

private const val PREVIEW_SIDE = 1000
private const val SAVE_SIDE = 2000

/** Fit the frame to a signature on paper and save it as an image with a transparent background. */
@Composable
fun SignatureScreen(photo: Bitmap, initialFrame: Rect?, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val image = remember(photo) { photo.asImageBitmap() }
    var frame by remember { mutableStateOf(initialFrame) }
    var view by remember { mutableStateOf(IntSize.Zero) }
    var black by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<Bitmap?>(null) }
    var working by remember { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (frame == null) frame = withContext(Dispatchers.Default) { startFrame(photo) }
    }
    LaunchedEffect(frame, black) {
        val f = frame ?: return@LaunchedEffect
        working = true
        delay(150) // until the frame rests
        preview = withContext(Dispatchers.Default) { cut(photo, f, black, PREVIEW_SIDE) }
        working = false
    }

    fun use(action: suspend (Bitmap) -> Unit) {
        val f = frame ?: return
        if (saving) return
        saving = true
        scope.launch {
            val full = withContext(Dispatchers.Default) { cut(photo, f, black, SAVE_SIDE) }
            if (full == null) toast(context, "서명을 찾지 못했어요.") else action(full)
            saving = false
        }
    }
    fun save() = use { cut ->
        val ok = withContext(Dispatchers.IO) {
            HistoryStore.saveToGallery(context, "SnapText_서명_${System.currentTimeMillis()}.png", "image/png") { out ->
                if (!cut.compress(Bitmap.CompressFormat.PNG, 100, out)) error("PNG")
            }
        }
        toast(context, if (ok) "갤러리에 서명을 저장했어요." else SAVE_FAILED)
        if (ok) onClose()
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) save() else toast(context, "그림을 저장하려면 저장소 권한이 필요해요.")
    }

    val scale = if (view == IntSize.Zero) 1f else min(view.width.toFloat() / photo.width, view.height.toFloat() / photo.height)
    val off = Offset((view.width - photo.width * scale) / 2, (view.height - photo.height * scale) / 2)
    fun inView(f: Rect) = Rect(off.x + f.left * scale, off.y + f.top * scale, off.x + f.right * scale, off.y + f.bottom * scale)

    ScreenSurface {
        ScreenTitle("서명 이미지", onBack = onClose)
        Box(
            Modifier.fillMaxWidth().weight(1f).padding(horizontal = Space.edge)
                .clip(AppShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .onSizeChanged { view = it }
                .pointerInput(photo, view) {
                    var handle = CropHandle.NONE
                    detectDragGestures(
                        onDragStart = { p -> handle = frame?.let { pickHandle(inView(it), p, 28.dp.toPx()) } ?: CropHandle.NONE },
                        onDrag = { change, by ->
                            val f = frame
                            if (f != null && handle != CropHandle.NONE) {
                                change.consume()
                                frame = dragCrop(
                                    f, handle, by.x / scale, by.y / scale,
                                    photo.width.toFloat(), photo.height.toFloat(), 40.dp.toPx() / scale,
                                )
                            }
                        },
                    )
                },
        ) {
            Image(image, contentDescription = "찍은 사진", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
            Canvas(Modifier.fillMaxSize()) {
                frame?.let { f -> inView(f).let { drawCropFrame(it.topLeft, it.bottomRight) } }
            }
        }
        Text(
            "네모 틀을 서명에 맞추세요. 흰 종이에 쓴 서명이 가장 깔끔해요.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = Space.edge, vertical = 8.dp),
        )
        // White in dark mode too: signatures end up on white documents.
        Box(
            Modifier.fillMaxWidth().weight(0.6f).padding(horizontal = Space.edge)
                .clip(AppShape).background(Color.White).border(1.dp, MaterialTheme.colorScheme.outlineVariant, AppShape),
            contentAlignment = Alignment.Center,
        ) {
            val shown = preview
            when {
                shown != null -> Image(
                    remember(shown) { shown.asImageBitmap() },
                    contentDescription = "저장될 서명",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().padding(16.dp),
                )
                working -> Progress(color = Color.Black)
                else -> Text("틀 안에서 서명을 찾지 못했어요.", color = Color.Black, style = MaterialTheme.typography.bodyMedium)
            }
        }
        Row(Modifier.padding(horizontal = Space.edge, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChoiceChip(selected = !black, onClick = { black = false }, label = { Text("원래 색") })
            ChoiceChip(selected = black, onClick = { black = true }, label = { Text("검정") })
        }
        Row(
            Modifier.fillMaxWidth().padding(start = Space.edge, end = Space.edge, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val ready = preview != null && !working && !saving
            PrimaryButton(
                onClick = {
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
                        ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
                    ) {
                        permission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    } else {
                        save()
                    }
                },
                enabled = ready,
                modifier = Modifier.weight(1f),
            ) { ButtonLabel("저장") }
            SecondaryButton(
                onClick = {
                    use { cut ->
                        val file = withContext(Dispatchers.IO) { runCatching { ShareHelper.writeShareablePng(context, cut) }.getOrNull() }
                        if (file == null) toast(context, SAVE_FAILED) else ShareHelper.openImageShareSheet(context, file)
                    }
                },
                enabled = ready,
                modifier = Modifier.weight(1f),
            ) { ButtonLabel("공유") }
        }
    }
}

private fun lift(photo: Bitmap, frame: Rect?, black: Boolean, maxSide: Int): Pair<SignatureCut?, Float> {
    val part = cropped(photo, frame, maxSide)
    val px = IntArray(part.width * part.height)
    part.getPixels(px, 0, part.width, 0, 0, part.width, part.height)
    val shrunk = part.width / (frame?.width ?: photo.width.toFloat())
    val cut = SignatureCut.of(px, part.width, part.height, black)
    if (part !== photo) part.recycle()
    return cut to shrunk
}

private fun cut(photo: Bitmap, frame: Rect, black: Boolean, maxSide: Int): Bitmap? =
    lift(photo, frame, black, maxSide).first?.let { Bitmap.createBitmap(it.px, it.w, it.h, Bitmap.Config.ARGB_8888) }

/** Around the ink when there is little else in the photo, or else a band across the middle. */
private fun startFrame(photo: Bitmap): Rect {
    val w = photo.width.toFloat()
    val h = photo.height.toFloat()
    val (ink, shrunk) = lift(photo, null, false, 600)
    if (ink != null) {
        val r = Rect(
            max(0f, ink.left / shrunk), max(0f, ink.top / shrunk),
            min(w, (ink.left + ink.w) / shrunk), min(h, (ink.top + ink.h) / shrunk),
        ).inflate(min(w, h) * 0.02f).intersect(Rect(0f, 0f, w, h))
        if (r.width * r.height < 0.6f * w * h) return r
    }
    return Rect(w * 0.1f, h * 0.3f, w * 0.9f, h * 0.7f)
}
