package com.snaptext.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.delay

/**
 * Saves what the user typed without being asked: shortly after the last key, and when the screen goes away.
 * [edited] is true once [text] was changed by hand; an emptied field is not taken for a wish to lose the text.
 */
@Composable
internal fun KeepEdits(text: String, edited: Boolean, save: (String) -> Unit) {
    val keep by rememberUpdatedState { if (edited && text.isNotBlank()) save(text) }
    LaunchedEffect(text, edited) {
        if (!edited) return@LaunchedEffect
        delay(700)
        keep()
    }
    DisposableEffect(Unit) { onDispose { keep() } }
}
