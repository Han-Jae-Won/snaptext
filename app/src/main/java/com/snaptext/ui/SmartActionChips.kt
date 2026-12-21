package com.snaptext.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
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
fun SmartActionChips(text: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val actions = remember(text) { SmartActions.extract(text) }
    if (actions.isEmpty()) return

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        actions.forEach { action ->
            val icon = when (action.type) {
                SmartActionType.URL -> Icons.Filled.Language
                SmartActionType.EMAIL -> Icons.Filled.Email
                SmartActionType.PHONE -> Icons.Filled.Phone
                SmartActionType.ACCOUNT -> Icons.Filled.ContentCopy
                SmartActionType.CONTACT -> Icons.Filled.PersonAdd
                SmartActionType.EVENT -> Icons.Filled.Event
                SmartActionType.ADDRESS -> Icons.Filled.Place
                SmartActionType.PARCEL -> Icons.Filled.LocalShipping
                SmartActionType.WIFI -> Icons.Filled.Wifi
            }
            AssistChip(
                onClick = { SmartActions.execute(context, action) },
                label = { Text(action.label, maxLines = 1) },
                leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp)) },
            )
        }
    }
}
