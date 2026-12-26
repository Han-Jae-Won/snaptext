package com.snaptext.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.SystemClock
import android.util.Range
import android.util.Size
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.app.Activity
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.ripple
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Brightness6
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FlashOff
import androidx.compose.material.icons.outlined.FlashOn
import androidx.compose.material.icons.outlined.FlashlightOn
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Tag
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.snaptext.ui.theme.AppShape
import com.snaptext.ui.theme.OnCamera
import com.snaptext.ui.theme.PrimaryButton
import com.snaptext.ui.theme.Progress
import com.snaptext.ui.theme.QuietButton
import com.snaptext.ui.theme.QuietMenu
import com.snaptext.ui.theme.Space
import com.snaptext.ui.theme.appTween
import com.snaptext.ui.theme.pressScale
import com.snaptext.DailyTip
import com.snaptext.IncomingFiles
import com.snaptext.LaunchAction
import com.snaptext.OpenLocalDocument
import com.snaptext.OutputMode
import com.snaptext.ShotClock
import com.snaptext.ShotStage
import com.snaptext.ShutterKey
import com.snaptext.ocr.FindResult
import com.snaptext.ocr.LiveCode
import com.snaptext.ocr.LiveScanResult
import com.snaptext.Settings
import com.snaptext.ShareHelper
import com.snaptext.SmartActions
import com.snaptext.ToolUse
import com.snaptext.connectWifi
import android.content.Intent
import android.net.Uri
import com.snaptext.ocr.MlKitOcr
import com.snaptext.ocr.OcrLanguage
import com.snaptext.ocr.Pt
import com.snaptext.ocr.ReadMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

private enum class LightMode {
    OFF,
    FLASH,
    TORCH,
}

@Composable
fun CameraScreen(vm: OcrViewModel = viewModel()) {
    val context = LocalContext.current
    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED,
        )
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { hasPermission = it }
    LaunchedEffect(Unit) {
        val skippingCamera = IncomingFiles.uris.value.isNotEmpty() || LaunchAction.pending.value in setOf(
            LaunchAction.ACTION_OPEN_GALLERY, LaunchAction.ACTION_QUOTES, LaunchAction.ACTION_QUIZ, LaunchAction.ACTION_COUPONS,
        )
        if (!hasPermission && !skippingCamera) launcher.launch(Manifest.permission.CAMERA)
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        CameraContent(
            vm = vm,
            hasPermission = hasPermission,
            onRequestPermission = { launcher.launch(Manifest.permission.CAMERA) },
        )
    }
}

@Composable
private fun CameraContent(
    vm: OcrViewModel,
    hasPermission: Boolean,
    onRequestPermission: () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val state by vm.state.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val historyItems by vm.historyItems.collectAsStateWithLifecycle()
    val pending by vm.pending.collectAsStateWithLifecycle()
    val batchMode by vm.batchMode.collectAsStateWithLifecycle()
    val batchPages by vm.batchPages.collectAsStateWithLifecycle()
    val replacingBatchIndex by vm.replacingBatchIndex.collectAsStateWithLifecycle()
    val removedPages by vm.removedPages.collectAsStateWithLifecycle()
    val handwritingModel by vm.handwritingModel.collectAsStateWithLifecycle()
    val pcGuide by vm.pcGuide.collectAsStateWithLifecycle()
    val backupWork by vm.backupWork.collectAsStateWithLifecycle()
    val pcSent by vm.pcSent.collectAsStateWithLifecycle()

    var lightMode by remember { mutableStateOf(LightMode.OFF) }
    var showExposure by remember { mutableStateOf(false) }
    var exposureRange by remember { mutableStateOf<Range<Int>?>(null) }
    var exposureIndex by remember { mutableIntStateOf(0) }
    var liveScan by remember { mutableStateOf<LiveScanResult?>(null) }
    var showHistory by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    /** The settings were opened to choose the app to send to. */
    var pickTarget by remember { mutableStateOf(false) }
    var showPages by remember { mutableStateOf(false) }
    var finding by remember { mutableStateOf(false) }
    var findWords by remember { mutableStateOf(emptyList<String>()) }
    var findResult by remember { mutableStateOf<FindResult?>(null) }
    // A shelf of "도구" opened from the widget or a reminder, over whatever is on screen.
    var shelf by remember { mutableStateOf<Shelf?>(null) }
    var cameraController by remember { mutableStateOf<LifecycleCameraController?>(null) }

    val pickImage = rememberLauncherForActivityResult(remember { ActivityResultContracts.PickMultipleVisualMedia(MAX_PHOTOS) }) { uris -> vm.processUris(uris) }
    val pickFile = rememberLauncherForActivityResult(OpenLocalDocument()) { uri ->
        if (uri != null) vm.processUri(uri)
    }
    var showSources by remember { mutableStateOf(false) }

    // Handle images and PDFs from other apps ("공유 → 스냅텍스트", "연결 프로그램 → 스냅텍스트").
    val incoming by IncomingFiles.uris.collectAsStateWithLifecycle()
    LaunchedEffect(incoming) {
        if (incoming.isNotEmpty()) {
            val uris = incoming
            IncomingFiles.uris.value = emptyList()
            showHistory = false
            showSettings = false
            finding = false
            shelf = null
            showPages = false
            vm.processUris(uris)
        }
    }

    // Handle Quick Settings tile & launcher shortcut actions.
    val launchAction by LaunchAction.pending.collectAsStateWithLifecycle()
    LaunchedEffect(launchAction) {
        launchAction?.let { action ->
            LaunchAction.pending.value = null
            val opened = when (action) {
                LaunchAction.ACTION_QUOTES -> Shelf.QUOTES
                LaunchAction.ACTION_QUIZ -> Shelf.QUIZ
                LaunchAction.ACTION_COUPONS -> Shelf.COUPON
                else -> null
            }
            shelf = opened
            // A result being worked on stays underneath.
            if (opened != null) return@LaunchedEffect
            showHistory = false
            showSettings = false
            showPages = false
            finding = action == LaunchAction.ACTION_FIND
            vm.reset()
            when (action) {
                LaunchAction.ACTION_OPEN_GALLERY ->
                    pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                LaunchAction.ACTION_QUICK_COPY ->
                    vm.updateSettings { it.copy(output = OutputMode.AUTO_COPY) }
                LaunchAction.ACTION_SCAN, LaunchAction.ACTION_FIND -> Unit
            }
        }
    }

    val mainExecutor = remember(context) { ContextCompat.getMainExecutor(context) }
    val captureExecutor = remember { Dispatchers.Default.asExecutor() }
    val busy = state is OcrUiState.Processing
    val cameraFree = hasPermission && state is OcrUiState.Idle && !showHistory && !showSettings && !showPages && shelf == null
    val findActive = cameraFree && finding
    val cameraVisible = cameraFree && !finding
    val liveScanActive = cameraVisible && (settings.livePreview || settings.autoCapture) && (batchMode || settings.outputNow != OutputMode.PHOTO_SHARE)

    // The first photo says enough: the hint on the camera does not come back after it.
    val started = pending > 0 || state !is OcrUiState.Idle
    LaunchedEffect(started) {
        if (started && !settings.onboarded) vm.updateSettings { it.copy(onboarded = true) }
    }

    LaunchedEffect(liveScanActive) {
        if (!liveScanActive) liveScan = null
    }
    LaunchedEffect(findActive) {
        if (!findActive) findResult = null
    }

    val surfaceIsLight = MaterialTheme.colorScheme.surface.luminance() > 0.5f
    val overSurface = state is OcrUiState.Done || state is OcrUiState.BatchDone || showHistory || showSettings || showPages || shelf != null
    SystemBarIcons(darkIcons = surfaceIsLight && overSurface)

    val output = settings.outputNow
    /** "글자 없이 사진만 공유" reads nothing, unless several photos are being joined. */
    val readsText = batchMode || output != OutputMode.PHOTO_SHARE
    fun chooseOutput(mode: OutputMode) {
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        if (settings.privateMode && mode != OutputMode.RESULT) {
            // The one chosen before comes back when it is switched off.
            Toast.makeText(context, "기록 안 남기기를 켠 동안에는 글자를 먼저 보여 줘요.", Toast.LENGTH_SHORT).show()
            return
        }
        if (mode == OutputMode.APP && settings.targetPackage.isNullOrEmpty()) {
            Toast.makeText(context, "보낼 앱을 먼저 골라 주세요.", Toast.LENGTH_SHORT).show()
            pickTarget = true
            showSettings = true
            return
        }
        // Photos that are being joined always end on a result.
        if (batchMode) vm.toggleBatchMode()
        if (mode != output) vm.updateSettings { it.copy(output = mode) }
    }

    fun setPrivate(on: Boolean) {
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        vm.updateSettings { it.copy(privateMode = on) }
    }

    fun toggleBatch() {
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        vm.toggleBatchMode()
    }

    fun setTagsOnly(on: Boolean) {
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        vm.updateSettings { it.copy(tagsOnly = on) }
    }

    fun setReadMode(mode: ReadMode) {
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        vm.updateSettings { it.copy(readMode = mode) }
    }

    val scope = rememberCoroutineScope()
    val flash = remember { Animatable(0f) }

    var autoShot by remember { mutableStateOf(false) }
    val shoot = rememberUpdatedState {
        val activeController = cameraController
        if (activeController != null && !busy && state !is OcrUiState.Done && state !is OcrUiState.BatchDone) {
            val isAuto = autoShot
            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            scope.launch {
                flash.snapTo(0.4f)
                flash.animateTo(0f, appTween())
            }
            val clock = ShotClock()
            vm.onCaptureStarted()
            activeController.takePicture(
                captureExecutor,
                object : ImageCapture.OnImageCapturedCallback() {
                    override fun onCaptureSuccess(image: ImageProxy) {
                        val bitmap = try {
                            image.toUprightBitmap()
                        } catch (t: Throwable) {
                            mainExecutor.execute { vm.onError("이미지 처리 실패: ${t.message ?: t.javaClass.simpleName}") }
                            return
                        } finally {
                            image.close()
                        }
                        clock.lap(ShotStage.SHOOT)
                        mainExecutor.execute { vm.process(bitmap, auto = isAuto, clock = clock) }
                    }

                    override fun onError(exception: ImageCaptureException) {
                        mainExecutor.execute { vm.onError("촬영 실패: ${exception.message}") }
                    }
                },
            )
        }
    }

    // The last QR code seen stays tappable for a few seconds, so the pill does not flicker.
    var shownCode by remember { mutableStateOf<LiveCode?>(null) }
    LaunchedEffect(liveScan?.codes?.firstOrNull()?.value, liveScanActive) {
        val code = liveScan?.codes?.firstOrNull()
        if (!liveScanActive) {
            shownCode = null
        } else if (code != null) {
            shownCode = code
        } else if (shownCode != null) {
            kotlinx.coroutines.delay(3000)
            shownCode = null
        }
    }
    // "컴퓨터로 보내기" with no PC page open yet, or "다른 PC 연결": the address and code stay up until closed.
    if (pcGuide) {
        AlertDialog(
            onDismissRequest = vm::dismissPcGuide,
            title = { Text("컴퓨터에서 이 주소를 열어 주세요") },
            text = { PcLinkInfo() },
            confirmButton = { QuietButton(onClick = vm::dismissPcGuide) { Text("닫기") } },
        )
    }
    // A QR link opens only after the full address is shown and confirmed.
    var confirmUrl by remember { mutableStateOf<String?>(null) }
    confirmUrl?.let { url ->
        AlertDialog(
            onDismissRequest = { confirmUrl = null },
            title = { Text("이 주소를 열까요?") },
            text = {
                Column {
                    Text(com.snaptext.ocr.qrLinkHost(url).orEmpty(), fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Text(url, style = MaterialTheme.typography.bodyMedium)
                    com.snaptext.ocr.qrLinkWarning(url)?.let {
                        Spacer(Modifier.height(8.dp))
                        Text(it, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                    }
                }
            },
            confirmButton = {
                PrimaryButton(onClick = {
                    confirmUrl = null
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }.onFailure { ShareHelper.copyToClipboard(context, url, "링크를 복사했어요.") }
                }) { Text("열기") }
            },
            dismissButton = {
                QuietButton(onClick = {
                    confirmUrl = null
                    ShareHelper.copyToClipboard(context, url, "링크를 복사했어요.")
                }) { Text("복사만") }
            },
        )
    }
    fun openLiveCode(code: LiveCode) {
        when (code.kind) {
            LiveCode.Kind.URL -> confirmUrl = code.value
            LiveCode.Kind.WIFI -> SmartActions.connectWifi(context, code.ssid, code.password.orEmpty())
            LiveCode.Kind.TEXT -> ShareHelper.copyToClipboard(context, code.value, "복사했어요 · ${code.value.take(30)}")
        }
    }

    // Auto capture: once text is found and the frame holds still for about a second, take the shot.
    // After an auto shot, wait until the scene changes (or text leaves the frame) before the next one.
    val autoActive = settings.autoCapture && liveScanActive
    var autoStable by remember { mutableIntStateOf(0) }
    var autoPrev by remember { mutableStateOf<ScanSig?>(null) }
    var autoShotSig by remember { mutableStateOf<ScanSig?>(null) }
    LaunchedEffect(liveScan, autoActive) {
        if (!autoActive) {
            autoStable = 0
            autoPrev = null
            return@LaunchedEffect
        }
        val scan = liveScan ?: return@LaunchedEffect
        val sig = scan.signature()
        if (sig == null) {
            autoStable = 0
            autoPrev = null
            autoShotSig = null
            return@LaunchedEffect
        }
        val shot = autoShotSig
        if (shot != null) {
            if (sig.near(shot, 0.12f)) {
                autoPrev = sig
                return@LaunchedEffect
            }
            autoShotSig = null
        }
        val prev = autoPrev
        autoPrev = sig
        autoStable = if (prev != null && sig.near(prev, 0.02f)) autoStable + 1 else 0
        if (autoStable >= AUTO_STABLE_SCANS) {
            autoStable = 0
            autoShotSig = sig
            autoShot = true
            shoot.value()
            autoShot = false
        }
    }

    // A blurry automatic shot was dropped: arm auto capture again for the same scene.
    LaunchedEffect(Unit) {
        vm.retake.collect {
            autoShotSig = null
            autoStable = 0
        }
    }

    // 또박이 comes once a day, a moment after the camera is there, and leaves as soon as a photo is taken or
    // another screen opens. Gone within five seconds, it was hardly read, so it comes back, up to three times.
    var today by remember { mutableStateOf(LocalDate.now()) }
    LifecycleResumeEffect(Unit) {
        today = LocalDate.now()
        onPauseOrDispose {}
    }
    var tip by remember { mutableStateOf<DailyTip?>(null) }
    var tipTries by remember { mutableIntStateOf(0) }
    var tipGreets by remember { mutableStateOf(false) }
    fun tipTold(told: DailyTip) = vm.updateSettings { it.copy(tipDay = today.toString(), lastTip = told.name) }
    val tipWelcome = cameraVisible && settings.onboarded && settings.dailyTip && batchPages.isEmpty() && pending == 0
    LaunchedEffect(tipWelcome, today) {
        if (!tipWelcome) {
            tip = null
        } else if (DailyTip.due(settings, today)) {
            kotlinx.coroutines.delay(800)
            val last = DailyTip.named(settings.lastTip)
            val next = DailyTip.next(last, ToolUse.get(context).counts.value.keys)
            tipGreets = settings.lastTip == null
            tip = next
            tipTries++
            if (tipTries < 3) kotlinx.coroutines.delay(5000)
            if (tip == next) {
                tipTold(next)
                tipTries = 0
            }
        }
    }

    // Volume keys act as a shutter while the camera is showing.
    val canShootByKey by rememberUpdatedState(cameraVisible)
    DisposableEffect(hasPermission) {
        ShutterKey.enabled = hasPermission
        onDispose { ShutterKey.enabled = false }
    }
    LaunchedEffect(Unit) { ShutterKey.events.collect { if (canShootByKey) shoot.value() } }

    Box(Modifier.fillMaxSize()) {
        if (hasPermission) {
            CameraPreviewLayer(
                lightMode = lightMode,
                torchAllowed = cameraFree,
                exposureIndex = exposureIndex,
                liveScanActive = liveScanActive,
                liveScanIntervalMs = if (settings.autoCapture) LIVE_SCAN_INTERVAL_AUTO_MS else LIVE_SCAN_INTERVAL_PREVIEW_MS,
                language = settings.language,
                findPage = settings.straightenPage,
                liveScan = liveScan,
                onLiveScan = { liveScan = it },
                findWords = if (findActive) findWords else null,
                onFound = { findResult = it },
                onExposureRangeChanged = { range ->
                    exposureRange = range
                    if (range != null) exposureIndex = exposureIndex.coerceIn(range.lower, range.upper)
                },
                onControllerChanged = { cameraController = it },
            )
        } else {
            Column(
                Modifier.align(Alignment.Center).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("문서를 찍으려면 카메라 권한이 필요해요.", color = Color.White)
                Spacer(Modifier.height(12.dp))
                PrimaryButton(onClick = onRequestPermission) { Text("권한 허용") }
            }
        }

        if (findActive) {
            FindLayer(
                result = findResult,
                saved = settings.findWords,
                onSaved = { words -> vm.updateSettings { it.copy(findWords = words) } },
                onWords = { findWords = it; findResult = null },
                torchOn = lightMode == LightMode.TORCH,
                onTorch = { lightMode = if (lightMode == LightMode.TORCH) LightMode.OFF else LightMode.TORCH },
                onClose = { finding = false },
            )
        }

        // Top bar: a small title, then the quiet actions
        if (!findActive) Column(
            Modifier.fillMaxWidth().background(OnCamera.shade).statusBarsPadding()
                .padding(start = Space.edge, end = 8.dp, top = 4.dp, bottom = 4.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (settings.language == OcrLanguage.ENGLISH) "스냅텍스트 · 영문" else "스냅텍스트",
                    color = OnCamera.ink,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (hasPermission) {
                    LightButton(lightMode, onChange = { lightMode = it })
                }
                CameraMenu(
                    settings = settings,
                    output = if (batchMode) null else output,
                    readsText = readsText,
                    onFind = if (hasPermission) ({ finding = true }) else null,
                    onTagsOnly = ::setTagsOnly,
                    onReadMode = ::setReadMode,
                    onExposure = if (hasPermission && exposureRange != null) ({ showExposure = true }) else null,
                    onOutput = ::chooseOutput,
                    onSettings = { showSettings = true },
                )
            }

            // Compact exposure compensation slider
            val range = exposureRange
            if (hasPermission && showExposure && range != null) {
                Row(
                    Modifier.fillMaxWidth()
                        .padding(end = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("밝기", color = Color.White, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.width(8.dp))
                    Slider(
                        value = exposureIndex.toFloat(),
                        onValueChange = { exposureIndex = it.roundToInt().coerceIn(range.lower, range.upper) },
                        valueRange = range.lower.toFloat()..range.upper.toFloat(),
                        colors = SliderDefaults.colors(
                            thumbColor = OnCamera.ink,
                            activeTrackColor = OnCamera.ink,
                            inactiveTrackColor = OnCamera.ink.copy(alpha = 0.3f),
                        ),
                        modifier = Modifier.weight(1f),
                    )
                    QuietButton(onClick = { exposureIndex = 0 }, color = OnCamera.ink) {
                        Text("0", style = MaterialTheme.typography.bodySmall)
                    }
                    IconButton(onClick = { showExposure = false }) {
                        Icon(Icons.Outlined.Close, contentDescription = "밝기 조절 닫기", tint = OnCamera.ink, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }

        // Status pill: background OCR progress, a QR code to open, or live preview line count
        val liveCount = liveScan?.boxes?.size ?: 0
        val liveCode = shownCode
        if (pending > 0) {
            Row(
                Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 72.dp)
                    .background(OnCamera.shade, AppShape)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Progress(size = 16.dp, color = OnCamera.ink)
                Spacer(Modifier.size(8.dp))
                val pendingText = if (!batchMode && settings.outputNow == OutputMode.PHOTO_SHARE) {
                    "사진 준비 중…"
                } else if (pending == 1) {
                    "읽는 중…"
                } else {
                    "읽는 중… ${pending}장"
                }
                Text(pendingText, color = Color.White, style = MaterialTheme.typography.bodySmall)
            }
        } else if (liveScanActive && liveCode != null && !showExposure) {
            // A QR code or barcode in view: one tap opens the link, joins the Wi-Fi or copies the text.
            Row(
                Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 72.dp)
                    .clip(AppShape)
                    .background(Color.White)
                    .clickable { openLiveCode(liveCode) }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.QrCode2, contentDescription = null, tint = Color.Black, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(liveCode.label, color = Color.Black, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
            }
        } else if (liveScanActive && liveCount > 0 && !showExposure) {
            Text(
                if (autoActive && autoStable > 0) "그대로 계세요… 자동으로 찍어요" else "글자 ${liveCount}줄 감지됨",
                color = OnCamera.ink,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 72.dp)
                    .background(OnCamera.shade, AppShape)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }

        // A short dip to black says the shot was taken
        if (flash.value > 0f) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = flash.value)))
        }

        // Three switches over the shutter, all off at first
        if (hasPermission && !findActive) {
            Column(
                Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 124.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                tip?.let { told ->
                    DailyTipCard(
                        told,
                        Modifier.padding(start = 12.dp, end = Space.edge),
                        greeting = DailyTip.HELLO.takeIf { tipGreets },
                        onClose = { tip = null; tipTries = 0; tipTold(told) },
                    )
                }
                // Photos of "여러 장" so far, or the way back for those just taken out.
                removedPages?.takeIf { !showPages }?.let {
                    UndoNotice("모은 사진 ${it.count}장을 뺐어요", onUndo = vm::undoRemovePages, modifier = Modifier.padding(horizontal = Space.edge))
                }
                replacingBatchIndex?.let { replaceIdx ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${replaceIdx + 1}번째 장을 바꿀 사진을 찍거나 고르세요",
                            color = OnCamera.ink,
                            style = MaterialTheme.typography.bodySmall,
                        )
                        QuietButton(onClick = vm::cancelReplaceBatchPage, color = OnCamera.ink) { Text("취소") }
                    }
                }
                if (batchPages.isNotEmpty()) {
                    Row(Modifier.background(OnCamera.shade, AppShape).padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        QuietButton(onClick = { showPages = true }, color = OnCamera.ink) { Text("모은 ${batchPages.size}장") }
                        QuietButton(onClick = vm::finishBatch, color = OnCamera.ink) { Text("한 번에 보기", fontWeight = FontWeight.Bold) }
                        IconButton(onClick = vm::clearBatch) {
                            Icon(Icons.Outlined.Close, contentDescription = "모은 사진 비우기", tint = Color.White)
                        }
                    }
                }
                if (!settings.onboarded) {
                    Text(
                        "문서를 찍으면 글자로 바꿔 드려요",
                        color = OnCamera.ink,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.background(OnCamera.shade, AppShape).padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }
                // What was chosen under "더 하기" and changes what a photo does.
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!batchMode) when (output) {
                        OutputMode.RESULT -> Unit
                        OutputMode.AUTO_COPY -> CameraPill("찍으면 바로 복사", "바로 복사 끄기", onClear = { chooseOutput(OutputMode.RESULT) })
                        OutputMode.APP -> CameraPill("찍으면 ${settings.targetLabel ?: "고른 앱"}에 보내기", "바로 보내기 끄기", onClear = { chooseOutput(OutputMode.RESULT) })
                        OutputMode.PHOTO_SHARE -> CameraPill("글자 없이 사진만 공유", "사진만 공유 끄기", onClear = { chooseOutput(OutputMode.RESULT) })
                    }
                    if (readsText && settings.tagsOnly) CameraPill("# 태그만", "태그만 뽑기 끄기", onClear = { setTagsOnly(false) })
                    if (readsText && settings.readMode == ReadMode.PRINT) CameraPill("인쇄 글자만", "알아서 읽기로 바꾸기", onClear = { setReadMode(ReadMode.AUTO) })
                }
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (readsText) {
                        val handwriting = settings.readMode == ReadMode.HANDWRITING
                        CameraSwitch("손글씨", handwriting) { setReadMode(if (it) ReadMode.HANDWRITING else ReadMode.AUTO) }
                    }
                    CameraSwitch(if (settings.privateMode) "기록 안 남김" else "기록 안 남기기", settings.privateMode, ::setPrivate)
                    CameraSwitch("여러 장", batchMode) { toggleBatch() }
                }
            }
        }

        // Shutter
        if (hasPermission && !findActive) {
            val source = remember { MutableInteractionSource() }
            Box(
                Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 32.dp)
                    .size(76.dp)
                    .pressScale(source)
                    .border(3.dp, Color.White, CircleShape)
                    .padding(8.dp)
                    .clip(CircleShape)
                    .background(if (busy) Color.Gray else MaterialTheme.colorScheme.primary)
                    .clickable(
                        interactionSource = source,
                        indication = ripple(),
                        enabled = !busy,
                        onClickLabel = "촬영",
                        role = Role.Button,
                    ) { shoot.value() },
            )
        }
        // Photos on the phone (left) and the records (right) beside the shutter
        if (!findActive) Row(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding()
                .padding(start = 28.dp, end = 28.dp, bottom = 34.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Box {
                SideButton(
                    icon = Icons.Outlined.PhotoLibrary,
                    label = "불러오기",
                    description = "사진이나 PDF 불러오기",
                    onClick = { showSources = true },
                )
                QuietMenu(expanded = showSources, onDismissRequest = { showSources = false }) {
                    DropdownMenuItem(
                        text = { Text("갤러리 사진") },
                        leadingIcon = { Icon(Icons.Outlined.PhotoLibrary, contentDescription = null) },
                        onClick = {
                            showSources = false
                            pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("PDF · 파일") },
                        leadingIcon = { Icon(Icons.Outlined.PictureAsPdf, contentDescription = null) },
                        onClick = {
                            showSources = false
                            pickFile.launch(arrayOf("application/pdf", "image/*"))
                        },
                    )
                }
            }
            SideButton(icon = Icons.Outlined.History, label = "기록", description = "최근 기록", onClick = { showHistory = true })
        }

        when (val s = state) {
            is OcrUiState.Processing -> Box(Modifier.fillMaxSize().background(Color(0x66000000))) {
                BackHandler(onBack = vm::cancel)
                val photo = s.photo
                if (photo != null) {
                    val image = remember(photo) { photo.asImageBitmap() }
                    Image(
                        image,
                        contentDescription = null,
                        contentScale = if (s.fill) ContentScale.Crop else ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().background(Color.Black),
                    )
                }
                Row(
                    Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 40.dp)
                        .background(OnCamera.shade, AppShape)
                        .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Progress(size = 16.dp, color = OnCamera.ink)
                    Spacer(Modifier.width(12.dp))
                    Text((if (s.handwriting) "손글씨로 다시 읽는 중…" else "글자 읽는 중…") + if (s.pages > 0) " ${s.page}/${s.pages}쪽" else "", color = Color.White, style = MaterialTheme.typography.bodyMedium)
                    QuietButton(onClick = vm::cancel, color = OnCamera.ink) { Text("취소", fontWeight = FontWeight.Bold) }
                }
            }
            is OcrUiState.Done -> {
                BackHandler(onBack = vm::reset)
                LaunchedEffect(s.clock) {
                    // Two frames on, the result has been drawn.
                    repeat(2) { withFrameNanos {} }
                    vm.shotShown(s.clock)
                }
                ResultScreen(
                    s = s,
                    initialMergeParagraphs = settings.mergeParagraphs,
                    onRetake = vm::reset,
                    onPickFromGallery = {
                        pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    onReRecognize = vm::reRecognize,
                    onUseOriginal = vm::readOriginal,
                    handwritingModel = handwritingModel,
                    onDownloadHandwriting = vm::downloadHandwriting,
                    onCancelHandwritingDownload = vm::cancelHandwritingDownload,
                    handwritingOfferClosed = settings.handwritingOfferClosed,
                    onCloseHandwritingOffer = { vm.updateSettings { it.copy(handwritingOfferClosed = true) } },
                    onTextUsed = { vm.updateHistoryText(s.historyId, it) },
                    onAwaitHistorySave = { vm.awaitHistorySave(s.historyId) },
                    onSendToPc = vm::sendToPc,
                    returnAfterSend = settings.returnAfterSend,
                    onReadBoard = { vm.readBoard(s.photo, it, s.language) },
                    onKeepRedactedOnly = { redacted, maskedText ->
                        vm.replaceHistoryWithRedacted(s.historyId, redacted, maskedText)
                    },
                    records = historyItems,
                    onSent = { vm.shotUsed(s.clock) },
                )
            }
            is OcrUiState.BatchDone -> {
                BackHandler(onBack = vm::reset)
                BatchResultScreen(
                    s = s,
                    onClose = vm::reset,
                    onTextUsed = { vm.updateHistoryText(s.historyId, it) },
                    onSendToPc = vm::sendToPc,
                    onMovePage = vm::moveBatchResultPage,
                    onAddPage = { vm.reopenBatchForAddMore(s) },
                )
            }
            is OcrUiState.Error -> {
                BackHandler(onBack = vm::reset)
                Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
                        .navigationBarsPadding().padding(Space.edge),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val ink = MaterialTheme.colorScheme.onSurface
                        Icon(Icons.Outlined.ErrorOutline, contentDescription = null, tint = ink)
                        Spacer(Modifier.width(12.dp))
                        Text("오류: ${s.message}", color = ink, style = MaterialTheme.typography.bodyLarge)
                    }
                    Spacer(Modifier.height(16.dp))
                    PrimaryButton(onClick = vm::reset, modifier = Modifier.fillMaxWidth()) { Text("다시 찍기") }
                }
            }
            OcrUiState.Idle -> Unit
        }

        AnimatedVisibility(showHistory, enter = EnterTransition.None, exit = fadeOut(appTween())) {
            HistoryScreen(
                vm = vm,
                items = historyItems,
                askLimit = !settings.historyLimitChosen,
                onReopen = { item ->
                    showHistory = false
                    vm.openHistoryInResult(item)
                },
                onClose = { showHistory = false },
            )
        }
        AnimatedVisibility(showSettings, enter = EnterTransition.None, exit = fadeOut(appTween())) {
            SettingsScreen(
                settings,
                onChange = vm::updateSettings,
                handwritingModel = handwritingModel,
                onDownloadHandwriting = vm::downloadHandwriting,
                onCancelHandwritingDownload = vm::cancelHandwritingDownload,
                onDeleteHandwriting = vm::deleteHandwriting,
                records = historyItems.count { !it.pinned },
                onHistoryLimit = vm::setHistoryLimit,
                backupWork = backupWork,
                onSaveBackup = vm::saveBackup,
                onRestoreBackup = vm::restoreBackup,
                pickTarget = pickTarget,
                onTrySample = {
                    showSettings = false
                    pickTarget = false
                    vm.openSampleDocument()
                },
                onClose = { showSettings = false; pickTarget = false },
            )
        }
        if (showPages) {
            // The last page was taken out: the camera offers to put it back.
            LaunchedEffect(batchPages.isEmpty()) { if (batchPages.isEmpty()) showPages = false }
            BatchPagesScreen(
                pages = batchPages,
                onMove = vm::moveBatchPage,
                onRemove = vm::removeBatchPage,
                onReplace = { index ->
                    showPages = false
                    vm.startReplaceBatchPage(index)
                },
                removed = removedPages?.count ?: 0,
                onUndoRemove = vm::undoRemovePages,
                onFinish = { showPages = false; vm.finishBatch() },
                onClose = { showPages = false },
            )
        }
        shelf?.let { CollectionScreen(start = it, onClose = { shelf = null }) }
        pcSent?.let { sent ->
            LaunchedEffect(sent.id) {
                kotlinx.coroutines.delay(5000)
                vm.dismissPcSent()
            }
            PcSentNotice(
                pcs = sent.pcs,
                onAddPc = vm::showPcGuide,
                modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 72.dp),
            )
        }
    }
}

private fun ImageProxy.toUprightBitmap(): Bitmap {
    val bm = toBitmap()
    val rotation = imageInfo.rotationDegrees
    if (rotation == 0) return bm
    val m = Matrix().apply { postRotate(rotation.toFloat()) }
    // A quarter turn moves whole pixels, so nothing needs smoothing.
    return Bitmap.createBitmap(bm, 0, 0, bm.width, bm.height, m, false).also { if (it !== bm) bm.recycle() }
}

@SuppressLint("ClickableViewAccessibility")
@Composable
private fun CameraPreviewLayer(
    lightMode: LightMode,
    torchAllowed: Boolean,
    exposureIndex: Int,
    liveScanActive: Boolean,
    liveScanIntervalMs: Long,
    language: OcrLanguage,
    findPage: Boolean,
    liveScan: LiveScanResult?,
    onLiveScan: (LiveScanResult?) -> Unit,
    /** Words to look for in the live picture, or null when "글자 찾기" is closed. */
    findWords: List<String>?,
    onFound: (FindResult) -> Unit,
    onExposureRangeChanged: (Range<Int>?) -> Unit,
    onControllerChanged: (LifecycleCameraController?) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val mainExecutor = remember(context) { ContextCompat.getMainExecutor(context) }
    val analysisExecutor = remember { Dispatchers.Default.asExecutor() }
    var focusPoint by remember { mutableStateOf<Offset?>(null) }
    val focusAnim = remember { Animatable(0f) }

    val latestLang by rememberUpdatedState(language)
    val latestFindPage by rememberUpdatedState(findPage)
    val latestIntervalMs by rememberUpdatedState(liveScanIntervalMs)
    val latestOnLiveScan by rememberUpdatedState(onLiveScan)
    val latestFindWords by rememberUpdatedState(findWords)
    val latestOnFound by rememberUpdatedState(onFound)
    val latestOnExposureRange by rememberUpdatedState(onExposureRangeChanged)
    val latestTorchOn by rememberUpdatedState(torchAllowed && lightMode == LightMode.TORCH)

    // LifecycleCameraController gives tap-to-focus and pinch-to-zoom on the PreviewView for free.
    val controller = remember {
        LifecycleCameraController(context).apply {
            setEnabledUseCases(CameraController.IMAGE_CAPTURE or CameraController.IMAGE_ANALYSIS)
            imageCaptureMode = ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY
            imageCaptureResolutionSelector = ResolutionSelector.Builder()
                .setResolutionStrategy(
                    ResolutionStrategy(Size(4032, 3024), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER),
                )
                .build()
            imageAnalysisBackpressureStrategy = ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST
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

    DisposableEffect(lifecycleOwner, controller) {
        controller.bindToLifecycle(lifecycleOwner)
        onControllerChanged(controller)
        controller.initializationFuture.addListener(
            {
                val exp = controller.cameraInfo?.exposureState
                val range = if (exp != null && exp.isExposureCompensationSupported) {
                    exp.exposureCompensationRange.takeIf { it.lower < it.upper }
                } else null
                latestOnExposureRange(range)
                runCatching { controller.enableTorch(latestTorchOn) }
            },
            mainExecutor,
        )
        onDispose {
            controller.clearImageAnalysisAnalyzer()
            onControllerChanged(null)
            controller.unbind()
        }
    }

    LaunchedEffect(lightMode, torchAllowed) {
        controller.imageCaptureFlashMode = if (lightMode == LightMode.FLASH) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF
        runCatching { controller.enableTorch(torchAllowed && lightMode == LightMode.TORCH) }
    }

    LaunchedEffect(exposureIndex) {
        runCatching { controller.cameraControl?.setExposureCompensationIndex(exposureIndex) }
    }

    DisposableEffect(controller, liveScanActive) {
        if (!liveScanActive) {
            controller.clearImageAnalysisAnalyzer()
            onDispose {}
        } else {
            val busy = AtomicBoolean(false)
            val lastRunMs = AtomicLong(0L)
            controller.setImageAnalysisAnalyzer(analysisExecutor) { image ->
                val now = SystemClock.elapsedRealtime()
                if (now - lastRunMs.get() < latestIntervalMs || !busy.compareAndSet(false, true)) {
                    image.close()
                    return@setImageAnalysisAnalyzer
                }
                lastRunMs.set(now)
                val rotation = image.imageInfo.rotationDegrees
                val bm = try {
                    image.toBitmap()
                } catch (_: Throwable) {
                    busy.set(false)
                    return@setImageAnalysisAnalyzer
                } finally {
                    image.close()
                }
                MlKitOcr.detectLiveAsync(
                    bitmap = bm,
                    rotationDegrees = rotation,
                    lang = latestLang,
                    findPage = latestFindPage,
                    onResult = { scan -> mainExecutor.execute { latestOnLiveScan(scan) } },
                    onComplete = { busy.set(false) },
                )
            }
            onDispose { controller.clearImageAnalysisAnalyzer() }
        }
    }

    val searching = findWords != null
    DisposableEffect(controller, searching) {
        if (!searching) {
            onDispose {}
        } else {
            // Words on a shelf or a label are small, so more detail than the live outlines need.
            val before = controller.imageAnalysisResolutionSelector
            controller.imageAnalysisResolutionSelector = ResolutionSelector.Builder()
                .setResolutionStrategy(ResolutionStrategy(Size(1440, 1080), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER))
                .build()
            val busy = AtomicBoolean(false)
            controller.setImageAnalysisAnalyzer(analysisExecutor) { image ->
                val words = latestFindWords.orEmpty()
                if (words.isEmpty() || !busy.compareAndSet(false, true)) {
                    image.close()
                    return@setImageAnalysisAnalyzer
                }
                val rotation = image.imageInfo.rotationDegrees
                val bm = try {
                    image.toBitmap()
                } catch (_: Throwable) {
                    busy.set(false)
                    return@setImageAnalysisAnalyzer
                } finally {
                    image.close()
                }
                MlKitOcr.findLiveAsync(
                    bitmap = bm,
                    rotationDegrees = rotation,
                    words = words,
                    // Not when another word was typed meanwhile.
                    onResult = { found -> mainExecutor.execute { if (words == latestFindWords) latestOnFound(found) } },
                    onComplete = { busy.set(false) },
                )
            }
            onDispose {
                controller.clearImageAnalysisAnalyzer()
                controller.imageAnalysisResolutionSelector = before
            }
        }
    }

    LaunchedEffect(focusPoint) {
        if (focusPoint != null) {
            focusAnim.snapTo(1f)
            focusAnim.animateTo(0f, tween(900))
        }
    }

    AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())

    // Live detected text outlines (mapped to PreviewView FILL_CENTER)
    if (liveScanActive && liveScan != null && (liveScan.boxes.isNotEmpty() || liveScan.page != null) && liveScan.imageWidth > 0 && liveScan.imageHeight > 0) {
        Canvas(Modifier.fillMaxSize()) {
            val scale = max(size.width / liveScan.imageWidth, size.height / liveScan.imageHeight)
            val offX = (size.width - liveScan.imageWidth * scale) / 2f
            val offY = (size.height - liveScan.imageHeight * scale) / 2f
            fun outline(pts: List<Pt>) = Path().apply {
                moveTo(offX + pts[0].x * scale, offY + pts[0].y * scale)
                pts.drop(1).forEach { lineTo(offX + it.x * scale, offY + it.y * scale) }
                close()
            }
            liveScan.page?.let { drawPath(outline(it.corners), Color.White, style = Stroke(1.5.dp.toPx())) }
            liveScan.boxes.forEach { box ->
                drawPath(outline(box.corners), Color(0xB3FFFFFF), style = Stroke(1.dp.toPx()))
            }
        }
    }

    // Focus ring
    focusPoint?.let { p ->
        val alpha = focusAnim.value
        if (alpha > 0f) {
            Canvas(Modifier.fillMaxSize()) {
                drawCircle(Color.White.copy(alpha = alpha), radius = 36.dp.toPx(), center = p, style = Stroke(2.dp.toPx()))
            }
        }
    }
}

private const val LIVE_SCAN_INTERVAL_AUTO_MS = 450L
private const val LIVE_SCAN_INTERVAL_PREVIEW_MS = 750L

private const val AUTO_STABLE_SCANS = 2 // consecutive still frames after the first (~1 s at the live-scan pace)

/** Rough fingerprint of what the live scan sees: how many lines and where their centre is (0..1). */
private class ScanSig(val count: Int, val cx: Float, val cy: Float) {
    fun near(o: ScanSig, tol: Float): Boolean =
        abs(cx - o.cx) < tol && abs(cy - o.cy) < tol &&
            abs(count - o.count) <= max(1, (0.25f * max(count, o.count)).toInt())
}

private fun LiveScanResult.signature(): ScanSig? {
    if (boxes.size < 2 || imageWidth <= 0 || imageHeight <= 0) return null
    var sx = 0f
    var sy = 0f
    boxes.forEach { b -> b.corners.forEach { sx += it.x; sy += it.y } }
    val n = boxes.size * 4
    return ScanSig(boxes.size, sx / n / imageWidth, sy / n / imageHeight)
}

/** What is needed now and then. Anything chosen here that changes what a photo does is shown over the shutter. */
@Composable
private fun CameraMenu(
    settings: Settings,
    /** What a photo does now; null while several are being joined. */
    output: OutputMode?,
    readsText: Boolean,
    onFind: (() -> Unit)?,
    onTagsOnly: (Boolean) -> Unit,
    onReadMode: (ReadMode) -> Unit,
    onExposure: (() -> Unit)?,
    onOutput: (OutputMode) -> Unit,
    onSettings: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    @Composable
    fun Item(label: String, icon: ImageVector?, detail: String? = null, chosen: Boolean? = null, onClick: () -> Unit) {
        DropdownMenuItem(
            text = {
                Column {
                    Text(label)
                    if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            leadingIcon = {
                val shown = if (chosen == true) Icons.Outlined.Check else icon
                if (shown != null) Icon(shown, contentDescription = null)
            },
            modifier = if (chosen == null) Modifier else Modifier.semantics { selected = chosen },
            onClick = { open = false; onClick() },
        )
    }
    Box {
        QuietButton(onClick = { open = true }, color = OnCamera.ink) { Text("더 하기", maxLines = 1) }
        QuietMenu(expanded = open, onDismissRequest = { open = false }) {
            if (onFind != null) Item("글자 찾기", Icons.Outlined.Search, "비추는 곳에서 낱말을 찾아요", onClick = onFind)
            if (onExposure != null) Item("밝기 조절", Icons.Outlined.Brightness6, onClick = onExposure)
            if (readsText) {
                Item("# 태그만 뽑기", Icons.Outlined.Tag, chosen = settings.tagsOnly) { onTagsOnly(!settings.tagsOnly) }
                val print = settings.readMode == ReadMode.PRINT
                Item("인쇄 글자만 읽기", Icons.Outlined.Print, chosen = print) { onReadMode(if (print) ReadMode.AUTO else ReadMode.PRINT) }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Text(
                "찍은 뒤에",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 4.dp).semantics { heading() },
            )
            OutputMode.entries.forEach { mode ->
                Item(mode.label, null, if (mode == OutputMode.APP) settings.targetLabel else null, chosen = mode == output) { onOutput(mode) }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Item("설정과 도움말", Icons.Outlined.Settings, onClick = onSettings)
        }
    }
}

/** Off, flash, and a light that stays on, one after the other. */
@Composable
private fun LightButton(mode: LightMode, onChange: (LightMode) -> Unit) {
    IconButton(
        onClick = {
            onChange(
                when (mode) {
                    LightMode.OFF -> LightMode.FLASH
                    LightMode.FLASH -> LightMode.TORCH
                    LightMode.TORCH -> LightMode.OFF
                },
            )
        },
    ) {
        Icon(
            when (mode) {
                LightMode.OFF -> Icons.Outlined.FlashOff
                LightMode.FLASH -> Icons.Outlined.FlashOn
                LightMode.TORCH -> Icons.Outlined.FlashlightOn
            },
            contentDescription = when (mode) {
                LightMode.OFF -> "플래시 꺼짐"
                LightMode.FLASH -> "플래시 켜짐"
                LightMode.TORCH -> "손전등 켜짐"
            },
            tint = OnCamera.ink,
        )
    }
}

/** A switch over the shutter. On is white with a tick, so it does not hang on the colour alone. */
@Composable
private fun CameraSwitch(label: String, on: Boolean, onChange: (Boolean) -> Unit) {
    val ink = if (on) Color.Black else OnCamera.ink
    Row(
        Modifier.clip(AppShape).background(if (on) Color.White else OnCamera.shade)
            .border(1.dp, if (on) Color.White else OnCamera.inkSoft, AppShape)
            .toggleable(value = on, role = Role.Switch, onValueChange = onChange)
            .heightIn(min = 48.dp).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (on) {
            Icon(Icons.Outlined.Check, contentDescription = null, tint = ink, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
        }
        Text(label, color = ink, style = MaterialTheme.typography.bodyMedium, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal, maxLines = 1)
    }
}

/** Says what is set differently from the usual; a tap sets it back. */
@Composable
private fun CameraPill(text: String, clearLabel: String, onClear: () -> Unit) {
    Row(
        Modifier.clip(AppShape).background(OnCamera.shade)
            .clickable(role = Role.Button, onClickLabel = clearLabel, onClick = onClear)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, color = OnCamera.ink, style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.width(8.dp))
        Icon(Icons.Outlined.Close, contentDescription = null, tint = OnCamera.ink, modifier = Modifier.size(16.dp))
    }
}

/** A button beside the shutter, with its name under it. */
@Composable
private fun SideButton(icon: ImageVector, label: String, description: String, onClick: () -> Unit) {
    Column(
        Modifier.clip(AppShape).background(OnCamera.shade)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = description }
            .size(width = 76.dp, height = 72.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, contentDescription = null, tint = OnCamera.ink)
        Spacer(Modifier.height(4.dp))
        Text(label, color = OnCamera.ink, style = MaterialTheme.typography.bodyMedium, maxLines = 1, modifier = Modifier.clearAndSetSemantics {})
    }
}

/** Status/navigation bar icon colour: dark icons over light screens, light icons over the camera. */
@Composable
private fun SystemBarIcons(darkIcons: Boolean) {
    val view = LocalView.current
    if (view.isInEditMode) return
    SideEffect {
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = darkIcons
            isAppearanceLightNavigationBars = darkIcons
        }
    }
}
