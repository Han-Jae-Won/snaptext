package com.snaptext.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.LocalShipping
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.snaptext.SmartActionType
import com.snaptext.SmartActions
import com.snaptext.execute

@Composable
fun SmartActionChips(text: String, modifier: Modifier = Modifier, hidden: Set<SmartActionType> = emptySet()) {
    val context = LocalContext.current
    val actions = remember(text, hidden) { SmartActions.extract(text).filter { it.type !in hidden } }
    if (actions.isEmpty()) return

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        actions.forEach { action ->
            val icon = when (action.type) {
                SmartActionType.URL -> Icons.Outlined.Language
                SmartActionType.EMAIL -> Icons.Outlined.Email
                SmartActionType.PHONE -> Icons.Outlined.Phone
                SmartActionType.ACCOUNT -> Icons.Outlined.ContentCopy
                SmartActionType.CONTACT -> Icons.Outlined.PersonAdd
                SmartActionType.EVENT -> Icons.Outlined.Event
                SmartActionType.ADDRESS -> Icons.Outlined.Place
                SmartActionType.PARCEL -> Icons.Outlined.LocalShipping
                SmartActionType.WIFI -> Icons.Outlined.Wifi
            }
            AssistChip(
                colors = AssistChipDefaults.assistChipColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    leadingIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
                onClick = { SmartActions.execute(context, action) },
                label = { Text(action.label, maxLines = 1) },
                leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp)) },
            )
        }
    }
}
