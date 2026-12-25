package com.snaptext.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.snaptext.PcAddress
import com.snaptext.PcCode
import com.snaptext.PcServer
import com.snaptext.PcToken
import com.snaptext.ShareHelper
import com.snaptext.ui.theme.AppShape
import com.snaptext.ui.theme.OnCamera
import com.snaptext.ui.theme.QuietButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Where to point the PC's browser, the pairing code, and how many PCs are listening right now.
 * Follows the network while it is on screen, so a change of Wi-Fi shows the new address.
 */
@Composable
fun PcLinkInfo(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var addresses by remember { mutableStateOf<List<PcAddress>?>(null) }
    var pcs by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            addresses = withContext(Dispatchers.IO) { PcServer.addresses(context) }
            pcs = PcServer.connectedPcs
            delay(1500)
        }
    }
    val small = MaterialTheme.typography.bodySmall
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(modifier.fillMaxWidth()) {
        val list = addresses ?: return@Column
        if (list.isEmpty()) {
            Text("폰과 컴퓨터를 같은 Wi-Fi에 연결하면 주소가 나타나요.", style = MaterialTheme.typography.bodyMedium)
            return@Column
        }
        Text("컴퓨터 브라우저 주소창에 입력하세요", style = small, color = muted)
        list.forEach { a ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    // With more than one network, say which address goes with which.
                    if (list.size > 1) Text(a.network, style = small, color = muted)
                    Text(a.url, style = MaterialTheme.typography.titleMedium)
                }
                QuietButton(onClick = { ShareHelper.copyToClipboard(context, a.url, "주소를 복사했어요.") }) { Text("복사") }
            }
        }
        var code by remember { mutableStateOf(PcCode.current) }
        val displayCode = PcToken.display(code)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("코드  $displayCode", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            QuietButton(onClick = { ShareHelper.copyToClipboard(context, displayCode, "코드를 복사했어요.") }) { Text("복사") }
            QuietButton(onClick = {
                PcServer.newCode(context)
                code = PcCode.current
            }) { Text("새 코드") }
        }
        Text(
            if (pcs > 0) "컴퓨터 ${pcs}대가 연결되어 있어요 · 다른 컴퓨터도 같은 주소와 코드로 연결돼요"
            else "아직 연결된 컴퓨터가 없어요 · 폰과 컴퓨터가 같은 Wi-Fi여야 해요",
            style = small,
            color = if (pcs > 0) MaterialTheme.colorScheme.onSurface else muted,
        )
    }
}

/** Shown for a moment after "컴퓨터로 보내기" when a PC page is already open; the way to connect one more PC. */
@Composable
fun PcSentNotice(pcs: Int, onAddPc: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.background(OnCamera.shade, AppShape).padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("컴퓨터 ${pcs}대로 보냈어요", color = OnCamera.ink, style = MaterialTheme.typography.bodyMedium)
        QuietButton(onClick = onAddPc, color = OnCamera.ink) { Text("다른 컴퓨터 연결", fontWeight = FontWeight.Bold) }
    }
}
