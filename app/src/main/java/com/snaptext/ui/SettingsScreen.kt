package com.snaptext.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.snaptext.ui.theme.AppCard
import com.snaptext.ui.theme.AppShape
import com.snaptext.ui.theme.ChoiceChip
import com.snaptext.ui.theme.SecondaryButton
import com.snaptext.ui.theme.Progress
import com.snaptext.ui.theme.QuietButton
import com.snaptext.ui.theme.ScreenSurface
import com.snaptext.ui.theme.ScreenTitle
import com.snaptext.ui.theme.Space
import com.snaptext.ui.theme.fieldColors
import com.snaptext.ui.theme.quietRadioColors
import com.snaptext.ui.theme.quietSwitchColors
import com.snaptext.BuildConfig
import com.snaptext.CollectionStore
import com.snaptext.CreateLocalDocument
import com.snaptext.DailyTip
import com.snaptext.HandwritingModel
import com.snaptext.OpenLocalDocument
import com.snaptext.Reminders
import com.snaptext.OutputMode
import com.snaptext.PcMethod
import com.snaptext.Settings
import com.snaptext.ShareHelper
import com.snaptext.SpeedLog
import com.snaptext.ThemeMode
import com.snaptext.ToolUse
import com.snaptext.label
import com.snaptext.ocr.OcrLanguage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

@Composable
fun SettingsScreen(
    settings: Settings,
    onChange: ((Settings) -> Settings) -> Unit,
    handwritingModel: HandwritingModel.State,
    onDownloadHandwriting: () -> Unit,
    onCancelHandwritingDownload: () -> Unit,
    onDeleteHandwriting: () -> Unit,
    /** Records that are not pinned, which a limit would count. */
    records: Int,
    onHistoryLimit: (Int) -> Unit,
    backupWork: String?,
    onSaveBackup: (Uri) -> Unit,
    onRestoreBackup: (Uri) -> Unit,
    /** Opened to choose the app to send to. */
    pickTarget: Boolean = false,
    onTrySample: () -> Unit = {},
    onClose: () -> Unit,
) {
    var pickApp by remember { mutableStateOf(false) }
    var showHelp by remember { mutableStateOf(false) }
    var showWords by remember { mutableStateOf(false) }
    var showPrivacy by remember { mutableStateOf(false) }
    var showEngineCompare by remember { mutableStateOf(false) }
    if (showWords) {
        WordBookScreen(onClose = { showWords = false })
        return
    }
    if (showHelp) {
        HelpScreen(
            onTrySample = {
                showHelp = false
                onTrySample()
            },
            onClose = { showHelp = false },
        )
        return
    }
    if (showPrivacy) {
        PrivacyScreen(onClose = { showPrivacy = false })
        return
    }
    if (showEngineCompare) {
        OcrEngineCompareScreen(onClose = { showEngineCompare = false })
        return
    }
    BackHandler(onBack = onClose)
    val context = LocalContext.current

    ScreenSurface {
        ScreenTitle("설정", onBack = onClose) {
            QuietButton(onClick = { showHelp = true }) {
                Icon(Icons.AutoMirrored.Outlined.HelpOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("도움말")
            }
        }

        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).imePadding().padding(horizontal = Space.edge)) {
            Spacer(Modifier.height(8.dp))
            AppCard {
            Section("찍은 뒤에", if (settings.output == OutputMode.APP) settings.targetLabel ?: settings.output.label else settings.output.label, startOpen = pickTarget) {
                OutputMode.entries.forEach { mode ->
                    val sub = when (mode) {
                        OutputMode.APP -> settings.targetLabel ?: "앱을 골라주세요"
                        OutputMode.PHOTO_SHARE -> "글자 인식 없이 찍은 사진을 바로 공유해요"
                        else -> null
                    }
                    Choice(mode.label, sub, settings.output == mode) {
                        if (mode == OutputMode.APP) pickApp = true else onChange { it.copy(output = mode) }
                    }
                }
            }

            Section("인식 언어", settings.language.label) {
                OcrLanguage.entries.forEach { lang ->
                    val sub = if (lang == OcrLanguage.ENGLISH) "영수증, 코드, 계좌번호처럼 영어·숫자만 있을 때 쓰세요" else null
                    Choice(lang.label, sub, settings.language == lang) { onChange { it.copy(language = lang) } }
                }
            }

            Section(
                "손글씨 인식",
                when (handwritingModel) {
                    HandwritingModel.State.Ready -> "쓸 수 있어요"
                    is HandwritingModel.State.Downloading -> "받는 중"
                    else -> "파일을 받으면 쓸 수 있어요"
                },
            ) {
                HandwritingModelRow(handwritingModel, onDownloadHandwriting, onCancelHandwritingDownload, onDeleteHandwriting)
            }

            Section(
                "카메라 · 텍스트",
                listOfNotNull(
                    "자동 촬영".takeIf { settings.autoCapture },
                    "반듯하게 펴기".takeIf { settings.straightenPage },
                    "문단 합치기".takeIf { settings.mergeParagraphs },
                ).joinToString(" · ").ifEmpty { "자동 촬영, 반듯하게 펴기, 문단 합치기" },
            ) {
                ToggleRow(
                    title = "실시간 글자 감지",
                    subtitle = "찍기 전에 화면에서 읽히는 글자 영역을 미리 표시해요",
                    checked = settings.livePreview,
                    onCheckedChange = { checked -> onChange { it.copy(livePreview = checked) } },
                )
                ToggleRow(
                    title = "자동 촬영",
                    subtitle = "글자가 잡히고 폰이 잠깐 멈추면 알아서 찍어요",
                    checked = settings.autoCapture,
                    onCheckedChange = { checked -> onChange { it.copy(autoCapture = checked) } },
                )
                ToggleRow(
                    title = "문서 반듯하게 펴기",
                    subtitle = "사진에서 종이를 찾아 배경을 잘라내고 기울기를 바로잡아요",
                    checked = settings.straightenPage,
                    onCheckedChange = { checked -> onChange { it.copy(straightenPage = checked) } },
                )
                ToggleRow(
                    title = "기본 문단 합치기",
                    subtitle = "줄 끝에서 끊긴 문장을 자동으로 한 줄로 이어 붙여요",
                    checked = settings.mergeParagraphs,
                    onCheckedChange = { checked -> onChange { it.copy(mergeParagraphs = checked) } },
                )
            }

            val words by remember { CollectionStore.get(context) }.words.items.collectAsState()
            Section("내 단어장", if (words.isEmpty()) "자주 틀리는 이름과 용어를 알아서 고쳐요" else "${words.size}개를 알아서 고쳐요") {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    Text("잘못 읽는 이름이나 용어를 한 번 넣어 두면 다음 사진부터 저절로 고쳐요.", style = MaterialTheme.typography.bodyMedium)
                    QuietButton(onClick = { showWords = true }) { Text("단어장 열기") }
                }
            }

            Section("컴퓨터로 보내기", settings.pcMethod.label) {
                Text(
                    "\"더 하기\"의 \"컴퓨터로 보내기\"가 어떻게 보낼지 골라요.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
                )
                PcMethod.entries.forEach { m ->
                    Choice(m.label, m.sub, settings.pcMethod == m) { onChange { it.copy(pcMethod = m) } }
                }
                ToggleRow(
                    title = "컴퓨터 브라우저로 받기",
                    subtitle = "켜 두면 \"컴퓨터로 보내기\"를 누른 글이 같은 Wi-Fi의 컴퓨터 페이지에 나타나요 · 10분 동안 안 쓰면 꺼져요",
                    checked = settings.pcServer,
                    onCheckedChange = { checked -> onChange { it.copy(pcServer = checked) } },
                )
                if (settings.pcServer) {
                    PcLinkInfo(
                        Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                            .background(MaterialTheme.colorScheme.surfaceVariant, AppShape)
                            .padding(12.dp),
                    )
                }
                if (settings.pcMethod == PcMethod.EMAIL) {
                    var email by remember { mutableStateOf(settings.myEmail) }
                    OutlinedTextField(
                        colors = fieldColors(),
                        value = email,
                        onValueChange = { email = it; onChange { s -> s.copy(myEmail = it) } },
                        label = { Text("내 메일 주소") },
                        singleLine = true,
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Email),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
                ToggleRow(
                    title = "보낸 뒤 카메라로 돌아가기",
                    subtitle = "복사, 공유, 컴퓨터로 보내기를 누르면 결과 화면이 닫혀 바로 다음 장을 찍어요",
                    checked = settings.returnAfterSend,
                    onCheckedChange = { checked -> onChange { it.copy(returnAfterSend = checked) } },
                )
            }

            Section(
                "알림",
                listOfNotNull("퀴즈 복습".takeIf { settings.quizReminder }, "쿠폰 기한".takeIf { settings.couponReminder }).joinToString(" · ").ifEmpty { "꺼짐" },
            ) { ReminderSettings(settings, onChange) }

            Section("최근 기록 보관", if (settings.historyLimit == 0) "모두 두기" else "최근 ${"%,d".format(settings.historyLimit)}개") { HistoryLimit(settings, records, onHistoryLimit) }

            Section("백업", backupWork ?: "기록과 모아 둔 것을 파일 하나로") { BackupRows(backupWork, onSaveBackup, onRestoreBackup) }

            Section("화면 테마", settings.theme.label) {
                ThemeMode.entries.forEach { t ->
                    Choice(t.label, null, settings.theme == t) { onChange { it.copy(theme = t) } }
                }
            }

            Section("또박이", if (settings.dailyTip) "하루에 하나씩 기능을 알려 줘요" else "쉬는 중이에요") {
                ToggleRow(
                    title = "하루 한 번 기능 소개",
                    subtitle = "카메라를 켜면 또박이가 나와 기능 하나를 알려 줘요",
                    checked = settings.dailyTip,
                    onCheckedChange = { checked -> onChange { it.copy(dailyTip = checked) } },
                )
                // Before the first tip, the one that comes first.
                DailyTipCard(DailyTip.named(settings.lastTip) ?: DailyTip.next(null, emptySet()), Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            }

            Section("더 하기", "자주 쓰는 기능이 위에 나와요") { MenuReset() }

            Section("읽기 속도", speedLine()) { SpeedInfo() }

            Row(
                Modifier.fillMaxWidth().clickable(role = Role.Button) { showEngineCompare = true }
                    .heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("오프라인 한글 엔진 비교", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "ML Kit · PP-OCR · Tesseract4Android",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Row(
                Modifier.fillMaxWidth().clickable(role = Role.Button) { showPrivacy = true }
                    .heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("개인정보처리방침", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            }
            Text(
                "버전 ${BuildConfig.VERSION_NAME} · " + if (BuildConfig.NUMBER == 0) "직접 만든 빌드" else "빌드 ${BuildConfig.NUMBER} · ${BuildConfig.TIME}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 16.dp),
            )
            Spacer(Modifier.height(32.dp))
        }
    }

    if (pickApp) AppPicker(
        onPick = { target ->
            onChange { it.copy(output = OutputMode.APP, targetPackage = target.packageName, targetLabel = target.label) }
            pickApp = false
        },
        onDismiss = { pickApp = false },
    )
}

@Composable
private fun ReminderSettings(settings: Settings, onChange: ((Settings) -> Settings) -> Unit) {
    val context = LocalContext.current
    val ask = rememberNotificationAsk()
    fun set(change: (Settings) -> Settings) {
        onChange(change)
        Reminders.schedule(context)
    }
    ToggleRow(
        title = "퀴즈 복습 알림",
        subtitle = "다시 풀 카드가 있는 날 알려 줘요",
        checked = settings.quizReminder,
        onCheckedChange = { on -> set { it.copy(quizReminder = on) }; if (on) ask() },
    )
    ToggleRow(
        title = "쿠폰 기한 알림",
        subtitle = "끝나기 7일 전, 하루 전, 마지막 날에 알려 줘요",
        checked = settings.couponReminder,
        onCheckedChange = { on -> set { it.copy(couponReminder = on) }; if (on) ask() },
    )
    if (settings.quizReminder || settings.couponReminder) {
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Reminders.HOURS.forEach { (hour, label) ->
                ChoiceChip(selected = settings.reminderHour == hour, onClick = { set { it.copy(reminderHour = hour) } }, label = { Text(label) })
            }
        }
    }
}

@Composable
private fun HistoryLimit(settings: Settings, records: Int, onLimit: (Int) -> Unit) {
    // Choosing fewer than there are deletes some, so that is asked first.
    var confirm by remember { mutableStateOf<Int?>(null) }
    listOf(0 to "모두 두기", 200 to "최근 200개", 500 to "최근 500개", 1000 to "최근 1,000개").forEach { (limit, label) ->
        Choice(label, null, settings.historyLimit == limit) {
            if (limit in 1..<records) confirm = limit else onLimit(limit)
        }
    }
    Text(
        "개수를 정하면 오래된 기록부터 지워져요. 고정한 기록은 세지 않고, 지우지도 않아요. 지금 ${records}개 있어요.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
    )
    confirm?.let { limit ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text("오래된 기록 ${records - limit}개를 지울까요?") },
            text = { Text("지운 기록은 되돌릴 수 없어요. 남기고 싶은 기록은 먼저 고정하세요.") },
            confirmButton = { QuietButton(onClick = { confirm = null; onLimit(limit) }) { Text("지우기") } },
            dismissButton = { QuietButton(onClick = { confirm = null }) { Text("취소") } },
        )
    }
}

@Composable
private fun BackupRows(work: String?, onSave: (Uri) -> Unit, onRestore: (Uri) -> Unit) {
    val save = rememberLauncherForActivityResult(remember { CreateLocalDocument("application/zip") }) { if (it != null) onSave(it) }
    val open = rememberLauncherForActivityResult(OpenLocalDocument()) { if (it != null) onRestore(it) }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(
            "최근 기록과 모아 둔 것을 파일 하나에 담아요. 폰을 바꾸면 이 파일을 새 폰으로 옮겨 불러오세요. 이미 있는 것은 그대로 두고 없는 것만 더해요.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            "사진과 글이 그대로 들어 있으니 안전한 곳에 두세요.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
        )
        if (work != null) {
            Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Progress()
                Spacer(Modifier.width(12.dp))
                Text(work, style = MaterialTheme.typography.bodyMedium)
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton(
                    onClick = { save.launch("SnapText_백업_${LocalDate.now().toString().replace("-", "")}.zip") },
                    modifier = Modifier.weight(1f),
                ) { Text("백업하기") }
                // Some file apps don't know the type of a zip file that was copied over.
                SecondaryButton(
                    onClick = { open.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) },
                    modifier = Modifier.weight(1f),
                ) { Text("불러오기") }
            }
        }
    }
}

/** The handwriting model: not downloaded, on its way, or on the phone. */
@Composable
private fun HandwritingModelRow(
    model: HandwritingModel.State,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                when (model) {
                    HandwritingModel.State.Missing -> "아직 받지 않았어요"
                    is HandwritingModel.State.Downloading -> "받는 중… ${(model.progress * 100).toInt()}%"
                    HandwritingModel.State.Ready -> "쓸 수 있어요 · ${HandwritingModel.sizeLabel}"
                    is HandwritingModel.State.Failed -> "준비하지 못했어요"
                },
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                when (model) {
                    is HandwritingModel.State.Failed -> model.reason.message
                    HandwritingModel.State.Ready -> "또박또박 쓴 한글에 맞춰져 있어요. 사진은 폰 밖으로 나가지 않아요."
                    else -> "${HandwritingModel.sizeLabel}를 한 번만 받으면 인터넷 없이 쓸 수 있어요. 또박또박 쓴 한글에 맞춰져 있어요."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(8.dp))
        when (model) {
            HandwritingModel.State.Missing -> QuietButton(onClick = onDownload) { Text("받기") }
            is HandwritingModel.State.Downloading -> QuietButton(onClick = onCancel) { Text("취소") }
            HandwritingModel.State.Ready -> QuietButton(onClick = onDelete) { Text("삭제") }
            is HandwritingModel.State.Failed -> QuietButton(onClick = onDownload) { Text("다시 받기") }
        }
    }
}

/** One line with the setting as it is now; a tap opens what can be changed. */
@Composable
private fun Section(title: String, now: String, startOpen: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    var open by remember { mutableStateOf(startOpen) }
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier.fillMaxWidth()
            .clickable(role = Role.Button, onClickLabel = if (open) "접기" else "펼치기") { open = !open }
            .heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (!open) Text(now, style = MaterialTheme.typography.bodySmall, color = soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, contentDescription = null, tint = soft)
    }
    if (open) Column(Modifier.padding(bottom = 12.dp), content = content)
}

@Composable
private fun MenuReset() {
    val context = LocalContext.current
    val use = remember { ToolUse.get(context) }
    val counts by use.counts.collectAsState()
    Column(Modifier.padding(horizontal = 16.dp)) {
        Text(
            "\"더 하기\"를 누르면 자주 쓴 기능 ${ToolUse.FRONT}개가 맨 위에 나와요. 쓴 횟수는 이 폰 안에서만 세요.",
            style = MaterialTheme.typography.bodyMedium,
        )
        QuietButton(onClick = use::clear, enabled = counts.isNotEmpty()) { Text("순서를 처음처럼") }
    }
}

@Composable
private fun speedLine(): String {
    val context = LocalContext.current
    val shots by remember { SpeedLog.get(context) }.shots.collectAsState()
    return SpeedLog.summary(shots)?.let { "보통 ${SpeedLog.seconds(it.typical)}" } ?: "사진을 찍으면 재기 시작해요"
}

/** How long the last photos took, stage by stage. */
@Composable
private fun SpeedInfo() {
    val context = LocalContext.current
    val log = remember { SpeedLog.get(context) }
    val shots by log.shots.collectAsState()
    val s = remember(shots) { SpeedLog.summary(shots) }
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.padding(horizontal = 16.dp)) {
        if (s == null) {
            Text("사진을 몇 장 찍고 다시 보세요. 촬영 버튼을 누른 때부터 글이 나올 때까지의 시간을 재요.", style = MaterialTheme.typography.bodyMedium)
            return@Column
        }
        Text(SpeedLog.seconds(s.typical), style = MaterialTheme.typography.titleLarge)
        Text(
            "촬영 버튼을 누르고 글이 나올 때까지 · 최근 ${s.shots}장의 가운데 값",
            style = MaterialTheme.typography.bodySmall,
            color = soft,
        )
        Text(
            "3초 안에 나온 사진 ${s.shots}장 중 ${s.inGoal}장, 가장 느릴 때 ${SpeedLog.seconds(s.slowest)}",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(top = 8.dp),
        )
        s.typicalUse?.let {
            Text("찍고 나서 복사하거나 보내기까지 ${SpeedLog.seconds(it)}", style = MaterialTheme.typography.bodyMedium)
        }
        Text("단계별 평균", style = MaterialTheme.typography.bodySmall, color = soft, modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
        val longest = s.stages.maxOfOrNull { it.second } ?: 1L
        s.stages.forEach { (stage, ms) ->
            Column(Modifier.padding(vertical = 4.dp).semantics(mergeDescendants = true) {}) {
                Row(Modifier.fillMaxWidth()) {
                    Text(stage.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Text(SpeedLog.stageTime(ms), style = MaterialTheme.typography.bodyMedium)
                }
                Box(
                    Modifier.padding(top = 4.dp).fillMaxWidth(ms.toFloat() / longest).height(4.dp)
                        .background(MaterialTheme.colorScheme.onSurfaceVariant, AppShape),
                )
            }
        }
        Text(
            "시간만 이 폰에 남기고, 사진이나 글은 남기지 않아요.",
            style = MaterialTheme.typography.bodySmall,
            color = soft,
            modifier = Modifier.padding(top = 8.dp),
        )
        Row {
            QuietButton(onClick = { ShareHelper.copyToClipboard(context, SpeedLog.report(s), "속도 기록을 복사했어요.") }) { Text("복사") }
            QuietButton(onClick = log::clear) { Text("다시 재기") }
        }
    }
}

@Composable
private fun Choice(title: String, subtitle: String?, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick, colors = quietRadioColors())
        Column {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ToggleRow(title: String, subtitle: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onCheckedChange(!checked) }.padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange, colors = quietSwitchColors())
    }
}

@Composable
private fun AppPicker(onPick: (com.snaptext.ShareTarget) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val targets by produceState<List<Pair<com.snaptext.ShareTarget, ImageBitmap?>>?>(null, context) {
        value = withContext(Dispatchers.IO) {
            ShareHelper.textTargets(context).map { target ->
                val icon = runCatching { target.icon?.toBitmap(96, 96)?.asImageBitmap() }.getOrNull()
                target to icon
            }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("보낼 앱") },
        text = {
            when (val list = targets) {
                null -> Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                    Progress(size = 24.dp)
                }
                else -> if (list.isEmpty()) {
                    Text("텍스트를 보낼 수 있는 앱이 없어요.")
                } else {
                    LazyColumn {
                        items(list, key = { it.first.packageName }) { (t, icon) ->
                            Row(
                                Modifier.fillMaxWidth().clickable { onPick(t) }.padding(vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (icon != null) Image(icon, contentDescription = null, modifier = Modifier.size(32.dp))
                                Spacer(Modifier.width(12.dp))
                                Text(t.label, style = MaterialTheme.typography.bodyLarge)
                            }
                            HorizontalDivider()
                        }
                    }
                }
            }
        },
        confirmButton = { QuietButton(onClick = onDismiss) { Text("취소") } },
    )
}
