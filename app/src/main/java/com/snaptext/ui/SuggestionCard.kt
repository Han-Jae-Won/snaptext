package com.snaptext.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.ConfirmationNumber
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.snaptext.Amounts
import com.snaptext.CollectionStore
import com.snaptext.SmartActionType
import com.snaptext.SmartActions
import com.snaptext.Suggestion
import com.snaptext.Suggestions
import com.snaptext.execute
import com.snaptext.ui.theme.AppCard

/**
 * What the text can be used for right away: one large button when it is clearly a receipt, a coupon, a business
 * card or something with an ID number, and the small buttons for the numbers, dates and links in it.
 */
@Composable
internal fun NextSteps(
    text: String,
    historyId: Long?,
    /** This document is not kept, so there is no offer to keep it somewhere. */
    private: Boolean = false,
    onRedact: () -> Unit,
    onOpen: (Extra) -> Unit,
) {
    val suggestion = remember(text, private) { Suggestions.of(text).takeIf { !private || it is Suggestion.Personal } }
    if (suggestion != null) SuggestionCard(suggestion, historyId, onRedact, onOpen)
    SmartActionChips(
        text,
        hidden = when (suggestion) {
            is Suggestion.Card -> setOf(SmartActionType.CONTACT)
            // The day something was bought or runs out is not an appointment, and the shop's registration number no account.
            is Suggestion.Receipt -> setOf(SmartActionType.EVENT, SmartActionType.ACCOUNT)
            is Suggestion.CouponUntil -> setOf(SmartActionType.EVENT)
            // An ID number split in two looks like one.
            is Suggestion.Personal -> setOf(SmartActionType.ACCOUNT)
            null -> emptySet()
        },
    )
}

@Composable
private fun SuggestionCard(suggestion: Suggestion, historyId: Long?, onRedact: () -> Unit, onOpen: (Extra) -> Unit) {
    val context = LocalContext.current
    when (suggestion) {
        is Suggestion.Receipt -> {
            val expenses by remember { CollectionStore.get(context) }.expenses.items.collectAsState()
            val written = historyId != null && expenses.any { it.sourceId == historyId }
            val guess = suggestion.guess
            BigAction(
                Icons.AutoMirrored.Outlined.ReceiptLong,
                if (written) "가계부에 적은 영수증" else "가계부에 적기",
                if (written) "눌러서 고쳐요" else listOfNotNull(guess.amount?.let(Amounts::format), guess.store.ifBlank { null }).joinToString(" · "),
            ) { onOpen(Extra.RECEIPT) }
        }
        is Suggestion.CouponUntil -> BigAction(
            Icons.Outlined.ConfirmationNumber,
            "끝나기 전에 알림 받기",
            listOfNotNull(suggestion.guess.until?.let { "${it.label()}까지" }, suggestion.guess.name.ifBlank { null }).joinToString(" · "),
        ) { onOpen(Extra.COUPON) }
        is Suggestion.Personal -> BigAction(
            Icons.Outlined.VisibilityOff,
            "개인정보 가리기",
            if (suggestion.idCard) "신분증이면 보내기 전에 가려 두세요" else "주민번호처럼 보이는 번호가 있어요",
            onRedact,
        )
        is Suggestion.Card -> BigAction(
            Icons.Outlined.PersonAdd,
            "연락처에 저장",
            listOfNotNull(suggestion.contact.extras["name"], suggestion.contact.extras["phone"]).joinToString(" · "),
        ) { SmartActions.execute(context, suggestion.contact) }
    }
}

@Composable
private fun BigAction(icon: ImageVector, title: String, detail: String, onClick: () -> Unit) {
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    AppCard(Modifier.padding(top = 8.dp)) {
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(detail, style = MaterialTheme.typography.bodyMedium, color = soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null, tint = soft)
        }
    }
}
