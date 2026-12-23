package com.snaptext.ocr

/**
 * Corrects what was read from a picture of a PDF page with the text the PDF itself holds.
 * The reading decides which lines there are and in what order; the PDF only supplies the right letters.
 * So a scan whose text covers just a footer, or a PDF with garbled text, loses nothing.
 */
object ExactText {
    /** Shorter lines could match by accident. */
    private const val MIN_LETTERS = 4
    /** Up to a quarter of a line may have been misread. */
    private const val MAX_WRONG = 0.25f
    /** Letters the reading may have dropped at either end of a line. */
    private const val MAX_DROPPED = 2

    fun correct(result: OcrResult, exact: String, mergeParagraphs: Boolean): OcrResult {
        if (exact.isBlank() || result.pieces.isEmpty()) return result
        val page = Page(exact)
        val pieces = result.pieces.map { p ->
            val text = page.find(p.text)
            if (text == null || text == p.text) p else p.copy(text = text, words = emptyList())
        }
        if (pieces == result.pieces) return result
        return result.copy(
            text = joinLines(pieces.map { it.box to it.text }, mergeParagraphs = mergeParagraphs).trim(),
            pieces = pieces,
        )
    }

    /** The PDF's text without its spaces, which rarely agree with the ones read. */
    private class Page(private val exact: String) {
        private val at = exact.indices.filter { !exact[it].isWhitespace() }.toIntArray()
        private val letters = CharArray(at.size) { exact[at[it]] }

        /** The part of the page closest to [line]; null when nothing is close or it could be one of several texts. */
        fun find(line: String): String? {
            val want = line.filterNot { it.isWhitespace() }
            val n = want.length
            if (n < MIN_LETTERS || letters.isEmpty()) return null
            // Edit distance of the whole line to any stretch of the page: cost[i] is for the first i letters
            // of the line ending at the current page letter, from[i] where that stretch starts.
            var cost = IntArray(n + 1) { it }
            var from = IntArray(n + 1)
            var nextCost = IntArray(n + 1)
            var nextFrom = IntArray(n + 1)
            var best = (n * MAX_WRONG).toInt() + 1
            val found = LinkedHashSet<String>()
            for (j in letters.indices) {
                nextCost[0] = 0
                nextFrom[0] = j + 1
                for (i in 1..n) {
                    val swap = cost[i - 1] + if (want[i - 1] == letters[j]) 0 else 1
                    val extra = cost[i] + 1
                    val missing = nextCost[i - 1] + 1
                    when {
                        swap <= extra && swap <= missing -> { nextCost[i] = swap; nextFrom[i] = from[i - 1] }
                        extra <= missing -> { nextCost[i] = extra; nextFrom[i] = from[i] }
                        else -> { nextCost[i] = missing; nextFrom[i] = nextFrom[i - 1] }
                    }
                }
                if (nextCost[n] < best) {
                    best = nextCost[n]
                    found.clear()
                }
                if (nextCost[n] == best && best <= n * MAX_WRONG && nextFrom[n] <= j) found += wholeWords(nextFrom[n], j)
                cost = nextCost.also { nextCost = cost }
                from = nextFrom.also { nextFrom = from }
            }
            return found.singleOrNull()
        }

        /** The text of letters [first]..[last], with a word cut at either end completed. */
        private fun wholeWords(first: Int, last: Int): String {
            var a = at[first]
            var b = at[last]
            val start = (a downTo maxOf(0, a - MAX_DROPPED)).firstOrNull { it == 0 || exact[it - 1].isWhitespace() }
            val end = (b..minOf(exact.lastIndex, b + MAX_DROPPED)).firstOrNull { it == exact.lastIndex || exact[it + 1].isWhitespace() }
            if (start != null) a = start
            if (end != null) b = end
            return exact.substring(a, b + 1).replace(Regex("\\s+"), " ")
        }
    }
}
