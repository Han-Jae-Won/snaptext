package com.snaptext.ui

import androidx.compose.foundation.background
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.snaptext.ui.theme.AppShape
import com.snaptext.ui.theme.QuietButton
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** How long something that was deleted or changed can be brought back with one tap. */
internal const val UNDO_MS = 5_000L

/** What the user did last to the text on screen. */
internal enum class Change {
    /** Typing goes on for a while and counts as one change. */
    TYPED,
    /** Lines picked on the photo, which can throw typed text away. */
    PICKED,
    /** A tool put another text in place. */
    REPLACED,
}

/** The last change to a text, which can be taken back until [UNDO_MS] after it. */
internal class TextUndo {
    private var change: Change? = null
    private var back by mutableStateOf<(() -> Unit)?>(null)
    /** Goes up with every change, which starts the wait anew. */
    var turn by mutableIntStateOf(0)
        private set
    val available get() = back != null

    /** To be called before the change; [restore] puts everything back as it is now. */
    fun before(next: Change, restore: () -> Unit) {
        if (back == null || next != change || next == Change.REPLACED) back = restore
        change = next
        turn++
    }

    fun undo() {
        val restore = back
        back = null
        restore?.invoke()
    }

    fun forget() { back = null }
}

/** [key] stands for the text on screen: another one starts with nothing to take back. */
@Composable
internal fun rememberTextUndo(key: Any?): TextUndo {
    val undo = remember(key) { TextUndo() }
    LaunchedEffect(undo, undo.turn) {
        delay(UNDO_MS)
        undo.forget()
    }
    return undo
}

/** Things deleted from a list of the app, which can be put back for a few seconds. */
internal class Deletion {
    class Gone(val text: String, val restore: suspend () -> Boolean)
    var gone by mutableStateOf<Gone?>(null)
}

@Composable
internal fun rememberDeletion(): Deletion {
    val deletion = remember { Deletion() }
    LaunchedEffect(deletion.gone) {
        if (deletion.gone == null) return@LaunchedEffect
        delay(UNDO_MS)
        deletion.gone = null
    }
    return deletion
}

/** Shows [UndoNotice] while there is something to put back. */
@Composable
internal fun DeletionNotice(deletion: Deletion, modifier: Modifier) {
    val gone = deletion.gone ?: return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    UndoNotice(
        gone.text,
        onUndo = {
            deletion.gone = null
            scope.launch { if (!gone.restore()) toast(context, SAVE_FAILED) }
        },
        modifier = modifier,
    )
}

/** One line at the bottom saying what was just done, with the way back. */
@Composable
internal fun UndoNotice(text: String, onUndo: () -> Unit, modifier: Modifier) {
    Row(
        modifier.fillMaxWidth().background(MaterialTheme.colorScheme.inverseSurface, AppShape).padding(start = 16.dp, end = 4.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text,
            color = MaterialTheme.colorScheme.inverseOnSurface,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        QuietButton(onClick = onUndo, color = MaterialTheme.colorScheme.inverseOnSurface) { Text("되돌리기", fontWeight = FontWeight.Bold) }
    }
}
