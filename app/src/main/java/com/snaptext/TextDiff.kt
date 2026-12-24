package com.snaptext

import java.text.Normalizer

/**
 * Finds what differs between two texts, word by word. Made for texts read from photos: line breaks, spacing and
 * punctuation around a word depend on the reading, so they don't count as a difference.
 */
object TextDiff {
    /**
     * One place that differs, as character ranges; null where that text has nothing.
     * [at] is where it is in the new text, also when it is only in the old one.
     */
    data class Change(val before: IntRange?, val after: IntRange?, val at: Int)

    /** [same]: how much of the shorter text is also in the other one, from 0 to 1. */
    data class Result(val changes: List<Change>, val same: Float)

    /** A stretch of the new text, or a piece that is only in the old one. [change] is the index of its change. */
    data class Part(val kind: Kind, val text: String, val change: Int? = null)
    enum class Kind { SAME, REMOVED, ADDED }

    fun compare(before: String, after: String): Result {
        val a = words(before)
        val b = words(after)
        val gaps = Matcher(a.map { it.key }, b.map { it.key }, anySpacing = true).gaps()
        val changes = gaps.map {
            Change(chars(a, it.aFrom, it.aTo), chars(b, it.bFrom, it.bTo), b.getOrNull(it.bFrom)?.range?.first ?: after.length)
        }
        val sizeA = a.sumOf { it.key.length }
        val kept = sizeA - gaps.sumOf { gap -> (gap.aFrom until gap.aTo).sumOf { a[it].key.length } }
        val shorter = minOf(sizeA, b.sumOf { it.key.length })
        val same = if (shorter > 0) (kept.toFloat() / shorter).coerceAtMost(1f) else if (a.isEmpty() && b.isEmpty()) 1f else 0f
        return Result(changes, same)
    }

    /** The new text from start to end, with the removed pieces put in where they were. */
    fun parts(before: String, after: String, changes: List<Change>): List<Part> = buildList {
        var at = 0
        changes.forEachIndexed { i, change ->
            if (change.at > at) add(Part(Kind.SAME, after.substring(at, change.at)))
            at = change.at
            change.before?.let { add(Part(Kind.REMOVED, before.substring(it), i)) }
            change.after?.let {
                add(Part(Kind.ADDED, after.substring(it), i))
                at = it.last + 1
            }
        }
        if (at < after.length) add(Part(Kind.SAME, after.substring(at)))
    }

    private fun chars(words: List<Word>, from: Int, to: Int): IntRange? =
        if (from == to) null else words[from].range.first..words[to - 1].range.last

    /** A word as it is compared ([key]) and where it is in the text. */
    internal class Word(val key: String, val range: IntRange)

    private val word = Regex("\\S+")
    private const val LOOSE = ".,;:!?'\"·•…"

    internal fun words(text: String): List<Word> = word.findAll(text).mapNotNull { m ->
        val key = key(m.value)
        if (key.isEmpty()) null else Word(key, m.range)
    }.toList()

    /** The same for writings that look alike, such as curly and straight quotes. */
    private fun key(word: String): String = Normalizer.normalize(word, Normalizer.Form.NFKC)
        .replace(Regex("[‘’`´]"), "'").replace(Regex("[“”]"), "\"").replace(Regex("[‐-―−]"), "-").replace(Regex("[ㆍ・‧∙]"), "·")
        .trim { it in LOOSE || it.isWhitespace() }

    /** Words [aFrom] until [aTo] of the one list stand where [bFrom] until [bTo] are in the other; one may be empty. */
    internal data class Gap(val aFrom: Int, val aTo: Int, val bFrom: Int, val bTo: Int)

    /** Matches up two lists of words. With [anySpacing], "제 1 조" is the same as "제1조". */
    internal class Matcher(private val a: List<String>, private val b: List<String>, private val anySpacing: Boolean) {
        private val gaps = mutableListOf<Gap>()

        fun gaps(): List<Gap> {
            gaps.clear()
            match(0, a.size, 0, b.size)
            // Lone letters that happen to agree in the middle of a rewritten passage don't split it.
            val joined = mutableListOf<Gap>()
            for (gap in gaps) {
                val last = joined.lastOrNull()
                if (last != null && (last.aTo until gap.aFrom).sumOf { a[it].length } <= 1) {
                    joined[joined.lastIndex] = Gap(last.aFrom, gap.aTo, last.bFrom, gap.bTo)
                } else {
                    joined += gap
                }
            }
            return joined
        }

        private fun match(a0: Int, a1: Int, b0: Int, b1: Int) {
            var aFrom = a0
            var bFrom = b0
            var aTo = a1
            var bTo = b1
            while (aFrom < aTo && bFrom < bTo && a[aFrom] == b[bFrom]) { aFrom++; bFrom++ }
            while (aFrom < aTo && bFrom < bTo && a[aTo - 1] == b[bTo - 1]) { aTo--; bTo-- }
            if (aFrom == aTo && bFrom == bTo) return
            if (aFrom == aTo || bFrom == bTo) {
                gaps += Gap(aFrom, aTo, bFrom, bTo)
                return
            }
            if ((aTo - aFrom + 1L) * (bTo - bFrom + 1L) <= MAX_CELLS) return align(aFrom, aTo, bFrom, bTo)
            // Too long to compare every pair: split at words that are in both texts exactly once.
            val anchors = anchors(aFrom, aTo, bFrom, bTo)
            if (anchors.isEmpty()) {
                gaps += Gap(aFrom, aTo, bFrom, bTo)
                return
            }
            for ((i, j) in anchors) {
                match(aFrom, i, bFrom, j)
                aFrom = i + 1
                bFrom = j + 1
            }
            match(aFrom, aTo, bFrom, bTo)
        }

        /** Keeps as many letters as possible: best[i][j] is what can still agree from words i and j on. */
        private fun align(a0: Int, a1: Int, b0: Int, b1: Int) {
            val width = b1 - b0 + 1
            val best = IntArray((a1 - a0 + 1) * width)
            fun at(i: Int, j: Int) = (i - a0) * width + (j - b0)
            for (i in a1 - 1 downTo a0) for (j in b1 - 1 downTo b0) {
                var most = maxOf(best[at(i + 1, j)], best[at(i, j + 1)])
                val same = sameFrom(i, a1, j, b1)
                if (same != 0L) most = maxOf(most, letters(i, aCount(same)) + best[at(i + aCount(same), j + bCount(same))])
                best[at(i, j)] = most
            }
            var i = a0
            var j = b0
            var gapA = i
            var gapB = j
            fun close() { if (gapA < i || gapB < j) gaps += Gap(gapA, i, gapB, j) }
            while (i < a1 && j < b1) {
                val same = sameFrom(i, a1, j, b1)
                if (same != 0L && best[at(i, j)] == letters(i, aCount(same)) + best[at(i + aCount(same), j + bCount(same))]) {
                    close()
                    i += aCount(same)
                    j += bCount(same)
                    gapA = i
                    gapB = j
                } else if (best[at(i, j)] == best[at(i + 1, j)]) {
                    i++
                } else {
                    j++
                }
            }
            i = a1
            j = b1
            close()
        }

        private fun letters(from: Int, count: Int): Int {
            var sum = 0
            for (k in from until from + count) sum += a[k].length
            return sum
        }

        private fun aCount(same: Long) = (same shr 32).toInt()
        private fun bCount(same: Long) = same.toInt()

        /** The fewest words from [i] and [j] on that hold the same letters, as two counts in one number; 0 for none. */
        private fun sameFrom(i: Int, a1: Int, j: Int, b1: Int): Long {
            if (!anySpacing) return if (a[i] == b[j]) (1L shl 32) or 1L else 0L
            var x = i
            var y = j
            var inX = 0
            var inY = 0
            while (true) {
                if (a[x][inX] != b[y][inY]) return 0L
                val endX = ++inX == a[x].length
                val endY = ++inY == b[y].length
                if (endX && endY) return ((x - i + 1L) shl 32) or (y - j + 1L)
                if (endX) { x++; inX = 0 }
                if (endY) { y++; inY = 0 }
                if (x == a1 || y == b1 || x - i >= MAX_SPLIT || y - j >= MAX_SPLIT) return 0L
            }
        }

        private fun anchors(a0: Int, a1: Int, b0: Int, b1: Int): List<Pair<Int, Int>> {
            fun once(words: List<String>, from: Int, to: Int): Map<String, Int> {
                val seen = HashMap<String, Int>()
                for (k in from until to) if (words[k].length >= 3) seen[words[k]] = if (words[k] in seen) -1 else k
                return seen.filterValues { it >= 0 }
            }
            val inB = once(b, b0, b1)
            val pairs = once(a, a0, a1).mapNotNull { (key, i) -> inB[key]?.let { i to it } }.sortedBy { it.first }
            // The longest run of them that is in the same order in both texts.
            val ends = ArrayList<Int>()
            val previous = IntArray(pairs.size) { -1 }
            pairs.forEachIndexed { n, (_, j) ->
                val place = ends.binarySearch { pairs[it].second.compareTo(j) }.let { if (it < 0) -it - 1 else it }
                if (place > 0) previous[n] = ends[place - 1]
                if (place == ends.size) ends += n else ends[place] = n
            }
            return generateSequence(ends.lastOrNull()) { previous[it].takeIf { p -> p >= 0 } }.map { pairs[it] }.toList().asReversed()
        }

        private companion object {
            const val MAX_CELLS = 4_000_000L
            /** Words that one word may be split into. */
            const val MAX_SPLIT = 8
        }
    }
}
