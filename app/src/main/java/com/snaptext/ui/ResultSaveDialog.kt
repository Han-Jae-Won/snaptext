package com.snaptext.ui

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.snaptext.CreateLocalDocument
import com.snaptext.LocalDocuments
import com.snaptext.PdfContentMode
import com.snaptext.PdfExporter
import com.snaptext.PdfSourcePage
import com.snaptext.PersonalInfo
import com.snaptext.ShareHelper
import com.snaptext.ui.theme.PrimaryButton
import com.snaptext.ui.theme.Progress
import com.snaptext.ui.theme.QuietButton
import com.snaptext.ui.theme.SecondaryButton
import com.snaptext.ui.theme.fieldColors
import com.snaptext.ui.theme.quietRadioColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Several pages have no single photo to cover, so only the text is hidden before it is shared. */
@Composable
internal fun ShareHiddenDialog(text: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val found = remember(text) { PersonalInfo.find(text) }
    val hidden = remember(text) { PersonalInfo.masked(text) }
    fun share(what: String) {
        ShareHelper.openShareSheet(context, what)
        onDismiss()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("개인정보를 가리고 공유할까요?") },
        text = {
            Column {
                Text(
                    if (found.isEmpty()) "찾은 개인정보가 없어요. 이름과 주소는 찾지 못하니 직접 확인하세요."
                    else found.groupBy { it.kind }.entries.joinToString(", ") { (kind, all) -> "${kind.label} ${all.size}개" } + "를 *로 바꿨어요. 빠진 곳이 없는지 확인하세요.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    hidden,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 12.dp).heightIn(max = 280.dp).verticalScroll(rememberScrollState()),
                )
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (found.isNotEmpty()) SecondaryButton(onClick = { share(text) }) { Text("그대로 공유") }
                PrimaryButton(onClick = { share(hidden) }) { Text(if (found.isEmpty()) "공유" else "가리고 공유") }
            }
        },
        dismissButton = { QuietButton(onClick = onDismiss) { Text("취소") } },
    )
}

/** Saves the result as a text file or a PDF into a folder the user picks, or shares that file. */
@Composable
internal fun SaveDialog(
    pages: List<PdfSourcePage>,
    editedText: String,
    textEdited: Boolean,
    initialMode: PdfContentMode? = PdfContentMode.PHOTO_AND_TEXT,
    onAwaitSave: suspend () -> Unit = {},
    /** Off for a private document: what is shared goes through 개인정보 가리기. */
    canShare: Boolean = true,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val hasPhotos = remember(pages) { pages.any { it.photoFile != null } }
    var fileName by remember(editedText) { mutableStateOf(PdfExporter.defaultBaseName(firstLineSource = editedText)) }
    // Null is a plain text file.
    var mode by remember { mutableStateOf(if (hasPhotos || initialMode == null) initialMode else PdfContentMode.TEXT_ONLY) }
    var exporting by remember { mutableStateOf(false) }

    fun saveTo(uri: Uri?) {
        if (uri == null || exporting) return
        exporting = true
        scope.launch {
            onAwaitSave()
            val savedName = withContext(Dispatchers.IO) {
                LocalDocuments.write(context, uri) { out -> PdfExporter.write(out, pages, editedText, textEdited, mode) }
            }
            exporting = false
            if (savedName != null) {
                Toast.makeText(context, "저장했어요 · $savedName", Toast.LENGTH_LONG).show()
                onDismiss()
            } else {
                Toast.makeText(context, "저장하지 못했어요.", Toast.LENGTH_SHORT).show()
            }
        }
    }
    val pickPdf = rememberLauncherForActivityResult(CreateLocalDocument("application/pdf")) { saveTo(it) }
    val pickText = rememberLauncherForActivityResult(CreateLocalDocument("text/plain")) { saveTo(it) }
    fun safeName() = PdfExporter.sanitizeFileName(fileName, extension = if (mode == null) "txt" else "pdf")

    fun doShare() {
        if (exporting) return
        exporting = true
        scope.launch {
            onAwaitSave()
            val file = withContext(Dispatchers.IO) {
                PdfExporter.createShareable(context, safeName(), pages, editedText, textEdited, mode)
            }
            exporting = false
            if (file != null) {
                onDismiss()
                PdfExporter.share(context, file)
            } else {
                Toast.makeText(context, "파일을 만들지 못했어요.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!exporting) onDismiss() },
        title = { Text("파일로 저장") },
        text = {
            Column {
                OutlinedTextField(
                    colors = fieldColors(),
                    value = fileName,
                    onValueChange = { fileName = it },
                    label = { Text("파일 이름") },
                    suffix = { Text(if (mode == null) ".txt" else ".pdf") },
                    trailingIcon = if (fileName.isNotEmpty() && !exporting) {
                        {
                            IconButton(onClick = { fileName = "" }) {
                                Icon(Icons.Outlined.Close, contentDescription = "파일 이름 지우기")
                            }
                        }
                    } else null,
                    singleLine = true,
                    enabled = !exporting,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                val modes = listOf(null) + if (hasPhotos) PdfContentMode.entries else listOf(PdfContentMode.TEXT_ONLY)
                modes.forEach { option ->
                    Row(
                        Modifier.fillMaxWidth()
                            .clickable(enabled = !exporting) { mode = option }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            colors = quietRadioColors(),
                            selected = mode == option,
                            onClick = { if (!exporting) mode = option },
                        )
                        Column {
                            Text(if (option == null) "텍스트 파일" else "PDF · ${option.label}")
                            Text(option?.description ?: "글자만 담긴 가벼운 파일로 저장", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                if (exporting) {
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Progress()
                        Spacer(Modifier.width(8.dp))
                        Text("파일 만드는 중…", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (canShare) SecondaryButton(onClick = { doShare() }, enabled = !exporting) { Text("공유") }
                PrimaryButton(
                    onClick = { (if (mode == null) pickText else pickPdf).launch(safeName()) },
                    enabled = !exporting,
                ) { Text("저장") }
            }
        },
        dismissButton = {
            QuietButton(onClick = onDismiss, enabled = !exporting) { Text("취소") }
        },
    )
}
