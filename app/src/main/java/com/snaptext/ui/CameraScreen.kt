package com.snaptext.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.SystemClock
import android.util.Size
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.activity.result.PickVisualMediaRequest
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.snaptext.IncomingImage
import com.snaptext.OutputMode
import com.snaptext.ShutterKey
import com.snaptext.ocr.OcrLanguage
import androidx.compose.material.icons.filled.Settings

@Composable
fun CameraScreen(vm: OcrViewModel = viewModel()) {
    val context = LocalContext.current
    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED,
        )
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { hasPermission = it }
    LaunchedEffect(Unit) { if (!hasPermission) launcher.launch(Manifest.permission.CAMERA) }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (hasPermission) {
            CameraContent(vm)
        } else {
            Column(
                Modifier.align(Alignment.Center).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("문서를 찍으려면 카메라 권한이 필요해요.", color = Color.White)
                Spacer(Modifier.height(12.dp))
                Button(onClick = { launcher.launch(Manifest.permission.CAMERA) }) { Text("권한 허용") }
            }
        }
    }
}

@SuppressLint("ClickableViewAccessibility")
@Composable
private fun CameraContent(vm: OcrViewModel) {
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val state by vm.state.collectAsStateWithLifecycle()
    var flashOn by remember { mutableStateOf(false) }
    var focusPoint by remember { mutableStateOf<Offset?>(null) }
    var showHistory by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    val settings by vm.settings.collectAsStateWithLifecycle()
    val incoming by IncomingImage.uri.collectAsStateWithLifecycle()
    LaunchedEffect(incoming) {
        incoming?.let { uri ->
            IncomingImage.uri.value = null
            showHistory = false; showSettings = false
            vm.processUri(uri)
        }
    }
    val historyItems by vm.historyItems.collectAsStateWithLifecycle()
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) vm.processUri(uri)
    }
    val focusAnim = remember { Animatable(0f) }

    // LifecycleCameraController gives tap-to-focus and pinch-to-zoom on the PreviewView for free.
    val controller = remember {
        LifecycleCameraController(context).apply {
            setEnabledUseCases(CameraController.IMAGE_CAPTURE)
            imageCaptureMode = ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY
            imageCaptureResolutionSelector = ResolutionSelector.Builder()
                .setResolutionStrategy(
                    ResolutionStrategy(Size(2560, 1920), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER),
                )
                .build()
            isTapToFocusEnabled = true
            isPinchToZoomEnabled = true
        }
    }
    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            this.controller = controller
            // Remember where the user tapped so we can draw a focus ring; return false so
            // PreviewView still handles the tap (focus) and pinch (zoom) itself.
            setOnTouchListener { _, e ->
                if (e.action == MotionEvent.ACTION_UP && e.pointerCount == 1) focusPoint = Offset(e.x, e.y)
                false
            }
        }
    }

    DisposableEffect(lifecycleOwner) {
        controller.bindToLifecycle(lifecycleOwner)
        onDispose { controller.unbind() }
    }
    LaunchedEffect(flashOn) {
        controller.imageCaptureFlashMode = if (flashOn) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF
    }
    LaunchedEffect(focusPoint) {
        if (focusPoint != null) {
            focusAnim.snapTo(1f)
            focusAnim.animateTo(0f, tween(900))
        }
    }

    val busy = state is OcrUiState.Processing
    val shoot = rememberUpdatedState {
        if (!busy && state !is OcrUiState.Done) {
            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            val t0 = SystemClock.elapsedRealtime()
            vm.onCaptureStarted()
            controller.takePicture(
                ContextCompat.getMainExecutor(context),
                object : ImageCapture.OnImageCapturedCallback() {
                    override fun onCaptureSuccess(image: ImageProxy) {
                        val bitmap = image.toUprightBitmap()
                        image.close()
                        vm.process(bitmap, SystemClock.elapsedRealtime() - t0)
                    }

                    override fun onError(exception: ImageCaptureException) {
                        vm.onError("촬영 실패: ${exception.message}")
                    }
                },
            )
        }
    }

    // Volume keys act as a shutter while the camera is showing.
    DisposableEffect(Unit) {
        ShutterKey.enabled = true
        onDispose { ShutterKey.enabled = false }
    }
    LaunchedEffect(Unit) { ShutterKey.events.collect { if (!showHistory && !showSettings) shoot.value() } }

    Box(Modifier.fillMaxSize()) {
        AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())

        // Focus ring
        focusPoint?.let { p ->
            val alpha = focusAnim.value
            if (alpha > 0f) {
                Canvas(Modifier.fillMaxSize()) {
                    drawCircle(Color.White.copy(alpha = alpha), radius = 36.dp.toPx(), center = p, style = Stroke(2.dp.toPx()))
                }
            }
        }

        // Top bar
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { flashOn = !flashOn }) {
                Icon(
                    if (flashOn) Icons.Filled.FlashOn else Icons.Filled.FlashOff,
                    contentDescription = "플래시",
                    tint = Color.White,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Current output mode badge; tap to change.
                Text(
                    when (settings.output) {
                        OutputMode.RESULT -> "결과 보기"
                        OutputMode.AUTO_COPY -> "바로 복사"
                        OutputMode.APP -> "${settings.targetLabel ?: "앱"}(으)로 보내기"
                    } + if (settings.language == OcrLanguage.ENGLISH) " · 영문" else "",
                    color = Color.White,
                    fontSize = 12.sp,
                    modifier = Modifier.background(Color(0x88000000), RoundedCornerShape(12.dp))
                        .clickable { showSettings = true }
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                )
                IconButton(onClick = { showSettings = true }) {
                    Icon(Icons.Filled.Settings, contentDescription = "설정", tint = Color.White)
                }
            }
        }

        // Background reads in progress (quick modes): the camera stays usable meanwhile.
        val pending by vm.pending.collectAsStateWithLifecycle()
        if (pending > 0) {
            Row(
                Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 60.dp)
                    .background(Color(0x99000000), RoundedCornerShape(16.dp))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(Modifier.size(14.dp), color = Color.White, strokeWidth = 2.dp)
                Spacer(Modifier.size(8.dp))
                Text(if (pending == 1) "읽는 중…" else "읽는 중… ${pending}장", color = Color.White, fontSize = 12.sp)
            }
        }

        // Shutter
        Box(
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 32.dp)
                .size(76.dp)
                .border(4.dp, Color.White, CircleShape)
                .padding(6.dp)
                .background(if (busy) Color.Gray else Color.White, CircleShape)
                .clickable(enabled = !busy) { shoot.value() },
        )
        // Gallery (left) and history (right) beside the shutter
        Row(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding()
                .padding(start = 32.dp, end = 32.dp, bottom = 44.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            IconButton(
                onClick = { pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                modifier = Modifier.background(Color(0x66000000), CircleShape),
            ) { Icon(Icons.Filled.PhotoLibrary, contentDescription = "갤러리에서 불러오기", tint = Color.White) }
            IconButton(
                onClick = { showHistory = true },
                modifier = Modifier.background(Color(0x66000000), CircleShape),
            ) { Icon(Icons.Filled.History, contentDescription = "최근 기록", tint = Color.White) }
        }

        when (val s = state) {
            OcrUiState.Processing -> Box(Modifier.fillMaxSize().background(Color(0x66000000))) {
                BackHandler(onBack = vm::cancel)
                Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(12.dp))
                    Text("글자 읽는 중…", color = Color.White)
                    Spacer(Modifier.height(16.dp))
                    OutlinedButton(onClick = vm::cancel) { Text("취소", color = Color.White) }
                }
            }
            is OcrUiState.Done -> {
                BackHandler(onBack = vm::reset)
                ResultScreen(
                    s,
                    vm.modelLoadMs,
                    onRetake = vm::reset,
                    onTextUsed = { vm.updateHistoryText(s.historyId, it) },
                )
            }
            is OcrUiState.Error -> {
                BackHandler(onBack = vm::reset)
                Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                        .navigationBarsPadding().padding(20.dp),
                ) {
                    Text("오류: ${s.message}", color = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = vm::reset, modifier = Modifier.fillMaxWidth()) { Text("다시 찍기") }
                }
            }
            OcrUiState.Idle -> Unit
        }

        if (showHistory) HistoryScreen(vm, historyItems, onClose = { showHistory = false })
        if (showSettings) SettingsScreen(settings, onChange = vm::updateSettings, onClose = { showSettings = false })
        if (!settings.onboarded) Onboarding(onDone = { vm.updateSettings { it.copy(onboarded = true) } })
    }
}

private fun ImageProxy.toUprightBitmap(): Bitmap {
    val bm = toBitmap()
    val rotation = imageInfo.rotationDegrees
    if (rotation == 0) return bm
    val m = Matrix().apply { postRotate(rotation.toFloat()) }
    return Bitmap.createBitmap(bm, 0, 0, bm.width, bm.height, m, true).also { if (it !== bm) bm.recycle() }
}

@Composable
private fun Onboarding(onDone: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color(0xE6000000)).clickable(onClick = onDone)) {
        Column(Modifier.align(Alignment.Center).padding(32.dp)) {
            Text("스냅텍스트", color = Color.White, fontSize = 28.sp)
            Spacer(Modifier.height(20.dp))
            listOf(
                "찍으면 바로 글자를 읽어요. 인터넷 없이 폰 안에서만 처리해요.",
                "화면을 탭하면 초점, 두 손가락으로 확대, 볼륨키로도 찍을 수 있어요.",
                "왼쪽 아래: 갤러리의 사진·스크린샷 불러오기\n오른쪽 아래: 사진과 글자가 함께 저장된 기록",
                "오른쪽 위 설정에서 \"바로 복사\"나 \"지정한 앱으로 보내기\"를 고르면 찍자마자 끝나요.",
                "다른 앱에서 이미지를 공유 → 스냅텍스트로 보내도 읽어줘요.",
            ).forEach {
                Text("•  $it", color = Color.White, modifier = Modifier.padding(vertical = 6.dp))
            }
            Spacer(Modifier.height(24.dp))
            Button(onClick = onDone, modifier = Modifier.fillMaxWidth()) { Text("시작하기") }
        }
    }
}
