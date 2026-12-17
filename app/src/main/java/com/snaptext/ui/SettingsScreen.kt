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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.snaptext.GeminiSummarizer
import com.snaptext.OutputMode
import com.snaptext.Settings
import com.snaptext.ShareHelper
import com.snaptext.ThemeMode
import com.snaptext.label
import com.snaptext.ocr.OcrLanguage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SettingsScreen(settings: Settings, onChange: ((Settings) -> Settings) -> Unit, onClose: () -> Unit) {
    var pickApp by remember { mutableStateOf(false) }
    var editApiKey by remember { mutableStateOf(false) }
    BackHandler(onBack = onClose)

    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).statusBarsPadding().navigationBarsPadding()
            .verticalScroll(rememberScrollState()),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "뒤로") }
            Text("설정", style = MaterialTheme.typography.titleLarge)
        }

        Section("찍은 뒤에")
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

        Section("인식 언어")
        OcrLanguage.entries.forEach { lang ->
            val sub = if (lang == OcrLanguage.ENGLISH) "영수증, 코드, 계좌번호처럼 영어·숫자만 있을 때 쓰세요" else null
            Choice(lang.label, sub, settings.language == lang) { onChange { it.copy(language = lang) } }
        }

        Section("카메라 · 텍스트")
        ToggleRow(
            title = "실시간 글자 감지",
            subtitle = "찍기 전에 화면에서 읽히는 글자 영역을 미리 표시해요",
            checked = settings.livePreview,
            onCheckedChange = { checked -> onChange { it.copy(livePreview = checked) } },
        )
        ToggleRow(
            title = "기본 문단 합치기",
            subtitle = "줄 끝에서 끊긴 문장을 자동으로 한 줄로 이어 붙여요",
            checked = settings.mergeParagraphs,
            onCheckedChange = { checked -> onChange { it.copy(mergeParagraphs = checked) } },
        )

        Section("Google AI 요약")
        Row(
            Modifier.fillMaxWidth().clickable { editApiKey = true }.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Filled.AutoAwesome,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Gemini API 키")
                Text(
                    if (settings.geminiApiKey.isNotBlank()) {
                        "설정됨 · 앱 안에서 AI 요약·다듬기"
                    } else {
                        "미설정 · 요약 버튼 누르면 Gemini 앱으로 보내기"
                    },
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Section("다듬기 (오타 교정)")
        val context = LocalContext.current
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        var modelTick by remember { mutableStateOf(0) }
        val hasModel = remember(modelTick) { com.snaptext.LocalLlmProofreader.isDownloaded(context) }
        var confirmDelete by remember { mutableStateOf(false) }
        Row(
            Modifier.fillMaxWidth()
                .clickable(enabled = hasModel) { confirmDelete = true }
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("폰 안의 다듬기 AI 모델")
                Text(
                    if (hasModel) {
                        "받음 · ${com.snaptext.LocalLlmProofreader.downloadedSizeLabel(context)} · 눌러서 삭제"
                    } else {
                        "없음 · 최신 폰은 내장 AI를 쓰고, 그 외 폰은 다듬기를 처음 누를 때 받아요"
                    },
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (confirmDelete) {
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { confirmDelete = false },
                title = { Text("다듬기 AI 모델 삭제") },
                text = { Text("저장 공간을 비워요. 다듬기를 다시 쓰려면 모델을 다시 받아야 해요.") },
                confirmButton = {
                    androidx.compose.material3.TextButton(onClick = {
                        confirmDelete = false
                        scope.launch {
                            com.snaptext.LocalLlmProofreader.delete(context)
                            modelTick++
                        }
                    }) { Text("삭제") }
                },
                dismissButton = {
                    androidx.compose.material3.TextButton(onClick = { confirmDelete = false }) { Text("취소") }
                },
            )
        }

        Section("화면 테마")
        ThemeMode.entries.forEach { t ->
            Choice(t.label, null, settings.theme == t) { onChange { it.copy(theme = t) } }
        }
        Spacer(Modifier.padding(16.dp))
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
                    "Google AI Studio에서 무료 API 키를 발급받아 입력하면 결과 화면에서 바로 요약할 수 있어요. (다듬기는 키 없이 폰 안의 AI로 동작해요.)",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = key,
                    onValueChange = { key = it },
                    label = { Text("API 키") },
                    placeholder = { Text("AIza...") },
                    singleLine = true,
                    visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { visible = !visible }) {
                            Icon(
                                if (visible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = if (visible) "숨기기" else "보기",
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = {
                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(GeminiSummarizer.AI_STUDIO_KEY_URL))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            runCatching { context.startActivity(intent) }
                        },
                    ) {
                        Icon(Icons.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("무료 키 발급")
                    }
                    if (key.isNotEmpty()) {
                        TextButton(onClick = { key = "" }) { Text("지우기") }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSave(key) }) { Text("저장") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("취소") }
        },
    )
}

@Composable
private fun Section(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 4.dp),
    )
}

@Composable
private fun Choice(title: String, subtitle: String?, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Column {
            Text(title)
            if (subtitle != null) Text(subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
            Text(title)
            Text(subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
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
                    CircularProgressIndicator()
                }
                else -> if (list.isEmpty()) {
                    Text("텍스트를 보낼 수 있는 앱이 없어요.")
                } else {
                    LazyColumn {
                        items(list, key = { it.first.packageName }) { (t, icon) ->
                            Row(
                                Modifier.fillMaxWidth().clickable { onPick(t) }.padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (icon != null) Image(icon, contentDescription = null, modifier = Modifier.size(32.dp))
                                Spacer(Modifier.width(12.dp))
                                Text(t.label)
                            }
                            HorizontalDivider()
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("취소") } },
    )
}
