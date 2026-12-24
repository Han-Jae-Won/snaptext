package com.snaptext.ocr

/** Where a word was found, in pixels of the upright camera picture. */
data class FoundWord(val word: String, val corners: List<Pt>)

data class FindResult(val found: List<FoundWord>, val imageWidth: Int, val imageHeight: Int)

/** "글자 찾기": looks for words in the lines read from the live camera. */
object WordFinder {
    /** Spaces and capitals don't count: menus and labels often leave spaces out, and so does the reader. */
    private fun normal(c: Char): Char? = c.lowercaseChar().takeIf(Char::isLetterOrDigit)
    fun normalized(word: String) = word.mapNotNull(::normal).joinToString("")

    fun find(lines: List<OcrPiece>, words: List<String>): List<FoundWord> {
        val wanted = words.map { it to normalized(it) }.filter { it.second.isNotEmpty() }.distinctBy { it.second }
        if (wanted.isEmpty()) return emptyList()
        return lines.flatMap { line ->
            // Each letter that counts, with the piece of the line it was read in and its place there.
            class Letter(val c: Char, val box: TextBox, val from: Float, val to: Float)
            val parts = line.words.ifEmpty { listOf(OcrWord(line.box, line.text)) }
            val letters = parts.flatMap { part ->
                part.text.mapIndexedNotNull { i, c ->
                    normal(c)?.let { Letter(it, part.box, i.toFloat() / part.text.length, (i + 1f) / part.text.length) }
                }
            }
            val text = String(CharArray(letters.size) { letters[it].c })
            wanted.flatMap { (word, key) ->
                generateSequence(text.indexOf(key)) { text.indexOf(key, it + key.length) }.takeWhile { it >= 0 }.map { at ->
                    val a = letters[at]
                    val b = letters[at + key.length - 1]
                    fun top(l: Letter, f: Float) = between(l.box.corners[0], l.box.corners[1], f)
                    fun bottom(l: Letter, f: Float) = between(l.box.corners[3], l.box.corners[2], f)
                    FoundWord(word, listOf(top(a, a.from), top(b, b.to), bottom(b, b.to), bottom(a, a.from)))
                }.toList()
            }
        }
    }

    private fun between(a: Pt, b: Pt, f: Float) = Pt(a.x + (b.x - a.x) * f, a.y + (b.y - a.y) * f)

    /** From a picture that was turned a quarter to the left back to the upright one, which is [uprightWidth] wide. */
    fun turnedBack(p: Pt, uprightWidth: Int) = Pt(uprightWidth - p.y, p.x)
}
