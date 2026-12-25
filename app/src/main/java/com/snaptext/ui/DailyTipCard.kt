package com.snaptext.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.FilterNone
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.Spellcheck
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.snaptext.DailyTip
import com.snaptext.Face
import com.snaptext.ui.theme.AppShape
import com.snaptext.ui.theme.appTween
import kotlinx.coroutines.delay

private val DailyTip.icon: ImageVector
    get() = tool?.icon ?: when (this) {
        DailyTip.FIND -> Icons.Outlined.Search
        DailyTip.PRIVATE -> Icons.Outlined.Lock
        DailyTip.BATCH -> Icons.Outlined.FilterNone
        DailyTip.WORDS -> Icons.Outlined.Spellcheck
        DailyTip.PC -> Icons.Outlined.Computer
        DailyTip.SCREEN -> Icons.Outlined.Smartphone
        DailyTip.CHAT -> Icons.Outlined.ChatBubbleOutline
        DailyTip.QR -> Icons.Outlined.QrCode2
        DailyTip.STILL -> Icons.Outlined.AutoFixHigh
        else -> Icons.Outlined.CameraAlt
    }

/** 또박이 with a speech bubble about one feature. [greeting] goes first on the day they meet. */
@Composable
internal fun DailyTipCard(tip: DailyTip, modifier: Modifier = Modifier, greeting: String? = null, onClose: (() -> Unit)? = null) {
    val colors = MaterialTheme.colorScheme
    val shown = remember { Animatable(0f) }
    LaunchedEffect(Unit) { shown.animateTo(1f, appTween()) }
    Row(
        modifier.fillMaxWidth().graphicsLayer {
            alpha = shown.value
            translationY = (1f - shown.value) * 24.dp.toPx()
        },
        verticalAlignment = Alignment.Bottom,
    ) {
        Ttobagi(tip, Modifier.size(width = 72.dp, height = 96.dp))
        Spacer(Modifier.width(8.dp))
        Row(
            Modifier.weight(1f)
                .background(colors.surface, AppShape)
                .border(1.dp, colors.outline, AppShape)
                // Touches on the bubble do not move the camera's focus.
                .pointerInput(Unit) {},
        ) {
            Column(Modifier.weight(1f).padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = if (onClose == null) 16.dp else 0.dp)) {
                if (greeting != null) {
                    Text(greeting, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                }
                Text(tip.title, style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
                Spacer(Modifier.height(4.dp))
                Text(tip.line, style = MaterialTheme.typography.bodyMedium, color = colors.onSurface)
                Spacer(Modifier.height(8.dp))
                Text(tip.where, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            if (onClose != null) {
                IconButton(onClick = onClose) {
                    Icon(Icons.Outlined.Close, contentDescription = "또박이 보내기", tint = colors.onSurfaceVariant, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

private val PaperInk = Color(0xFF1A1A1A)
private val PaperFold = Color(0xFFD9D9D6)

/**
 * A sheet of paper with a face, holding up a sign with the feature's icon. Drawn on a 72 x 96 grid and
 * outlined in white like a sticker, so it can be seen on the camera picture and on dark screens.
 */
@Composable
private fun Ttobagi(tip: DailyTip, modifier: Modifier = Modifier) {
    var blink by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(2800)
            blink = true
            delay(150)
            blink = false
        }
    }
    val icon = rememberVectorPainter(tip.icon)
    Canvas(modifier) {
        val unit = size.width / 72f
        scale(unit, unit, pivot = Offset.Zero) {
            val body = Path().apply {
                moveTo(16f, 38f)
                lineTo(42f, 38f)
                lineTo(54f, 50f)
                lineTo(54f, 82f)
                quadraticTo(54f, 86f, 50f, 86f)
                lineTo(16f, 86f)
                quadraticTo(12f, 86f, 12f, 82f)
                lineTo(12f, 42f)
                quadraticTo(12f, 38f, 16f, 38f)
                close()
            }
            val limbs = Path().apply {
                // Legs
                moveTo(26f, 86f); lineTo(26f, 93f); lineTo(22f, 93f)
                moveTo(41f, 86f); lineTo(41f, 93f); lineTo(45f, 93f)
                // The arm at the side, and the one up with the sign
                moveTo(12f, 66f); quadraticTo(4f, 68f, 5f, 76f)
                moveTo(54f, 66f); quadraticTo(64f, 62f, 58f, 30f)
            }
            val signAt = Offset(42f, 3f)
            val signSize = Size(28f, 28f)
            val round = CornerRadius(6f)

            drawPath(limbs, Color.White, style = line(6f))
            drawPath(body, Color.White, style = line(6f))
            drawRoundRect(Color.White, signAt, signSize, round, style = line(6f))

            drawPath(limbs, PaperInk, style = line(2f))
            drawPath(body, Color.White, style = Fill)
            drawPath(body, PaperInk, style = line(2f))
            val fold = Path().apply { moveTo(42f, 38f); lineTo(42f, 50f); lineTo(54f, 50f); close() }
            drawPath(fold, PaperFold, style = Fill)
            drawPath(fold, PaperInk, style = line(2f))

            drawRoundRect(Color.White, signAt, signSize, round, style = Fill)
            drawRoundRect(PaperInk, signAt, signSize, round, style = line(2f))
            face(tip.face, blink)
        }
        // In real pixels: a scaled-up icon is blurred.
        translate(46f * unit, 7f * unit) {
            with(icon) { draw(Size(20f * unit, 20f * unit), colorFilter = ColorFilter.tint(PaperInk)) }
        }
    }
}

private fun line(width: Float) = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round)

private fun DrawScope.face(face: Face, blink: Boolean) {
    val left = Offset(25f, 60f)
    val right = Offset(41f, 60f)
    fun arc(from: Offset, bend: Offset, to: Offset) = drawPath(
        Path().apply { moveTo(from.x, from.y); quadraticTo(bend.x, bend.y, to.x, to.y) },
        PaperInk,
        style = line(2f),
    )
    fun shut(eye: Offset) = arc(eye + Offset(-3f, 0f), eye + Offset(0f, 2.5f), eye + Offset(3f, 0f))
    fun open(eye: Offset) = if (blink) shut(eye) else drawCircle(PaperInk, 2.4f, eye)
    when (face) {
        Face.SMILE -> { open(left); open(right); arc(Offset(28f, 68f), Offset(33f, 74f), Offset(38f, 68f)) }
        Face.WINK -> {
            open(left)
            arc(right + Offset(-3f, 1f), right + Offset(0f, -3f), right + Offset(3f, 1f))
            arc(Offset(28f, 68f), Offset(35f, 75f), Offset(39f, 67f))
        }
        Face.SCARED -> {
            // Raised brows, a round mouth and a drop of sweat
            open(left); open(right)
            arc(Offset(21f, 55f), Offset(23f, 52f), Offset(27f, 52f))
            arc(Offset(39f, 53f), Offset(43f, 53f), Offset(45f, 56f))
            drawOval(PaperInk, Offset(30f, 67f), Size(6f, 8f), style = line(2f))
            arc(Offset(17f, 53f), Offset(14.5f, 58f), Offset(17f, 58f))
            arc(Offset(17f, 53f), Offset(19.5f, 58f), Offset(17f, 58f))
        }
        Face.SLEEPY -> { shut(left); shut(right); drawOval(PaperInk, Offset(31f, 68f), Size(4f, 4f), style = line(2f)) }
    }
}
