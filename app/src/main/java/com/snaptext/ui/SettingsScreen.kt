package com.snaptext.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.snaptext.ui.theme.AppCard
import com.snaptext.ui.theme.AppShape
import com.snaptext.ui.theme.PrimaryButton
import com.snaptext.ui.theme.Progress
import com.snaptext.ui.theme.QuietButton
import com.snaptext.ui.theme.ScreenSurface
import com.snaptext.ui.theme.ScreenTitle
import com.snaptext.ui.theme.Space
import com.snaptext.ui.theme.fieldColors
import com.snaptext.ui.theme.quietRadioColors
import com.snaptext.ui.theme.quietSwitchColors
import com.snaptext.GeminiSummarizer
import com.snaptext.HandwritingModel
import com.snaptext.OutputMode
import com.snaptext.PcMethod
import com.snaptext.Settings
import com.snaptext.ShareHelper
import com.snaptext.ThemeMode
import com.snaptext.label
import com.snaptext.ocr.OcrLanguage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun SettingsScreen(
    settings: Settings,
    onChange: ((Settings) -> Settings) -> Unit,
    handwritingModel: HandwritingModel.State,
    onDownloadHandwriting: () -> Unit,
    onCancelHandwritingDownload: () -> Unit,
    onDeleteHandwriting: () -> Unit,
    onClose: () -> Unit,
) {
    var pickApp by remember { mutableStateOf(false) }
    var editApiKey by remember { mutableStateOf(false) }
    var showHelp by remember { mutableStateOf(false) }
    if (showHelp) {
        HelpScreen(onClose = { showHelp = false })
        return
    }
    BackHandler(onBack = onClose)

    ScreenSurface {
        ScreenTitle("설정", onBack = onClose) {
            QuietButton(onClick = { showHelp = true }) {
                Icon(Icons.AutoMirrored.Outlined.HelpOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("도움말")
            }
        }

        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).imePadding().padding(horizontal = Space.edge)) {
            Section("찍은 뒤에") {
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

            Section("인식 언어") {
                OcrLanguage.entries.forEach { lang ->
                    val sub = if (lang == OcrLanguage.ENGLISH) "영수증, 코드, 계좌번호처럼 영어·숫자만 있을 때 쓰세요" else null
                    Choice(lang.label, sub, settings.language == lang) { onChange { it.copy(language = lang) } }
                }
            }

            Section("손글씨 인식") {
                HandwritingModelRow(handwritingModel, onDownloadHandwriting, onCancelHandwritingDownload, onDeleteHandwriting)
            }

            Section("카메라 · 텍스트") {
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

            Section("PC로 보내기") {
                Text(
                    "결과 화면의 \"PC로\" 버튼이 어떻게 보낼지 골라요.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
                )
                PcMethod.entries.forEach { m ->
                    Choice(m.label, m.sub, settings.pcMethod == m) { onChange { it.copy(pcMethod = m) } }
                }
                ToggleRow(
                    title = "PC 브라우저로 받기",
                    subtitle = "켜 두면 \"PC로\"를 누른 글이 같은 Wi-Fi의 PC 페이지에 나타나요 · 10분 동안 안 쓰면 꺼져요",
                    checked = settings.pcServer,
                    onCheckedChange = { checked -> onChange { it.copy(pcServer = checked) } },
                )
                if (settings.pcServer) PcLinkInfo()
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
                    subtitle = "복사·공유·PC로를 누르면 결과 화면이 닫혀 바로 다음 장을 찍어요",
                    checked = settings.returnAfterSend,
                    onCheckedChange = { checked -> onChange { it.copy(returnAfterSend = checked) } },
                )
            }

            Section("Google AI 요약") {
                Row(
                    Modifier.fillMaxWidth().clickable { editApiKey = true }.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Outlined.AutoAwesome,
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Gemini API 키", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            if (settings.geminiApiKey.isNotBlank()) {
                                "설정됨 · 앱 안에서 바로 AI 요약 (${GeminiSummarizer.DEFAULT_MODEL})"
                            } else {
                                "미설정 · 요약 버튼 누르면 Gemini 앱으로 보내기"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Section("화면 테마") {
                ThemeMode.entries.forEach { t ->
                    Choice(t.label, null, settings.theme == t) { onChange { it.copy(theme = t) } }
                }
            }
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

    if (editApiKey) GeminiApiKeyDialog(
        currentKey = settings.geminiApiKey,
        onSave = { key ->
            onChange { it.copy(geminiApiKey = key.trim()) }
            editApiKey = false
        },
        onDismiss = { editApiKey = false },
    )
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

@Composable
private fun GeminiApiKeyDialog(
    currentKey: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var key by remember(currentKey) { mutableStateOf(currentKey) }
    var visible by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Gemini API 키") },
        text = {
            Column {
                Text(
                    "Google AI Studio에서 무료 API 키를 발급받아 입력하면 결과 화면과 연속 촬영 화면에서 바로 요약할 수 있어요.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    colors = fieldColors(),
                    value = key,
                    onValueChange = { key = it },
                    label = { Text("API 키") },
                    placeholder = { Text("AIza...") },
                    singleLine = true,
                    visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { visible = !visible }) {
                            Icon(
                                if (visible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = if (visible) "숨기기" else "보기",
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    QuietButton(
                        onClick = {
                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(GeminiSummarizer.AI_STUDIO_KEY_URL))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            runCatching { context.startActivity(intent) }
                        },
                    ) {
                        Icon(Icons.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("무료 키 발급")
                    }
                    if (key.isNotEmpty()) {
                        QuietButton(onClick = { key = "" }) { Text("지우기") }
                    }
                }
            }
        },
        confirmButton = {
            PrimaryButton(onClick = { onSave(key) }) { Text("저장") }
        },
        dismissButton = {
            QuietButton(onClick = onDismiss) { Text("취소") }
        },
    )
}

/** A titled group of settings on one card. */
@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Text(
        title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 24.dp, bottom = 8.dp),
    )
    AppCard { Column(Modifier.padding(vertical = 8.dp), content = content) }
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

/** Where to point the PC's browser, the pairing code, and whether a PC is listening right now. */
@Composable
private fun PcLinkInfo() {
    val context = LocalContext.current
    var address by remember { mutableStateOf<String?>(null) }
    var connected by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            address = com.snaptext.PcServer.address(context)
            connected = com.snaptext.PcServer.pcConnected
            kotlinx.coroutines.delay(1500)
        }
    }
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant, AppShape)
            .padding(12.dp),
    ) {
        val a = address
        if (a == null) {
            Text("Wi-Fi에 연결하면 주소가 나타나요.", style = MaterialTheme.typography.bodyMedium)
        } else {
            Text("PC 브라우저 주소창에 입력하세요", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(a, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                QuietButton(onClick = { ShareHelper.copyToClipboard(context, a, "주소를 복사했어요.") }) { Text("복사") }
            }
            var code by remember { mutableStateOf(com.snaptext.PcCode.current) }
            val displayCode = com.snaptext.PcToken.display(code)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("코드  $displayCode", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                QuietButton(onClick = { ShareHelper.copyToClipboard(context, displayCode, "코드를 복사했어요.") }) { Text("복사") }
                QuietButton(onClick = {
                    com.snaptext.PcServer.newCode(context)
                    code = com.snaptext.PcCode.current
                }) { Text("새 코드") }
            }
            Text(
                if (connected) "PC가 연결되어 있어요" else "아직 연결된 PC가 없어요 · 폰과 PC가 같은 Wi-Fi여야 해요",
                style = MaterialTheme.typography.bodySmall,
                color = if (connected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
