package com.snaptext.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.snaptext.HistoryStore
import com.snaptext.Quote
import com.snaptext.QuoteCard
import com.snaptext.ShareHelper
import com.snaptext.ui.theme.ButtonLabel
import com.snaptext.ui.theme.ChoiceChip
import com.snaptext.ui.theme.PrimaryButton
import com.snaptext.ui.theme.Progress
import com.snaptext.ui.theme.ScreenSurface
import com.snaptext.ui.theme.ScreenTitle
import com.snaptext.ui.theme.SecondaryButton
import com.snaptext.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** "문장 카드": a collected sentence as a picture. */
@Composable
fun QuoteCardScreen(quote: Quote, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var look by remember { mutableStateOf(QuoteCard.Look.PAPER) }
    var shape by remember { mutableStateOf(QuoteCard.Shape.SQUARE) }
    var busy by remember { mutableStateOf(false) }
    val card by produceState<Bitmap?>(null, quote, look, shape) {
        value = withContext(Dispatchers.Default) { QuoteCard.draw(quote, look, shape) }
    }

    fun use(action: suspend (Bitmap) -> Unit) {
        val picture = card ?: return
        if (busy) return
        busy = true
        scope.launch {
            action(picture)
            busy = false
        }
    }
    fun save() = use { picture ->
        val ok = withContext(Dispatchers.IO) {
            HistoryStore.saveToGallery(context, "SnapText_문장_${System.currentTimeMillis()}.png", "image/png") { out ->
                if (!picture.compress(Bitmap.CompressFormat.PNG, 100, out)) error("PNG")
            }
        }
        toast(context, if (ok) "갤러리에 카드를 저장했어요." else SAVE_FAILED)
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) save() else toast(context, "그림을 저장하려면 저장소 권한이 필요해요.")
    }

    ScreenSurface {
        ScreenTitle("문장 카드", onBack = onClose)
        Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = Space.edge, vertical = 8.dp), contentAlignment = Alignment.Center) {
            val shown = card
            if (shown == null) Progress() else Image(
                remember(shown) { shown.asImageBitmap() },
                contentDescription = "만들어진 카드: ${quote.text}",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = Space.edge),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            QuoteCard.Look.entries.forEach { ChoiceChip(selected = it == look, onClick = { look = it }, label = { Text(it.label) }) }
        }
        Row(Modifier.padding(horizontal = Space.edge), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QuoteCard.Shape.entries.forEach { ChoiceChip(selected = it == shape, onClick = { shape = it }, label = { Text(it.label) }) }
        }
        Row(
            Modifier.fillMaxWidth().padding(start = Space.edge, end = Space.edge, top = 4.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PrimaryButton(
                onClick = {
                    use { picture ->
                        val file = withContext(Dispatchers.IO) { runCatching { ShareHelper.writeShareablePng(context, picture) }.getOrNull() }
                        if (file == null) toast(context, SAVE_FAILED) else ShareHelper.openImageShareSheet(context, file)
                    }
                },
                enabled = card != null && !busy,
                modifier = Modifier.weight(1f),
            ) { ButtonLabel("공유") }
            SecondaryButton(
                onClick = {
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
                        ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
                    ) {
                        permission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    } else {
                        save()
                    }
                },
                enabled = card != null && !busy,
                modifier = Modifier.weight(1f),
            ) { ButtonLabel("저장") }
        }
    }
}
