package com.snaptext.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.snaptext.GeminiSummarizer
import com.snaptext.ShareHelper
import com.snaptext.SummaryStyle

@Composable
fun AiSummaryDialog(
    sourceText: String,
    apiKey: String,
    onApply: ((String) -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val hasKey = apiKey.isNotBlank()
    var style by remember { mutableStateOf(SummaryStyle.BULLET) }
    var retryTick by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(hasKey) }
    var summary by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(hasKey, style, retryTick) {
        if (!hasKey) {
            loading = false
            return@LaunchedEffect
        }
        loading = true
        error = null
        GeminiSummarizer.summarize(apiKey, sourceText, style)
            .onSuccess {
                summary = it
                loading = false
            }
            .onFailure {
                error = it.message ?: "요약에 실패했어요."
                loading = false
            }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Filled.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text("Google AI 요약")
            }
        },
        text = {
            Column(Modifier.fillMaxWidth()) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SummaryStyle.entries.forEach { option ->
                        FilterChip(
                            selected = style == option,
                            onClick = { style = option },
                            enabled = !loading,
                            label = { Text(option.label) },
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))

                if (!hasKey) {
                    Text(
                        "Gemini API 키가 아직 설정되지 않아 Gemini 앱(또는 공유 시트)으로 요약 프롬프트를 보내드릴게요.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "팁: 오른쪽 위 설정 → Google AI 요약에서 무료 API 키를 입력하면 앱 안에서 바로 요약돼요.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else if (loading) {
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 28.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp)
                        Spacer(Modifier.width(12.dp))
                        Text("Google AI가 요약하는 중…")
                    }
                } else if (error != null) {
                    Text(error.orEmpty(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { retryTick++ }, modifier = Modifier.weight(1f)) {
                            Text("다시 시도")
                        }
                        OutlinedButton(
                            onClick = {
                                onDismiss()
                                GeminiSummarizer.shareToGeminiApp(context, sourceText, style)
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Gemini 앱")
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = summary,
                        onValueChange = { summary = it },
                        modifier = Modifier.fillMaxWidth().height(210.dp),
                        textStyle = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (onApply != null) {
                            OutlinedButton(
                                onClick = {
                                    onApply(summary)
                                    onDismiss()
                                },
                                enabled = summary.isNotBlank(),
                                modifier = Modifier.weight(1f),
                            ) { Text("본문 적용") }
                        }
                        OutlinedButton(
                            onClick = { ShareHelper.openShareSheet(context, summary) },
                            enabled = summary.isNotBlank(),
                            modifier = Modifier.weight(1f),
                        ) { Text("공유") }
                        Button(
                            onClick = { ShareHelper.copyToClipboard(context, summary, "요약을 복사했어요.") },
                            enabled = summary.isNotBlank(),
                            modifier = Modifier.weight(1f),
                        ) { Text("복사") }
                    }
                }
            }
        },
        confirmButton = {
            if (!hasKey) {
                Button(
                    onClick = {
                        onDismiss()
                        GeminiSummarizer.shareToGeminiApp(context, sourceText, style)
                    },
                ) { Text("Gemini로 보내기") }
            } else {
                TextButton(onClick = onDismiss) { Text("닫기") }
            }
        },
        dismissButton = {
            if (!hasKey) {
                TextButton(onClick = onDismiss) { Text("취소") }
            }
        },
    )
}
