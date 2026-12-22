package com.snaptext.ocr

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Combines several readings of the same page to get #tags right. A single reading often drops a #
 * or misreads a letter of the tag, and different image sizes make different mistakes.
 *
 * Words of [base] are matched by position with the words of each reading. A word becomes a tag
 * when enough readings saw a # in front of it; its text is then the one most readings agree on.
 * Tags come in rows, so next to a sure tag less is enough: one reading with a #, or a box with
 * room for a # that no reading could make out. All other words are left exactly as they were.
 */
fun voteTags(base: List<OcrPiece>, readings: List<List<OcrWord>>): List<OcrPiece> {
    if (readings.isEmpty()) return base
    return base.map { piece ->
        val words = piece.words
        val seen = words.map { word -> listOf(word.text) + readings.mapNotNull { sameWord(word.box, it) } }
        val tags = seen.map { voteTag(it) }.toMutableList()
        val sure = words.indices.filter { tags[it] != null }
        if (sure.isEmpty()) return@map piece

        val em = sure.sumOf { (words[it].box.width / emWidth(tags[it]!!)).toDouble() }.toFloat() / sure.size
        fun fromNeighbour(i: Int): String? {
            voteTag(seen[i], minVotes = 1)?.let { return it }
            val body = mostCommon(seen[i]) ?: return null
            val spare = words[i].box.width / em - emWidth(body)
            return if (body.first().isLetter() && emWidth(body) <= MAX_SPARE_EM && spare in 0.4f..1.1f) "#$body" else null
        }
        // Outwards from the sure tags, so a run of tags stays a run.
        for (i in words.indices) if (tags[i] == null && i > 0 && tags[i - 1] != null) tags[i] = fromNeighbour(i)
        for (i in words.indices.reversed()) if (tags[i] == null && tags.getOrNull(i + 1) != null) tags[i] = fromNeighbour(i)

        var text = piece.text
        var from = 0
        val nextWords = words.mapIndexed { i, word ->
            val at = text.indexOf(word.text, from)
            if (at < 0) return@mapIndexed word
            val voted = tags[i] ?: word.text
            text = text.replaceRange(at, at + word.text.length, voted)
            from = at + voted.length
            if (voted == word.text) word else word.copy(text = voted)
        }
        if (text == piece.text) piece else piece.copy(text = text, words = nextWords)
    }
}

/** Rough printed width of [s] in ems: a Hangul syllable is one, most Latin letters about half. */
private fun emWidth(s: String): Float = s.sumOf { c ->
    when {
        c in '가'..'힣' -> 1.0
        c in "WMwm@" -> 0.85
        c.isUpperCase() -> 0.7
        c in "iIljtfr1.,!:;'|()" -> 0.33
        else -> 0.55
    }
}.toFloat()

/** The tag that the readings [seen] of one word agree on, or null when it isn't a tag. */
internal fun voteTag(seen: List<String>, minVotes: Int = MIN_HASH_VOTES): String? {
    val words = seen.filter { it.isNotEmpty() }
    val hashes = words.count { it[0] in HASHES }
    if (hashes == 0) return null
    val plain = words.map { it.trimStart(*HASHES) }
    // A # is often read as a letter: "좋사과" or "s사과" is a vote for "#사과" when others have "사과".
    val lookAlike = plain.mapIndexed { i, p -> words[i] == p && p.length > 1 && p.drop(1) in plain }
    if (hashes + lookAlike.count { it } < minVotes) return null
    val bodies = plain.mapIndexed { i, p -> if (lookAlike[i]) p.drop(1) else p }.filter { it.isNotEmpty() }
    return mostCommon(bodies)?.let { "#$it" }
}

/** On a tie the earliest wins. */
private fun mostCommon(texts: List<String>): String? =
    texts.filter { it.isNotEmpty() }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key

/** What [reading] has at the place of [box], or null when nothing there matches it in size. */
private fun sameWord(box: TextBox, reading: List<OcrWord>): String? {
    val h = box.height
    // The # may come apart from its word, and a lost # makes the box start later.
    val parts = reading.filter { w ->
        val cx = (w.box.minX + w.box.maxX) / 2
        cx > box.minX - h && cx < box.maxX && abs(w.box.centerY - box.centerY) < 0.5f * min(h, w.box.height)
    }.sortedBy { it.box.minX }
    fun overlap(w: OcrWord) = min(w.box.maxX, box.maxX) - max(w.box.minX, box.minX)
    val main = parts.maxByOrNull(::overlap) ?: return null
    val boxWidth = box.maxX - box.minX
    val width = main.box.maxX - main.box.minX
    if (overlap(main) < 0.5f * min(width, boxWidth) || width > boxWidth + 1.3f * h) return null
    val before = parts.getOrNull(parts.indexOf(main) - 1)
    val split = before != null && before.text.all { it in HASHES } && main.box.minX - before.box.maxX < 0.6f * h
    return if (split) "#" + main.text else main.text
}

private val HASHES = charArrayOf('#', '＃', '♯')
private const val MIN_HASH_VOTES = 2
/** Longer words are measured too loosely to tell whether a # is missing. */
private const val MAX_SPARE_EM = 3.2f
