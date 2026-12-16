package com.snaptext.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.snaptext.OutputMode
import com.snaptext.Settings
import com.snaptext.ShareHelper
import com.snaptext.ThemeMode
import com.snaptext.label
import com.snaptext.ocr.OcrLanguage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun SettingsScreen(settings: Settings, onChange: ((Settings) -> Settings) -> Unit, onClose: () -> Unit) {
    var pickApp by remember { mutableStateOf(false) }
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
            val sub = if (mode == OutputMode.APP) settings.targetLabel ?: "앱을 골라주세요" else null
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
