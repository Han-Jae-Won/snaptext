package com.snaptext.ocr

import java.time.LocalDate

/** Turns the lines read from a board into a memo: a dated title, headings, and one "- " per point. */
object BoardMemo {
    private val bullet = Regex("^[-•·*▶►■□○●◦※✓✔]\\s*")
    /** Numbers and arrows already order the points, so they stay as written. */
    private val ordered = Regex("^(?:\\(?\\d{1,2}[.)]\\s*|[①-⑳]\\s*|[→⇒]|->|=>)")
    /** Written this much larger than the usual line, a line is a heading. */
    private const val HEADING = 1.35f

    fun of(pieces: List<OcrPiece>, date: LocalDate): String {
        val lines = readingLines(pieces.map { it.box to it.text })
            .map { TextLine(it.text.trim().replace(Regex("\\s+"), " "), it.height) }
            .filter { line -> line.text.any(Char::isLetterOrDigit) }
        if (lines.isEmpty()) return ""
        val usual = lines.map { it.height }.sorted()[(lines.size - 1) / 2]
        val sb = StringBuilder("칠판 메모 (${date.year}. ${date.monthValue}. ${date.dayOfMonth}.)\n")
        for (line in lines) {
            val marked = bullet.containsMatchIn(line.text)
            when {
                lines.size > 1 && !marked && !ordered.containsMatchIn(line.text) && line.height >= usual * HEADING ->
                    sb.append('\n').append(line.text)
                ordered.containsMatchIn(line.text) -> sb.append(line.text)
                else -> sb.append("- ").append(line.text.replace(bullet, ""))
            }
            sb.append('\n')
        }
        return sb.toString().trim()
    }
}
