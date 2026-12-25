package com.snaptext.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.automirrored.outlined.StickyNote2
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.automirrored.outlined.WrapText
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.ConfirmationNumber
import androidx.compose.material.icons.outlined.CropFree
import androidx.compose.material.icons.outlined.Difference
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.FormatQuote
import androidx.compose.material.icons.outlined.GTranslate
import androidx.compose.material.icons.outlined.Gesture
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Quiz
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.Sell
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material.icons.outlined.Tag
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.snaptext.Tool
import com.snaptext.ToolUse
import com.snaptext.ui.theme.AppShape
import com.snaptext.ui.theme.ChoiceChip
import com.snaptext.ui.theme.QuietButton

/** A tool that can be used on what is on screen. Greyed out while not [enabled]. */
internal class ToolItem(
    val tool: Tool,
    val enabled: Boolean = true,
    val label: String = tool.label,
    /** Among the first whatever the counts say: something is running that this stops. */
    val inFront: Boolean = false,
    val onClick: () -> Unit,
)

internal val Tool.icon: ImageVector
    get() = when (this) {
        Tool.LANGUAGE -> Icons.Outlined.Language
        Tool.HANDWRITING -> Icons.Outlined.Draw
        Tool.ORIGINAL -> Icons.Outlined.CropFree
        Tool.SELECT -> Icons.Outlined.SelectAll
        Tool.CHAT -> Icons.Outlined.ChatBubbleOutline
        Tool.TRANSLATE -> Icons.Outlined.Translate
        Tool.SPEAK -> Icons.AutoMirrored.Outlined.VolumeUp
        Tool.TAGS -> Icons.Outlined.Tag
        Tool.NOUNS -> Icons.Outlined.Sell
        Tool.AMOUNTS -> Icons.Outlined.Calculate
        Tool.LINES -> Icons.AutoMirrored.Outlined.WrapText
        Tool.COMPARE -> Icons.Outlined.Difference
        Tool.REDACT -> Icons.Outlined.VisibilityOff
        Tool.PHOTO_TRANSLATION -> Icons.Outlined.GTranslate
        Tool.SIGNATURE -> Icons.Outlined.Gesture
        Tool.BOARD -> Icons.AutoMirrored.Outlined.StickyNote2
        Tool.SEND_PC -> Icons.Outlined.Computer
        Tool.TABLE -> Icons.Outlined.TableChart
        Tool.FILE -> Icons.Outlined.SaveAlt
        Tool.PHOTO -> Icons.Outlined.Image
        Tool.QUOTES -> Icons.Outlined.FormatQuote
        Tool.RECEIPT -> Icons.AutoMirrored.Outlined.ReceiptLong
        Tool.QUIZ -> Icons.Outlined.Quiz
        Tool.COUPON -> Icons.Outlined.ConfirmationNumber
    }

/**
 * The "더 하기" button and its sheet: first the few tools this user reaches for, then all of them, each always in
 * the same place. [onUndo] puts a changed result back as it was read and is there only when something was changed.
 */
@Composable
internal fun ToolMenu(items: List<ToolItem>, onOpenCollection: () -> Unit, onUndo: (() -> Unit)? = null) {
    val context = LocalContext.current
    val use = remember { ToolUse.get(context) }
    val counts by use.counts.collectAsState()
    var open by remember { mutableStateOf(false) }
    ChoiceChip(selected = false, onClick = { open = true }, label = { Text("더 하기", color = MaterialTheme.colorScheme.onSurface, maxLines = 1) })
    if (!open) return

    fun run(item: ToolItem) {
        open = false
        use.used(item.tool)
        item.onClick()
    }
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text("더 하기") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (onUndo != null) {
                    Cell("처음 읽은 글로 되돌리기", Icons.Outlined.Refresh, onClick = { open = false; onUndo() }, modifier = Modifier.fillMaxWidth())
                }
                val front = ToolUse.front(items.map { it.tool }, counts)
                ToolGroup("자주 쓰는 기능", items.filter { it.inFront || it.tool in front }, ::run)
                Tool.Group.entries.forEach { group -> ToolGroup(group.label, items.filter { it.tool.group == group }, ::run) }
            }
        },
        confirmButton = { QuietButton(onClick = { open = false }) { Text("닫기") } },
        dismissButton = { QuietButton(onClick = { open = false; onOpenCollection() }) { Text("모아 둔 것 보기") } },
    )
}

@Composable
private fun ToolGroup(label: String, items: List<ToolItem>, onRun: (ToolItem) -> Unit) {
    if (items.isEmpty()) return
    Text(
        label,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp).semantics { heading() },
    )
    items.sortedBy { it.tool }.chunked(2).forEach { pair ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            pair.forEach { Cell(it.label, it.tool.icon, onClick = { onRun(it) }, modifier = Modifier.weight(1f), enabled = it.enabled) }
            if (pair.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun Cell(label: String, icon: ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val colors = MaterialTheme.colorScheme
    val ink = if (enabled) colors.onSurface else colors.onSurfaceVariant.copy(alpha = 0.5f)
    Row(
        modifier.clip(AppShape).clickable(enabled = enabled, role = Role.Button, onClick = onClick).heightIn(min = 48.dp).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium, color = ink)
    }
}

/** The tools that open an [Extra], the same for a result and a record. */
internal fun extraItems(hasPhoto: Boolean, hasText: Boolean, onOpen: (Extra) -> Unit): List<ToolItem> = listOf(
    ToolItem(Tool.SIGNATURE, hasPhoto) { onOpen(Extra.SIGNATURE) },
    ToolItem(Tool.BOARD, hasPhoto) { onOpen(Extra.BOARD) },
    ToolItem(Tool.QUOTES, hasText) { onOpen(Extra.QUOTES) },
    ToolItem(Tool.RECEIPT, hasText) { onOpen(Extra.RECEIPT) },
    ToolItem(Tool.QUIZ, hasText) { onOpen(Extra.QUIZ) },
    ToolItem(Tool.COUPON, hasPhoto) { onOpen(Extra.COUPON) },
)
