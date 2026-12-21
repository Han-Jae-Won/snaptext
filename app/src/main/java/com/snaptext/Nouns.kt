package com.snaptext

import kr.co.shineware.nlp.komoran.constant.DEFAULT_MODEL
import kr.co.shineware.nlp.komoran.core.Komoran

/** One noun and how often it appears. */
data class Noun(val word: String, val count: Int)

/**
 * "명사만 뽑기": Korean nouns (general and proper) found by the KOMORAN morphological analyser,
 * which runs entirely on the phone, plus capitalised English words (names, brands, acronyms).
 */
object Nouns {
    // Loading the dictionary takes about a second the first time; afterwards it is instant.
    private val komoran by lazy { Komoran(DEFAULT_MODEL.LIGHT) }

    /** Blocking; call off the main thread. Nouns in order of first appearance, with counts. */
    fun extract(text: String): List<Noun> {
        if (text.isBlank()) return emptyList()
        val counts = LinkedHashMap<String, Int>()
        text.lines().filter { it.isNotBlank() }.forEach { line ->
            val tokens = runCatching { komoran.analyze(line).tokenList }.getOrNull() ?: return@forEach
            tokens.forEach { t ->
                val word = t.morph.trim()
                val keep = when (t.pos) {
                    // One-letter nouns (것, 수, 때 …) are mostly noise, so they are left out.
                    "NNG", "NNP" -> word.length >= 2
                    "SL" -> word.length >= 2 && word[0].isUpperCase()
                    else -> false
                }
                if (keep) counts[word] = (counts[word] ?: 0) + 1
            }
        }
        return counts.map { (w, c) -> Noun(w, c) }
    }
}
