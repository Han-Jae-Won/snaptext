package com.snaptext

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface

/** Draws a book sentence as a picture to post or send. */
object QuoteCard {
    /** [top] to [bottom] is the background, [ink] the text. */
    enum class Look(val label: String, val top: Int, val bottom: Int, val ink: Int, val decor: Decor = Decor.NONE) {
        PAPER("종이", 0xFFF6F1E7.toInt(), 0xFFF6F1E7.toInt(), 0xFF2B2620.toInt(), Decor.FRAME),
        GRID("모눈", 0xFFFCFCFA.toInt(), 0xFFFCFCFA.toInt(), 0xFF24303A.toInt(), Decor.GRID),
        NIGHT("밤", 0xFF101826.toInt(), 0xFF2A3350.toInt(), 0xFFF4F1E8.toInt(), Decor.STARS),
        SUNSET("노을", 0xFF5B3A63.toInt(), 0xFFC9705A.toInt(), 0xFFFFFFFF.toInt()),
        FOREST("숲", 0xFF0B4F45.toInt(), 0xFF0E7C6B.toInt(), 0xFFFFFFFF.toInt()),
    }

    enum class Decor { NONE, FRAME, GRID, STARS }

    enum class Shape(val label: String, val height: Int) { SQUARE("정사각형", 1080), PORTRAIT("세로", 1350), STORY("스토리", 1920) }

    private const val WIDTH = 1080
    private const val MARGIN = 120f
    private const val LINE = 1.6f
    private const val LARGEST = 72
    private const val SMALLEST = 34

    fun draw(quote: Quote, look: Look, shape: Shape): Bitmap {
        val width = WIDTH - 2 * MARGIN
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = look.ink
            typeface = Typeface.create(Typeface.SERIF, Typeface.NORMAL)
        }
        val book = Paint(text).apply { textSize = 32f; alpha = 190 }
        val bookLines = if (quote.book.isBlank()) emptyList() else wrap(quote.book, width) { book.measureText(it) }
        val mark = Paint(text).apply { textSize = 150f; alpha = 90; typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD) }
        val around = 2 * MARGIN + MARK + if (bookLines.isEmpty()) 0f else BOOK_GAP + bookLines.size * BOOK_LINE

        // The largest letters that fit; a very long text gets a taller picture instead of being cut.
        var size = LARGEST
        var lines: List<String>
        while (true) {
            text.textSize = size.toFloat()
            lines = wrap(quote.text, width) { text.measureText(it) }
            if (size <= SMALLEST || lines.size * size * LINE + around <= shape.height) break
            size -= 2
        }
        val block = MARK + lines.size * size * LINE + if (bookLines.isEmpty()) 0f else BOOK_GAP + bookLines.size * BOOK_LINE
        val height = maxOf(shape.height, (block + 2 * MARGIN).toInt())

        val out = Bitmap.createBitmap(WIDTH, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        background(canvas, look, height)
        var y = (height - block) / 2
        canvas.drawText("“", MARGIN - 8f, y + 130f, mark)
        y += MARK
        for (line in lines) {
            // Centred in its line, going by the height of the letters.
            canvas.drawText(line, MARGIN, y + size * LINE / 2 - (text.ascent() + text.descent()) / 2, text)
            y += size * LINE
        }
        y += BOOK_GAP
        for (line in bookLines) {
            canvas.drawText(line, MARGIN, y + BOOK_LINE / 2 - (book.ascent() + book.descent()) / 2, book)
            y += BOOK_LINE
        }
        return out
    }

    private const val MARK = 110f
    private const val BOOK_GAP = 56f
    private const val BOOK_LINE = 48f

    private fun background(canvas: Canvas, look: Look, height: Int) {
        val w = WIDTH.toFloat()
        val h = height.toFloat()
        canvas.drawRect(0f, 0f, w, h, Paint().apply { shader = LinearGradient(0f, 0f, 0f, h, look.top, look.bottom, Shader.TileMode.CLAMP); isDither = true })
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = look.ink; style = Paint.Style.STROKE; strokeWidth = 2f }
        when (look.decor) {
            Decor.NONE -> Unit
            Decor.FRAME -> {
                line.alpha = 70
                canvas.drawRect(48f, 48f, w - 48f, h - 48f, line)
            }
            Decor.GRID -> {
                line.alpha = 22
                var x = 0f
                while (x <= w) { canvas.drawLine(x, 0f, x, h, line); x += 54f }
                var y = 0f
                while (y <= h) { canvas.drawLine(0f, y, w, y, line); y += 54f }
            }
            Decor.STARS -> {
                // Always the same sky.
                val random = java.util.Random(7)
                val star = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = look.ink }
                repeat(90) {
                    star.alpha = 40 + random.nextInt(130)
                    canvas.drawCircle(random.nextFloat() * w, random.nextFloat() * h, 1f + random.nextFloat() * 2.2f, star)
                }
            }
        }
    }

    /** Breaks [text] between words, as Korean is set in books; only a word longer than a whole line is split. */
    fun wrap(text: String, width: Float, measure: (String) -> Float): List<String> = text.trim().lines().flatMap { paragraph ->
        val lines = ArrayList<String>()
        var line = ""
        for (word in paragraph.split(Regex("\\s+")).filter(String::isNotEmpty)) {
            val longer = if (line.isEmpty()) word else "$line $word"
            if (measure(longer) <= width) {
                line = longer
                continue
            }
            if (line.isNotEmpty()) lines += line
            var rest = word
            while (measure(rest) > width && rest.length > 1) {
                var n = rest.length - 1
                while (n > 1 && measure(rest.take(n)) > width) n--
                // Not through the middle of an emoji.
                if (n > 1 && rest[n - 1].isHighSurrogate()) n--
                lines += rest.take(n)
                rest = rest.drop(n)
            }
            line = rest
        }
        if (line.isNotEmpty() || lines.isEmpty()) lines += line
        lines
    }
}
