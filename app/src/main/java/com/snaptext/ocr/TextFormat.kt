package com.snaptext.ocr

/** Formatting options for copying recognized text. */
object CopyTextFormat {
    enum class Mode(val label: String) {
        ORIGINAL("원본 그대로"),
        CLEAN_LINE_BREAKS("줄바꿈 정리"),
    }

    /** Formats [text] with the selected [mode]. */
    fun format(text: String, mode: Mode): String = when (mode) {
        Mode.ORIGINAL -> text
        Mode.CLEAN_LINE_BREAKS -> cleanLineBreaks(text)
    }

    /** Backwards-compatible overload: false = 원본 그대로, true = 줄바꿈 정리. */
    fun format(text: String, singleLine: Boolean): String =
        if (!singleLine) text else cleanLineBreaks(text)

    /**
     * Keeps blank lines as paragraph breaks (`\n\n`) and joins mid-sentence broken lines
     * with a single space so pasted text flows naturally.
     */
    fun cleanLineBreaks(text: String): String {
        if (text.isEmpty()) return ""
        val normalized = text.replace("\r\n", "\n").replace('\r', '\n')
        return normalized
            .split(Regex("""\n[ \t]*\n+"""))
            .map { paragraph ->
                paragraph
                    .lines()
                    .map { it.replace(Regex("""[ \t]+"""), " ").trim() }
                    .filter { it.isNotEmpty() }
                    .joinToString(" ")
            }
            .filter { it.isNotEmpty() }
            .joinToString("\n\n")
    }
}

/** Pure helper for finding all occurrences of a word inside an open document. */
object DocumentSearch {
    fun findRanges(text: String, query: String): List<IntRange> {
        val needle = query.trim()
        if (needle.isEmpty() || text.isEmpty()) return emptyList()
        val matches = mutableListOf<IntRange>()
        var from = 0
        while (from <= text.length - needle.length) {
            val idx = text.indexOf(needle, startIndex = from, ignoreCase = true)
            if (idx < 0) break
            matches += idx until (idx + needle.length)
            from = idx + needle.length.coerceAtLeast(1)
        }
        return matches
    }
}

/**
 * Character error rate (CER, whitespace ignored) benchmark helpers matching models/README.md.
 * Recorded benchmark for models/handwriting-rec-2.onnx: real memo 4 pages (186 chars) = 10.8%.
 */
object HandwritingQuality {
    const val MAX_RECORDED_CER = 0.108
    const val RECORDED_MODEL_SHA256 = "ba2fb742a580ff7698b5dfd214baed41c2d5c96b7871d966082dcabba4861182"

    /** Levenshtein CER ignoring all whitespace characters. */
    fun characterErrorRate(reference: String, hypothesis: String): Double {
        val ref = reference.filterNot { it.isWhitespace() }
        val hyp = hypothesis.filterNot { it.isWhitespace() }
        if (ref.isEmpty()) return if (hyp.isEmpty()) 0.0 else 1.0
        val prev = IntArray(hyp.length + 1) { it }
        val curr = IntArray(hyp.length + 1)
        for (i in 1..ref.length) {
            curr[0] = i
            for (j in 1..hyp.length) {
                val cost = if (ref[i - 1] == hyp[j - 1]) 0 else 1
                curr[j] = minOf(
                    curr[j - 1] + 1,
                    prev[j] + 1,
                    prev[j - 1] + cost,
                )
            }
            System.arraycopy(curr, 0, prev, 0, curr.size)
        }
        return prev[hyp.length].toDouble() / ref.length
    }
}

/** Pure ordering operations for multi-page batch capture before PDF export. */
object BatchPageOrder {
    fun <T> move(pages: List<T>, from: Int, by: Int): List<T> {
        val to = from + by
        if (from !in pages.indices || to !in pages.indices || from == to) return pages
        return pages.toMutableList().apply { add(to, removeAt(from)) }
    }

    fun <T> removeAt(pages: List<T>, index: Int): List<T> {
        if (index !in pages.indices) return pages
        return pages.toMutableList().apply { removeAt(index) }
    }

    /** Replaces only the element at [index], preserving every other element and exact order. */
    fun <T> replaceAt(pages: List<T>, index: Int, replacement: T): List<T> {
        if (index !in pages.indices) return pages
        return pages.toMutableList().apply { set(index, replacement) }
    }
}

/** Date or money candidate extracted from OCR text (always labeled as a candidate because OCR may misread). */
data class ValueCandidate(
    val kind: Kind,
    val display: String,
    val query: String,
) {
    enum class Kind(val label: String) { DATE("날짜"), AMOUNT("금액") }
}

object ResultCandidates {
    private val datePatterns = listOf(
        Regex("""(?:19|20)\d{2}\s*[.\-/년]\s*(?:1[0-2]|0?[1-9])\s*[.\-/월]\s*(?:3[01]|[12]\d|0?[1-9])\s*일?"""),
        Regex("""(?<!\d)(?:1[0-2]|0?[1-9])\s*월\s*(?:3[01]|[12]\d|0?[1-9])\s*일"""),
    )

    fun extract(text: String, maxPerKind: Int = 4): List<ValueCandidate> {
        if (text.isBlank()) return emptyList()
        val dates = LinkedHashSet<String>()
        for (pattern in datePatterns) {
            for (match in pattern.findAll(text)) {
                val cleaned = match.value.trim()
                if (cleaned.isNotEmpty() && dates.none { it.contains(cleaned) }) {
                    dates += cleaned
                    if (dates.size >= maxPerKind) break
                }
            }
            if (dates.size >= maxPerKind) break
        }
        val amounts = com.snaptext.Amounts.find(text)
            .sortedByDescending { it.kind == com.snaptext.AmountKind.TOTAL }
            .map { amount ->
                val raw = com.snaptext.Amounts.amountRegex.findAll(amount.line).lastOrNull()?.value?.trim()
                    ?: com.snaptext.Amounts.format(amount.value)
                com.snaptext.Amounts.format(amount.value) to raw
            }
            .distinctBy { it.first }
            .take(maxPerKind)

        return dates.map { ValueCandidate(ValueCandidate.Kind.DATE, it, it) } +
            amounts.map { (formatted, raw) -> ValueCandidate(ValueCandidate.Kind.AMOUNT, formatted, raw) }
    }
}

