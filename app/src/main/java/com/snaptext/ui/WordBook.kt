package com.snaptext.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.snaptext.CollectionStore
import com.snaptext.WordFixes
import com.snaptext.ui.theme.AppCard
import com.snaptext.ui.theme.ButtonLabel
import com.snaptext.ui.theme.PrimaryButton
import com.snaptext.ui.theme.QuietButton
import com.snaptext.ui.theme.ScreenSurface
import com.snaptext.ui.theme.ScreenTitle
import com.snaptext.ui.theme.Space
import com.snaptext.ui.theme.fieldColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * After a misread word was corrected by hand, offers to correct it on every photo from now on. [read] is the text
 * as the app showed it, [text] what the user made of it. While there is nothing to offer, [otherwise] is shown.
 */
@Composable
internal fun RememberWord(read: String, text: String, edited: Boolean, otherwise: @Composable () -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { CollectionStore.get(context) }
    val known by store.words.items.collectAsStateWithLifecycle()
    var found by remember { mutableStateOf(emptyList<Pair<String, String>>()) }
    var declined by remember { mutableStateOf(emptySet<Pair<String, String>>()) }
    LaunchedEffect(read, text, edited) {
        // Not while typing: half a word is no correction.
        found = emptyList()
        if (!edited) return@LaunchedEffect
        delay(1200)
        found = withContext(Dispatchers.Default) { WordFixes.learn(read, text) }
    }
    val offer = found.firstOrNull { pair -> pair !in declined && known.none { it.wrong == pair.first && it.right == pair.second } }
    if (offer == null) {
        otherwise()
        return
    }
    val (wrong, right) = offer
    AppCard(Modifier.padding(top = 8.dp)) {
        Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                Text("$wrong → $right", style = MaterialTheme.typography.bodyMedium)
                Text("다음부터 자동으로 고칠까요?", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            QuietButton(onClick = {
                scope.launch { toast(context, if (store.addWord(wrong, right)) "내 단어장에 넣었어요." else SAVE_FAILED) }
            }) { Text("기억하기") }
            IconButton(onClick = { declined = declined + (wrong to right) }) {
                Icon(Icons.Outlined.Close, contentDescription = "닫기", modifier = Modifier.size(20.dp))
            }
        }
    }
}

/** "내 단어장": the words that are corrected on every photo. */
@Composable
fun WordBookScreen(onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { CollectionStore.get(context) }
    val words by store.words.items.collectAsStateWithLifecycle()
    var wrong by remember { mutableStateOf("") }
    var right by remember { mutableStateOf("") }
    val deletion = rememberDeletion()
    ScreenSurface(Modifier.imePadding()) {
        ScreenTitle("내 단어장", onBack = onClose)
        LazyColumn(
            Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(horizontal = Space.edge, vertical = Space.item),
            verticalArrangement = Arrangement.spacedBy(Space.item),
        ) {
            item(key = "new") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "자주 틀리게 읽는 이름이나 용어를 넣어 두면 다음 사진부터 알아서 고쳐요. 결과 화면에서 글을 고친 뒤 \"기억하기\"를 눌러도 돼요.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            colors = fieldColors(), value = wrong, onValueChange = { wrong = it.take(WordFixes.MAX_LENGTH) },
                            label = { Text("잘못 읽은 말") }, singleLine = true, modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            colors = fieldColors(), value = right, onValueChange = { right = it.take(WordFixes.MAX_LENGTH) },
                            label = { Text("맞는 말") }, singleLine = true, modifier = Modifier.weight(1f),
                        )
                    }
                    PrimaryButton(
                        onClick = {
                            scope.launch {
                                if (store.addWord(wrong, right)) {
                                    wrong = ""
                                    right = ""
                                } else {
                                    toast(context, SAVE_FAILED)
                                }
                            }
                        },
                        enabled = WordFixes.isUsable(wrong, right),
                        modifier = Modifier.fillMaxWidth(),
                    ) { ButtonLabel("넣기") }
                }
            }
            items(words, key = { it.id }) { fix ->
                AppCard(Modifier.animateItem()) {
                    Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${fix.wrong} → ${fix.right}", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        IconButton(onClick = {
                            scope.launch {
                                val restore = store.words.take(fix.id)
                                if (restore == null) toast(context, SAVE_FAILED) else deletion.gone = Deletion.Gone("${fix.wrong} → ${fix.right}을(를) 뺐어요", restore)
                            }
                        }) {
                            Icon(Icons.Outlined.Close, contentDescription = "${fix.wrong} 빼기", modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        }
        DeletionNotice(deletion, Modifier.padding(16.dp))
    }
}
