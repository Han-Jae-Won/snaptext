package com.snaptext.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.snaptext.BitmapLoader
import com.snaptext.HandwritingModel
import com.snaptext.HistoryItem
import com.snaptext.HistoryStore
import com.snaptext.SettingsRepository
import com.snaptext.ShareHelper
import com.snaptext.ocr.DocumentKind
import com.snaptext.ocr.EngineCompareSummary
import com.snaptext.ocr.EngineComparison
import com.snaptext.ocr.EngineProfile
import com.snaptext.ocr.EngineRunResult
import com.snaptext.ocr.HandwritingOcr
import com.snaptext.ocr.MlKitOcr
import com.snaptext.ocr.OcrLanguage
import com.snaptext.ocr.OfflineOcrEngine
import com.snaptext.ocr.ReadMode
import com.snaptext.ui.theme.AppCard
import com.snaptext.ui.theme.ChoiceChip
import com.snaptext.ui.theme.PrimaryButton
import com.snaptext.ui.theme.Progress
import com.snaptext.ui.theme.QuietButton
import com.snaptext.ui.theme.ScreenSurface
import com.snaptext.ui.theme.ScreenTitle
import com.snaptext.ui.theme.SecondaryButton
import com.snaptext.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Large, easy-to-read text styles (body >= 18sp) requested for this screen.
private val LargeTitle = TextStyle(fontSize = 21.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold)
private val LargeBody = TextStyle(fontSize = 18.sp, lineHeight = 29.sp, fontWeight = FontWeight.Normal)
private val LargeLabel = TextStyle(fontSize = 18.sp, lineHeight = 25.sp, fontWeight = FontWeight.SemiBold)

/**
 * Simple, large-text screen that compares offline Korean OCR engines (ML Kit, PP-OCR, Tesseract4Android)
 * in plain Korean and lets users run the built-in engines on one of their own photos.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OcrEngineCompareScreen(
    historyItems: List<HistoryItem>? = null,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settingsRepo = remember { SettingsRepository.get(context) }
    val settings by settingsRepo.settings.collectAsState()
    val model = remember { HandwritingModel.get(context) }
    val modelState by model.state.collectAsState()
    val handwritingReady = modelState == HandwritingModel.State.Ready

    val loadedItems by produceState<List<HistoryItem>>(historyItems.orEmpty(), historyItems) {
        if (historyItems == null) {
            value = withContext(Dispatchers.IO) { HistoryStore(context).list() }
        } else {
            value = historyItems
        }
    }

    var selectedKind by remember { mutableStateOf(DocumentKind.PRINT) }
    var pickingPhoto by remember { mutableStateOf(false) }
    var running by remember { mutableStateOf(false) }
    var compareError by remember { mutableStateOf<String?>(null) }
    var summary by remember { mutableStateOf<EngineCompareSummary?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }

    if (pickingPhoto) {
        PickRecordScreen(
            title = "비교할 사진을 골라 주세요",
            nothing = "아직 저장된 사진이 없어요. 먼저 카메라로 한 장 찍어 주세요.",
            items = loadedItems,
            needsText = false,
            onPick = { item ->
                pickingPhoto = false
                running = true
                compareError = null
                summary = null
                scope.launch {
                    try {
                        val bitmap = withContext(Dispatchers.IO) { BitmapLoader.decodeDownsampled(item.photo, 2560) }
                        if (bitmap == null) {
                            compareError = "사진 파일을 열지 못했어요. 다른 사진을 골라 주세요."
                            return@launch
                        }
                        try {
                            val results = mutableListOf<EngineRunResult>()
                            val mlResult = MlKitOcr.recognize(
                                src = bitmap,
                                lang = OcrLanguage.KOREAN,
                                mergeParagraphs = settings.mergeParagraphs,
                            )
                            results += EngineComparison.toRunResult(OfflineOcrEngine.ML_KIT, mlResult)

                            val files = model.usableFiles()
                            if (files != null) {
                                val handResult = HandwritingOcr.recognize(
                                    src = bitmap,
                                    files = files,
                                    mergeParagraphs = settings.mergeParagraphs,
                                )
                                results += EngineComparison.toRunResult(OfflineOcrEngine.PPOCR, handResult)
                            }
                            summary = EngineComparison.summarize(results, handwritingReady = files != null)
                        } finally {
                            BitmapLoader.recycleQuietly(bitmap)
                        }
                    } catch (_: Throwable) {
                        compareError = "비교하는 중에 문제가 생겼어요. 다시 시도해 주세요."
                    } finally {
                        running = false
                    }
                }
            },
            onClose = { pickingPhoto = false },
        )
        return
    }

    BackHandler(onBack = onClose)
    val recommendation = remember(selectedKind, handwritingReady) {
        EngineComparison.recommend(selectedKind, handwritingReady)
    }

    ScreenSurface {
        ScreenTitle("오프라인 한글 엔진 비교", onBack = onClose)
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Space.edge, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Intro card
            AppCard {
                Column(Modifier.padding(Space.card), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("문서가 폰 밖으로 나가지 않아요", style = LargeTitle)
                    Text(
                        "오프라인 한글 글자 읽기 엔진 3가지를 쉽게 비교해 내 문서에 맞는 것을 골라 보세요.",
                        style = LargeBody,
                    )
                }
            }

            // 1. Pick document kind -> instant plain-Korean recommendation
            AppCard {
                Column(Modifier.padding(Space.card), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("1. 어떤 문서를 자주 읽나요?", style = LargeTitle)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        DocumentKind.entries.forEach { kind ->
                            ChoiceChip(
                                selected = selectedKind == kind,
                                onClick = { selectedKind = kind },
                                label = { Text(kind.label, style = LargeLabel) },
                            )
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text(recommendation.title, style = LargeLabel, color = MaterialTheme.colorScheme.primary)
                    Text(recommendation.reason, style = LargeBody)
                    recommendation.applyMode?.let { mode ->
                        val isCurrent = settings.readMode == mode
                        PrimaryButton(
                            onClick = {
                                settingsRepo.update { it.copy(readMode = mode) }
                                notice = "기본 읽기를 '${mode.label}'(으)로 바꿨어요."
                            },
                            enabled = !isCurrent,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                        ) {
                            Text(
                                if (isCurrent) "지금 이 설정을 쓰고 있어요" else recommendation.applyLabel ?: "이대로 설정하기",
                                style = LargeLabel,
                            )
                        }
                    }
                    notice?.let { msg ->
                        Text(msg, style = LargeBody, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }

            // 2. Compare on a real saved photo
            AppCard {
                Column(Modifier.padding(Space.card), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("2. 내 사진으로 직접 비교하기", style = LargeTitle)
                    Text(
                        "저장해 둔 사진 한 장을 골라 이 폰에서 바로 읽어 보고 시간과 글자를 견줘요.",
                        style = LargeBody,
                    )
                    SecondaryButton(
                        onClick = { pickingPhoto = true },
                        enabled = !running,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                    ) {
                        Text(if (running) "비교하는 중…" else "기록에서 사진 고르기", style = LargeLabel)
                    }
                    if (running) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Progress(size = 24.dp)
                            Text("인터넷 없이 폰 안에서 읽고 있어요…", style = LargeBody)
                        }
                    }
                    compareError?.let { err ->
                        Text(err, style = LargeBody, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    summary?.let { s ->
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Text(s.verdict, style = LargeLabel, color = MaterialTheme.colorScheme.primary)
                        s.results.forEach { result ->
                            EngineResultBlock(result, isBest = result.engine == s.clearer)
                        }
                        Text(
                            "• Tesseract4Android는 앱 용량과 속도 때문에 이 앱에 넣지 않아 직접 실행은 하지 않아요.",
                            style = LargeBody,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        QuietButton(
                            onClick = {
                                ShareHelper.copyToClipboard(
                                    context,
                                    EngineComparison.buildReport(s),
                                    "비교 결과를 복사했어요.",
                                )
                            },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text("비교 결과 복사하기", style = LargeLabel)
                        }
                    }
                }
            }

            // 3. Engine-by-engine plain-Korean comparison cards
            Text("3. 오프라인 한글 엔진 3종 한눈에 보기", style = LargeTitle, modifier = Modifier.padding(top = 4.dp))
            EngineComparison.profiles.forEach { profile ->
                EngineProfileCard(
                    profile = profile,
                    status = EngineComparison.statusLabel(profile.engine, handwritingReady),
                    currentMode = settings.readMode,
                    handwritingState = modelState,
                    onDownloadHandwriting = { model.download() },
                    onUseMode = { mode ->
                        settingsRepo.update { it.copy(readMode = mode) }
                        notice = "기본 읽기를 '${mode.label}'(으)로 바꿨어요."
                    },
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun EngineResultBlock(result: EngineRunResult, isBest: Boolean) {
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            if (isBest) "${result.engine.displayName} (추천)" else result.engine.displayName,
            style = LargeLabel,
            color = if (isBest) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
        Text(
            "시간 ${EngineComparison.formatSeconds(result.elapsedMs)} · 글자 ${result.charCount}자 · 믿음 ${EngineComparison.formatPercent(result.confidence)}",
            style = LargeBody,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (result.text.isBlank()) {
            Text("읽힌 글자가 없어요.", style = LargeBody, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            val preview = if (result.text.length > 220) result.text.take(220) + "…" else result.text
            Text(preview, style = LargeBody)
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
private fun EngineProfileCard(
    profile: EngineProfile,
    status: String,
    currentMode: ReadMode,
    handwritingState: HandwritingModel.State,
    onDownloadHandwriting: () -> Unit,
    onUseMode: (ReadMode) -> Unit,
) {
    AppCard {
        Column(Modifier.padding(Space.card), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(profile.engine.displayName, style = LargeTitle)
            Text(status, style = LargeLabel, color = MaterialTheme.colorScheme.primary)
            Text(profile.shortSummary, style = LargeBody)
            Text("잘 맞는 문서: ${profile.bestFor}", style = LargeBody)
            Text("오프라인: ${profile.offlineNote}", style = LargeBody)
            Text("용량: ${profile.sizeNote}", style = LargeBody)
            Text("좋은 점", style = LargeLabel, modifier = Modifier.padding(top = 4.dp))
            profile.strengths.forEach { item -> Text("• $item", style = LargeBody) }
            Text("알아둘 점", style = LargeLabel, modifier = Modifier.padding(top = 4.dp))
            profile.cautions.forEach { item ->
                Text("• $item", style = LargeBody, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            Spacer(Modifier.height(4.dp))
            when (profile.engine) {
                OfflineOcrEngine.ML_KIT -> {
                    val active = currentMode == ReadMode.PRINT || currentMode == ReadMode.AUTO
                    SecondaryButton(
                        onClick = { onUseMode(ReadMode.PRINT) },
                        enabled = !active,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    ) {
                        Text(
                            if (active) "현재 기본으로 사용 중" else "인쇄 기본으로 고르기",
                            style = LargeLabel,
                        )
                    }
                }
                OfflineOcrEngine.PPOCR -> {
                    when (handwritingState) {
                        HandwritingModel.State.Ready -> {
                            val active = currentMode == ReadMode.HANDWRITING
                            SecondaryButton(
                                onClick = { onUseMode(ReadMode.HANDWRITING) },
                                enabled = !active,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                            ) {
                                Text(
                                    if (active) "현재 손글씨 중심으로 사용 중" else "손글씨 중심으로 고르기",
                                    style = LargeLabel,
                                )
                            }
                        }
                        is HandwritingModel.State.Downloading -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Progress(size = 20.dp)
                                Spacer(Modifier.width(10.dp))
                                Text("손글씨 파일 받는 중… ${(handwritingState.progress * 100).toInt()}%", style = LargeBody)
                            }
                        }
                        else -> {
                            SecondaryButton(
                                onClick = onDownloadHandwriting,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                            ) {
                                Text("손글씨 파일 받기 (${HandwritingModel.sizeLabel})", style = LargeLabel)
                            }
                        }
                    }
                }
                OfflineOcrEngine.TESSERACT -> {
                    Text(
                        "앱을 가볍고 빠르게 유지하려고 넣지 않았어요. 완전 오프라인 특징을 견줘 볼 수 있게 안내만 보여 드려요.",
                        style = LargeBody,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
