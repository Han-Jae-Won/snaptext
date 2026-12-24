package com.snaptext

import com.snaptext.ocr.OcrResult

/** "내 단어장": wherever a photo reads as [wrong], [right] is meant. */
data class WordFix(val id: Long, val wrong: String, val right: String)

/** Corrects words that are misread again and again, such as names, and finds such words in what the user corrected. */
object WordFixes {
    const val MAX_LENGTH = 30

    /** Endings that may follow a word without being part of it. */
    private val endings = listOf(
        "으로부터", "에게서", "이라고", "으로서", "으로써", "에서는", "에게는", "까지", "부터", "에게", "에서", "한테", "께서", "보다", "처럼",
        "이나", "이랑", "라고", "이고", "이며", "으로", "하고", "은", "는", "이", "가", "을", "를", "의", "에", "와", "과", "도", "로", "만", "께", "님", "씨",
    )
    private const val EDGE = "[\\p{L}\\p{N}]"

    /**
     * [text] with every misread word corrected. Only whole words, with or without an ending ("김천수는"), so a
     * word that merely contains one stays as it is. What was corrected is not corrected again.
     */
    fun apply(text: String, fixes: List<WordFix>): String {
        if (fixes.isEmpty() || text.isEmpty()) return text
        val rights = fixes.associate { spaced(it.wrong) to it.right }
        return pattern(rights.keys).replace(text) { m -> rights[spaced(m.value)] ?: m.value }
    }

    private fun spaced(s: String) = s.trim().replace(Regex("\\s+"), " ")

    private fun pattern(words: Collection<String>): Regex {
        val any = words.sortedByDescending { it.length }.joinToString("|") { w -> w.split(' ').joinToString("[ \\u00A0]+") { Regex.escape(it) } }
        return Regex("(?<!$EDGE)(?:$any)(?=(?:${endings.joinToString("|")})?(?!$EDGE))")
    }

    fun apply(result: OcrResult, fixes: List<WordFix>): OcrResult {
        if (fixes.isEmpty()) return result
        val pieces = result.pieces.map { p ->
            val text = apply(p.text, fixes)
            // The boxes of the single words no longer fit the text.
            if (text == p.text) p else p.copy(text = text, words = emptyList())
        }
        return result.copy(text = apply(result.text, fixes), pieces = pieces)
    }

    /**
     * Words the user corrected between [before] and [after], as (wrong, right). Only those that look like a
     * misreading: a similar word in the same place. A reworded sentence or a changed number is not one.
     */
    fun learn(before: String, after: String): List<Pair<String, String>> {
        val a = before.split(Regex("\\s+")).filter(String::isNotEmpty)
        val b = after.split(Regex("\\s+")).filter(String::isNotEmpty)
        return TextDiff.Matcher(a, b, anySpacing = false).gaps().flatMap { gap ->
            val old = a.subList(gap.aFrom, gap.aTo)
            val new = b.subList(gap.bFrom, gap.bTo)
            when {
                old.isEmpty() || new.isEmpty() -> emptyList()
                old.size == new.size -> old.zip(new)
                old.size <= 3 && new.size <= 3 -> listOf(old.joinToString(" ") to new.joinToString(" "))
                else -> emptyList()
            }
        }.mapNotNull { (wrong, right) -> misreading(wrong, right) }.distinct()
    }

    private fun misreading(old: String, new: String): Pair<String, String>? {
        fun bare(s: String) = s.trim { !it.isLetterOrDigit() }
        var wrong = bare(old)
        var right = bare(new)
        // "김천수는" teaches the name, not the name with its ending. Short words may only look as if they had one.
        endings.firstOrNull { wrong.endsWith(it) && right.endsWith(it) && wrong.length - it.length >= 3 && right.length - it.length >= 3 }?.let {
            wrong = wrong.dropLast(it.length)
            right = right.dropLast(it.length)
        }
        if (wrong == right || !isUsable(wrong, right)) return null
        // An amount or a date is right on one photo and wrong on the next.
        if (wrong.filter(Char::isDigit) != right.filter(Char::isDigit)) return null
        val x = letters(wrong)
        val y = letters(right)
        return if (distance(x, y) * 2 <= maxOf(x.length, y.length)) wrong to right else null
    }

    /** Whether the pair can be kept: a single letter or a bare number would change far too much. */
    fun isUsable(wrong: String, right: String): Boolean {
        val w = wrong.trim()
        return w != right.trim() && right.isNotBlank() && w.length in 2..MAX_LENGTH && right.trim().length <= MAX_LENGTH &&
            w.any(Char::isLetter) && w.first().isLetterOrDigit() && w.last().isLetterOrDigit()
    }

    /** What the list looks like once [wrong] is to be read as [right]; new entries get [id]. */
    fun add(fixes: List<WordFix>, wrong: String, right: String, id: Long): List<WordFix> {
        val w = spaced(wrong)
        val r = spaced(right)
        // Going back on an earlier fix takes that one out; it doesn't make the right word wrong everywhere.
        val undoes = fixes.any { it.wrong == r && it.right == w }
        val kept = fixes.mapNotNull { fix ->
            when {
                fix.wrong == w -> null
                // The photo said fix.wrong, the app made it w, and the user made that r.
                fix.right == w -> fix.copy(right = r).takeIf { it.wrong != it.right }
                else -> fix
            }
        }
        return if (undoes || !isUsable(w, r)) kept else listOf(WordFix(id, w, r)) + kept
    }

    /** Hangul taken apart, so that 천 and 철 differ by a third and not altogether. */
    private fun letters(s: String) = buildString {
        for (c in s.lowercase()) when {
            c.isWhitespace() -> {}
            c in '가'..'힣' -> {
                val n = c - '가'
                append('\u1100' + n / 588).append('\u1161' + n % 588 / 28)
                if (n % 28 > 0) append('\u11A7' + n % 28)
            }
            else -> append(c)
        }
    }

    private fun distance(a: String, b: String): Int {
        var row = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val next = IntArray(b.length + 1)
            next[0] = i
            for (j in 1..b.length) {
                next[j] = minOf(row[j] + 1, next[j - 1] + 1, row[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            }
            row = next
        }
        return row[b.length]
    }
}
