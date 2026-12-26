package com.snaptext.ui

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.snaptext.HistoryStore
import com.snaptext.PdfSourcePage
import com.snaptext.ui.theme.AppCard
import com.snaptext.ui.theme.AppShape
import com.snaptext.ui.theme.ButtonLabel
import com.snaptext.ui.theme.PrimaryButton
import com.snaptext.ui.theme.ScreenSurface
import com.snaptext.ui.theme.ScreenTitle
import com.snaptext.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The pages collected with 여러 장: look them over, take one out, or change their order before joining them. */
@Composable
fun BatchPagesScreen(
    pages: List<PdfSourcePage>,
    onMove: (PdfSourcePage, Int) -> Unit,
    onRemove: (PdfSourcePage) -> Unit,
    onReplace: (Int) -> Unit = {},
    /** How many pages were just taken out and can be put back. */
    removed: Int,
    onUndoRemove: () -> Unit,
    onFinish: () -> Unit,
    onClose: () -> Unit,
) {
    BackHandler(onBack = onClose)
    ScreenSurface {
        ScreenTitle("모은 사진 ${pages.size}장", onBack = onClose)
        Text(
            "이 순서대로 합쳐요. " + if (pages.any { it.historyId == null }) "기록 안 남기기로 찍은 장은 빼면 사라져요." else "빼도 사진은 최근 기록에 남아요.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = Space.edge),
        )
        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = Space.edge, vertical = Space.item),
            verticalArrangement = Arrangement.spacedBy(Space.item),
        ) {
            itemsIndexed(pages, key = { i, page -> page.historyId ?: page.photoFile?.path ?: -i }) { i, page ->
                AppCard(Modifier.animateItem()) {
                    Column(Modifier.padding(start = 12.dp, top = 12.dp, bottom = 4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val photo by produceState<Bitmap?>(null, page.photoFile) {
                                value = withContext(Dispatchers.IO) { page.photoFile?.let { HistoryStore.thumbnail(it) } }
                            }
                            Box(Modifier.size(64.dp).clip(AppShape).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
                                photo?.let { Image(it.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text("${i + 1}번째", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(page.text, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            IconButton(onClick = { onMove(page, -1) }, enabled = i > 0, modifier = Modifier.size(40.dp)) {
                                Icon(Icons.Outlined.KeyboardArrowUp, contentDescription = "위로 옮기기")
                            }
                            IconButton(onClick = { onMove(page, 1) }, enabled = i < pages.lastIndex, modifier = Modifier.size(40.dp)) {
                                Icon(Icons.Outlined.KeyboardArrowDown, contentDescription = "아래로 옮기기")
                            }
                            IconButton(onClick = { onRemove(page) }, modifier = Modifier.size(40.dp)) {
                                Icon(Icons.Outlined.Close, contentDescription = "${i + 1}번째 빼기", modifier = Modifier.size(20.dp))
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            com.snaptext.ui.theme.QuietButton(onClick = { onReplace(i) }) {
                                Text("이 장만 바꾸기")
                            }
                        }
                    }
                }
            }
        }
        if (removed > 0) {
            UndoNotice("${removed}장을 뺐어요", onUndoRemove, Modifier.padding(start = Space.edge, end = Space.edge, bottom = 12.dp))
        }
        PrimaryButton(
            onClick = onFinish,
            modifier = Modifier.fillMaxWidth().padding(start = Space.edge, end = Space.edge, bottom = 12.dp),
        ) { ButtonLabel("한 번에 보기") }
    }
}
