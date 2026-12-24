package com.snaptext

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import com.snaptext.ocr.ImageQuality
import com.snaptext.ocr.TextBlock
import com.snaptext.ocr.TextBox
import com.snaptext.ocr.angle
import kotlin.math.abs
import kotlin.math.ceil

/** Draws on a copy of a photo; the photo itself is never changed. */
object PhotoPainter {
    private const val MAX_SIDE = 2560

    /** [photo] with solid black over [boxes]. What was there is gone from the picture, not just hidden. */
    fun covered(photo: Bitmap, boxes: List<TextBox>): Bitmap = drawn(photo) { canvas, _, scale ->
        val paint = Paint().apply { color = Color.BLACK }
        for (box in boxes) {
            val path = Path()
            box.corners.forEachIndexed { i, p -> if (i == 0) path.moveTo(p.x * scale, p.y * scale) else path.lineTo(p.x * scale, p.y * scale) }
            path.close()
            canvas.drawPath(path, paint)
        }
    }

    /** [photo] with each block painted over in the colour around it, and its translation written there. */
    fun translated(photo: Bitmap, blocks: List<Pair<TextBlock, String>>): Bitmap = drawn(photo) { canvas, copy, scale ->
        // Colours are taken before anything is painted, as boxes can touch.
        val colors = blocks.map { (block, _) -> colorsOf(copy, block.box, scale) }
        blocks.forEachIndexed { i, (block, text) ->
            if (text.isBlank()) return@forEachIndexed
            val (paper, ink) = colors[i]
            val lineHeight = block.lineHeight * scale
            val w = block.box.width * scale
            val h = block.box.height * scale
            val pad = lineHeight * 0.12f
            canvas.save()
            canvas.translate(block.box.corners[0].x * scale, block.box.corners[0].y * scale)
            canvas.rotate(Math.toDegrees(block.box.angle().toDouble()).toFloat())
            canvas.drawRect(RectF(-pad, -pad, w + pad, h + pad), Paint().apply { color = paper })
            val layout = fitted(text, w, h + pad, lineHeight, ink)
            canvas.translate(0f, maxOf(0f, (h - layout.height) / 2))
            layout.draw(canvas)
            canvas.restore()
        }
    }

    private fun drawn(photo: Bitmap, draw: (Canvas, Bitmap, Float) -> Unit): Bitmap {
        val sized = ImageQuality.scaledTo(photo, MAX_SIDE)
        val copy = sized.copy(Bitmap.Config.ARGB_8888, true)
        if (sized !== photo) sized.recycle()
        draw(Canvas(copy), copy, copy.width.toFloat() / photo.width)
        return copy
    }

    /** The largest text that fits the box: a translation is often longer than what it replaces. */
    private fun fitted(text: String, w: Float, h: Float, lineHeight: Float, ink: Int): StaticLayout {
        val width = ceil(w).toInt().coerceAtLeast(1)
        var size = lineHeight * 0.8f
        val smallest = lineHeight * 0.36f
        while (true) {
            val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; textSize = size }
            // Chinese and Japanese are written without spaces and break anywhere.
            val longestWord = text.split(' ').maxOf { word -> if (word.any { it in '\u3040'..'\u9fff' }) 0f else paint.measureText(word) }
            val last = size <= smallest
            fun build(maxLines: Int) = StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setIncludePad(false)
                .setMaxLines(maxLines)
                .setEllipsize(TextUtils.TruncateAt.END)
                .build()
            val layout = build(Int.MAX_VALUE)
            if (layout.height <= h && longestWord <= width) return layout
            if (last) return build((h / (layout.height.toFloat() / layout.lineCount)).toInt().coerceAtLeast(1))
            size = maxOf(smallest, size * 0.92f)
        }
    }

    /** The paper's colour (most of the box) and the ink's (what differs from it most). */
    private fun colorsOf(photo: Bitmap, box: TextBox, scale: Float): Pair<Int, Int> {
        val (tl, tr, _, bl) = box.corners
        val seen = ArrayList<Int>(STEPS * STEPS)
        for (iy in 0 until STEPS) for (ix in 0 until STEPS) {
            val u = (ix + 0.5f) / STEPS
            val v = (iy + 0.5f) / STEPS
            val x = ((tl.x + (tr.x - tl.x) * u + (bl.x - tl.x) * v) * scale).toInt()
            val y = ((tl.y + (tr.y - tl.y) * u + (bl.y - tl.y) * v) * scale).toInt()
            if (x in 0 until photo.width && y in 0 until photo.height) seen += photo.getPixel(x, y)
        }
        if (seen.isEmpty()) return Color.WHITE to Color.BLACK
        fun middle(of: List<Int>) = Color.rgb(
            of.map(Color::red).sorted()[of.size / 2], of.map(Color::green).sorted()[of.size / 2], of.map(Color::blue).sorted()[of.size / 2],
        )
        val paper = middle(seen)
        fun off(c: Int) = abs(Color.red(c) - Color.red(paper)) + abs(Color.green(c) - Color.green(paper)) + abs(Color.blue(c) - Color.blue(paper))
        val ink = middle(seen.sortedByDescending(::off).take(maxOf(1, seen.size / 20)))
        return paper to if (contrast(paper, ink) >= 4.5f) ink else if (contrast(paper, Color.BLACK) >= contrast(paper, Color.WHITE)) Color.BLACK else Color.WHITE
    }

    private fun contrast(a: Int, b: Int): Float {
        val x = Color.luminance(a) + 0.05f
        val y = Color.luminance(b) + 0.05f
        return maxOf(x, y) / minOf(x, y)
    }

    private const val STEPS = 40
}
