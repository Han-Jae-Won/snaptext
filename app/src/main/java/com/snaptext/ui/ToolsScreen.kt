package com.snaptext.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.CompareArrows
import androidx.compose.material.icons.outlined.Spellcheck
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.snaptext.CollectionStore
import com.snaptext.HistoryItem
import com.snaptext.Tool
import com.snaptext.ui.theme.AppCard
import com.snaptext.ui.theme.ScreenSurface
import com.snaptext.ui.theme.ScreenTitle
import com.snaptext.ui.theme.Space

/**
 * "도구": the one place for everything that is not taking a photo and reading it. What was collected opens at once;
 * the tools that need a photo or a text ask for a record first and hand it to [onUse].
 */
@Composable
internal fun ToolsScreen(items: List<HistoryItem>, onUse: (Tool, HistoryItem) -> Unit, onClose: () -> Unit) {
    var shelf by remember { mutableStateOf<Shelf?>(null) }
    var words by remember { mutableStateOf(false) }
    var engineCompare by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf<Tool?>(null) }
    shelf?.let {
        CollectionScreen(start = it, onClose = { shelf = null })
        return
    }
    if (words) {
        WordBookScreen(onClose = { words = false })
        return
    }
    if (engineCompare) {
        OcrEngineCompareScreen(historyItems = items, onClose = { engineCompare = false })
        return
    }
    picking?.let { tool ->
        PickRecordScreen(
            title = when (tool) {
                Tool.COMPARE -> "먼저 볼 문서를 골라 주세요"
                Tool.SIGNATURE -> "서명을 찍은 기록을 골라 주세요"
                Tool.BOARD -> "칠판을 찍은 기록을 골라 주세요"
                else -> "보낼 기록을 골라 주세요"
            },
            nothing = "아직 고를 기록이 없어요. 먼저 카메라로 찍어 주세요.",
            items = items,
            // Of a signature often no letter can be read.
            needsText = tool == Tool.COMPARE || tool == Tool.SEND_PC,
            onPick = { picking = null; onUse(tool, it) },
            onClose = { picking = null },
        )
        return
    }

    BackHandler(onBack = onClose)
    val context = LocalContext.current
    val store = remember { CollectionStore.get(context) }
    val quotes by store.quotes.items.collectAsStateWithLifecycle()
    val expenses by store.expenses.items.collectAsStateWithLifecycle()
    val decks by store.decks.items.collectAsStateWithLifecycle()
    val coupons by store.coupons.items.collectAsStateWithLifecycle()
    val fixes by store.words.items.collectAsStateWithLifecycle()
    fun count(n: Int, unit: String, what: String) = if (n == 0) what else "$n$unit 모았어요"

    ScreenSurface {
        ScreenTitle("도구", onBack = onClose)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Space.edge)) {
            Group("모아 둔 것") {
                Entry(Tool.QUOTES.icon, "책 문장", count(quotes.size, "개", "마음에 든 문장을 모으고 카드로 만들어요")) { shelf = Shelf.QUOTES }
                Entry(Tool.RECEIPT.icon, "가계부", count(expenses.size, "건", "영수증 금액을 달마다 더해 줘요")) { shelf = Shelf.LEDGER }
                Entry(Tool.QUIZ.icon, "퀴즈", count(decks.size, "묶음", "외울 글을 빈칸 문제로 풀어요")) { shelf = Shelf.QUIZ }
                Entry(Tool.COUPON.icon, "쿠폰", count(coupons.size, "장", "끝나기 전에 알려 줘요"), last = true) { shelf = Shelf.COUPON }
            }
            Group("기록을 골라서 하기") {
                Entry(Tool.COMPARE.icon, Tool.COMPARE.label, "두 문서를 견주어 달라진 글자를 보여 줘요") { picking = Tool.COMPARE }
                Entry(Tool.SIGNATURE.icon, Tool.SIGNATURE.label, "종이 서명을 배경 없는 그림으로 바꿔요") { picking = Tool.SIGNATURE }
                Entry(Tool.BOARD.icon, Tool.BOARD.label, "칠판에 쓴 글을 메모로 정리해요") { picking = Tool.BOARD }
                Entry(Tool.SEND_PC.icon, Tool.SEND_PC.label, "고른 기록의 글을 컴퓨터로 넘겨요", last = true) { picking = Tool.SEND_PC }
            }
            Group("읽기 돕기") {
                Entry(
                    Icons.Outlined.Spellcheck, "내 단어장",
                    if (fixes.isEmpty()) "자주 틀리게 읽는 이름을 알아서 고쳐요" else "${fixes.size}개를 알아서 고쳐요",
                ) { words = true }
                Entry(
                    Icons.Outlined.CompareArrows, "오프라인 한글 엔진 비교",
                    "ML Kit · PP-OCR · Tesseract4Android 비교",
                    last = true,
                ) { engineCompare = true }
            }
            Spacer(Modifier.padding(bottom = 24.dp))
        }
    }
}

@Composable
private fun Group(title: String, content: @Composable () -> Unit) {
    Text(
        title,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 16.dp, bottom = 8.dp).semantics { heading() },
    )
    AppCard { content() }
}

@Composable
private fun Entry(icon: ImageVector, title: String, detail: String, last: Boolean = false, onClick: () -> Unit) {
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = soft)
        }
        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null, tint = soft)
    }
    if (!last) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}
