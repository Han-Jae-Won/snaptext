package com.snaptext.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.snaptext.HistoryItem
import com.snaptext.HistoryStore
import com.snaptext.ui.theme.ChoiceChip
import com.snaptext.ui.theme.PrimaryButton
import com.snaptext.ui.theme.QuietButton
import com.snaptext.ui.theme.fieldColors

/** Labels on any record, most used first. */
internal fun usedLabels(items: List<HistoryItem>): List<String> =
    items.flatMap { it.labels }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }

/** Puts labels on [picked] records or takes them off; every tap counts right away. A label nobody uses is forgotten. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LabelDialog(picked: List<HistoryItem>, all: List<HistoryItem>, onLabel: (label: String, on: Boolean) -> Unit, onDismiss: () -> Unit) {
    // Kept while open, so a label taken off can be put back.
    var known by remember { mutableStateOf((usedLabels(all) + HistoryStore.LABELS).distinct()) }
    var name by remember { mutableStateOf("") }
    fun add() {
        val label = name.trim()
        if (label.isEmpty()) return
        known = (known + label).distinct()
        onLabel(label, true)
        name = ""
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (picked.size > 1) "기록 ${picked.size}개에 이름표" else "이름표") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(
                    Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    known.forEach { label ->
                        val on = picked.isNotEmpty() && picked.all { label in it.labels }
                        ChoiceChip(
                            selected = on,
                            onClick = { onLabel(label, !on) },
                            label = { Text(if (on) "✓ $label" else label) },
                        )
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        colors = fieldColors(),
                        value = name,
                        onValueChange = { name = it.replace("\n", "").take(HistoryStore.MAX_LABEL) },
                        placeholder = { Text("새 이름표") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { add() }),
                        modifier = Modifier.weight(1f),
                    )
                    QuietButton(onClick = ::add, enabled = name.isNotBlank()) { Text("추가") }
                }
                Text(
                    "아무 기록에도 안 붙은 이름표는 저절로 사라져요.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        },
        confirmButton = { PrimaryButton(onClick = { add(); onDismiss() }) { Text("확인") } },
    )
}
