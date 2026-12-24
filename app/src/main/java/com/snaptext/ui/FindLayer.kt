package com.snaptext.ui

import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FlashlightOff
import androidx.compose.material.icons.outlined.FlashlightOn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.snaptext.ocr.FindResult
import com.snaptext.ocr.WordFinder
import com.snaptext.ui.theme.AppShape
import com.snaptext.ui.theme.OnCamera
import com.snaptext.ui.theme.QuietButton
import com.snaptext.ui.theme.Space
import kotlin.math.max

private const val MAX_SAVED = 30

/** "글자 찾기" over the live camera: everything darkens except the places where the words stand. */
@Composable
fun FindLayer(
    result: FindResult?,
    saved: List<String>,
    onSaved: (List<String>) -> Unit,
    onWords: (List<String>) -> Unit,
    torchOn: Boolean,
    onTorch: () -> Unit,
    onClose: () -> Unit,
) {
    BackHandler(onBack = onClose)
    val view = LocalView.current
    val focus = LocalFocusManager.current
    var typed by rememberSaveable { mutableStateOf("") }
    var chosen by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val words = (listOf(typed.trim()) + chosen).filter { WordFinder.normalized(it).isNotEmpty() }.distinctBy(WordFinder::normalized)
    LaunchedEffect(words) { onWords(words) }
    // Pointing the phone at a shelf for a while is not touching it.
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    val found = result?.found.orEmpty().filter { hit -> words.any { it == hit.word } }
    LaunchedEffect(found.isNotEmpty()) {
        if (found.isNotEmpty()) view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    }

    Box(Modifier.fillMaxSize()) {
        if (result != null && found.isNotEmpty()) Spotlights(result.copy(found = found))

        Column(
            Modifier.fillMaxWidth().background(OnCamera.shade).statusBarsPadding().padding(top = 4.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(Modifier.padding(start = 8.dp, end = Space.edge), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "글자 찾기 닫기", tint = OnCamera.ink)
                }
                OutlinedTextField(
                    value = typed,
                    onValueChange = { typed = it.take(40) },
                    placeholder = { Text("찾을 낱말") },
                    singleLine = true,
                    trailingIcon = if (typed.isEmpty()) null else {
                        { IconButton(onClick = { typed = "" }) { Icon(Icons.Outlined.Close, contentDescription = "낱말 지우기") } }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                    shape = AppShape,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = OnCamera.ink, unfocusedTextColor = OnCamera.ink, cursorColor = OnCamera.ink,
                        focusedBorderColor = OnCamera.ink, unfocusedBorderColor = OnCamera.inkSoft,
                        focusedPlaceholderColor = OnCamera.inkSoft, unfocusedPlaceholderColor = OnCamera.inkSoft,
                        focusedTrailingIconColor = OnCamera.ink, unfocusedTrailingIconColor = OnCamera.ink,
                    ),
                    modifier = Modifier.weight(1f),
                )
            }
            val word = typed.trim()
            val canSave = WordFinder.normalized(word).isNotEmpty() && word !in saved && saved.size < MAX_SAVED
            if (saved.isNotEmpty() || canSave) {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = Space.edge),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (canSave) {
                        QuietButton(
                            onClick = {
                                onSaved(listOf(word) + saved)
                                chosen = listOf(word) + chosen
                                typed = ""
                            },
                            color = OnCamera.ink,
                        ) { Text("\"${word.take(12)}\" 저장", fontWeight = FontWeight.Bold) }
                    }
                    saved.forEach { w -> SavedWord(w, w in chosen) { on -> chosen = if (on) chosen + w else chosen - w } }
                    val gone = saved.filter { it in chosen }
                    if (gone.isNotEmpty()) {
                        QuietButton(onClick = { onSaved(saved - gone.toSet()); chosen = emptyList() }, color = OnCamera.inkSoft) { Text("고른 낱말 삭제") }
                    }
                }
            }
        }

        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(OnCamera.shade).imePadding().navigationBarsPadding()
                .padding(start = Space.edge, end = 12.dp, top = 8.dp, bottom = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when {
                        words.isEmpty() -> "찾을 낱말을 적고 책장, 메뉴판, 성분표를 비춰 보세요."
                        found.isEmpty() -> "찾는 중… 천천히, 가까이 비춰 보세요."
                        else -> found.groupBy { it.word }.entries.joinToString(" · ") { (w, hits) -> "$w ${hits.size}곳" }
                    },
                    color = OnCamera.ink,
                    style = if (found.isEmpty()) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                )
                IconButton(onClick = onTorch) {
                    Icon(
                        if (torchOn) Icons.Outlined.FlashlightOn else Icons.Outlined.FlashlightOff,
                        contentDescription = if (torchOn) "손전등 켜짐" else "손전등 꺼짐",
                        tint = OnCamera.ink,
                    )
                }
            }
            Text(
                "작거나 흐린 글자는 놓칠 수 있어요. 알레르기 성분은 꼭 직접 확인하세요.",
                color = OnCamera.inkSoft,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun SavedWord(word: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Text(
        word,
        color = if (on) Color.Black else OnCamera.ink,
        style = MaterialTheme.typography.bodyMedium,
        maxLines = 1,
        modifier = Modifier.clip(AppShape)
            .background(if (on) Color.White else Color.Transparent)
            .border(1.dp, if (on) Color.White else OnCamera.inkSoft, AppShape)
            .toggleable(value = on, role = Role.Checkbox, onValueChange = onChange)
            .padding(horizontal = 12.dp, vertical = 12.dp),
    )
}

@Composable
private fun Spotlights(result: FindResult) {
    Canvas(Modifier.fillMaxSize()) {
        // Same mapping as the preview (FILL_CENTER).
        val scale = max(size.width / result.imageWidth, size.height / result.imageHeight)
        val offX = (size.width - result.imageWidth * scale) / 2f
        val offY = (size.height - result.imageHeight * scale) / 2f
        val lit = Path()
        result.found.forEach { hit ->
            hit.corners.forEachIndexed { i, p ->
                val x = offX + p.x * scale
                val y = offY + p.y * scale
                if (i == 0) lit.moveTo(x, y) else lit.lineTo(x, y)
            }
            lit.close()
        }
        val dark = Path().apply {
            fillType = PathFillType.EvenOdd
            addRect(androidx.compose.ui.geometry.Rect(0f, 0f, size.width, size.height))
            addPath(lit)
        }
        drawPath(dark, Color(0x99000000))
        drawPath(lit, Color.White, style = Stroke(3.dp.toPx(), join = StrokeJoin.Round))
    }
}
