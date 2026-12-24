package com.snaptext.ocr

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Text that belongs together, with one box around all of its lines. */
data class TextBlock(val text: String, val box: TextBox, val lineHeight: Float, val lineCount: Int)

/**
 * Lines that were wrapped from one sentence, put together so they can be translated as one. Short lines that
 * merely stand under each other (a menu, a list, table cells) stay apart.
 */
fun textBlocks(pieces: List<OcrPiece>): List<TextBlock> {
    val lines = pieces.filter { it.text.isNotBlank() }
    if (lines.isEmpty()) return emptyList()
    val a = pageAngle(lines.map { it.box })

    class Group(first: TextBox, text: String) {
        val texts = mutableListOf(text)
        var last = first
        var left = first.minX
        var top = first.minY
        var right = first.maxX
        var bottom = first.maxY
        val height = first.height

        fun add(box: TextBox, text: String) {
            texts += text
            last = box
            left = min(left, box.minX)
            top = min(top, box.minY)
            right = max(right, box.maxX)
            bottom = max(bottom, box.maxY)
        }

        fun goesOnWith(box: TextBox, text: String): Boolean {
            val h = max(1f, min(last.height, box.height))
            val edge = max(right, box.maxX)
            return max(last.height, box.height) / h < 1.4f &&
                abs(box.minX - left) < 1.5f * h &&
                box.minY > last.centerY && box.minY - last.maxY < 0.8f * h &&
                last.maxX >= edge - 2.5f * h && edge - left >= 10f * h &&
                texts.last().trimEnd().last() !in ".:!?。" &&
                !listItem.containsMatchIn(text)
        }
    }

    val groups = mutableListOf<Group>()
    for ((box, text) in lines.map { it.box.turned(-a) to it.text.trim() }.sortedBy { it.first.minY }) {
        val group = groups.lastOrNull { it.goesOnWith(box, text) }
        if (group == null) groups += Group(box, text) else group.add(box, text)
    }
    return groups.map { g ->
        val box = TextBox(listOf(Pt(g.left, g.top), Pt(g.right, g.top), Pt(g.right, g.bottom), Pt(g.left, g.bottom)), 0f)
        TextBlock(g.texts.joinToString(" "), box.turned(a), g.height, g.texts.size)
    }
}

/** "1. …", "- …", "• …": a new item, not the rest of the line above. */
private val listItem = Regex("""^(?:[-–*•·※▶■□○●]|\(?\d{1,2}[.)]|[①-⑳])""")

private fun TextBox.turned(by: Float): TextBox {
    val c = cos(by)
    val s = sin(by)
    return TextBox(corners.map { Pt(it.x * c - it.y * s, it.x * s + it.y * c) }, score)
}
