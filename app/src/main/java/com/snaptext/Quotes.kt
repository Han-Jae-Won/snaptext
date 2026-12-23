package com.snaptext

/** Splits a book page into sentences to pick from. */
object Quotes {
    // After a full stop (and a closing quote mark), but not after the number of a list item ("1. ").
    private val end = Regex("(?<=[.!?。…])(?<!(?:^|\\s)\\d{1,2}\\.)\\s+|(?<=[.!?。…][\"”’'」』)])\\s+|\\n+")

    fun sentences(text: String): List<String> = ChatTools.tidyLines(text).split(end)
        .map(String::trim)
        // Page numbers and stray marks are not sentences.
        .filter { s -> s.count(Char::isLetter) >= 2 }

    /** Picked sentences that stand next to each other stay one quote. */
    fun join(sentences: List<String>, picked: Set<Int>): List<String> {
        val out = ArrayList<String>()
        for (i in picked.filter { it in sentences.indices }.sorted()) {
            if (i - 1 in picked && out.isNotEmpty()) out[out.lastIndex] = out.last() + " " + sentences[i] else out += sentences[i]
        }
        return out
    }
}
