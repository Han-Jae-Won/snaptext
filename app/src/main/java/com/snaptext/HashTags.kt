package com.snaptext

/** "# 태그만": pulls the hashtags out of recognised text and drops everything else. */
object HashTags {
    /**
     * Tags in order of first appearance, each once, written as "#tag".
     *
     * A tag is # followed by letters, digits or underscores. Tolerates what OCR does to them: one
     * space after the # ("# 사과"), tags stuck together ("#a#b") and look-alike signs (＃, ♯).
     * A # that is part of something else is skipped: C#, page.html#top, &#39;, ## headings.
     */
    fun extract(text: String): List<String> {
        val s = text.replace('＃', '#').replace('♯', '#')
        val tags = LinkedHashSet<String>()
        var lastTagEnd = -1
        var i = 0
        while (i < s.length) {
            if (s[i] != '#') {
                i++
                continue
            }
            val start = i
            while (i < s.length && s[i] == '#') i++
            if (i - start > 1) continue
            val before = s.getOrNull(start - 1)
            if (start != lastTagEnd && before != null && belongsToWord(before)) continue
            // After a space only a word counts, so "# 5" (number five) is not a tag but "#5" is.
            val bodyStart = if (s.getOrNull(i) == ' ' && s.getOrNull(i + 1)?.isLetter() == true) i + 1 else i
            var end = bodyStart
            while (end < s.length && isTagChar(s[end])) end++
            if (end == bodyStart) continue
            tags += "#" + s.substring(bodyStart, end)
            lastTagEnd = end
            i = end
        }
        return tags.toList()
    }

    /** The tags on one line, ready to paste: "#a #사과 #bee". Empty when there are none. */
    fun join(text: String): String = extract(text).joinToString(" ")

    private fun isTagChar(c: Char) = c.isLetterOrDigit() || c == '_'

    // Hangul right before a # is most likely a space the OCR missed, so only these block a tag.
    private fun belongsToWord(c: Char) = c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c == '/' || c == '&'
}
