package com.snaptext.ocr

/** Formatting options for copying recognized text. */
object CopyTextFormat {
    enum class Mode(val label: String) {
        KEEP_LINE_BREAKS("줄바꿈 그대로 복사"),
        SINGLE_LINE("한 줄로 합쳐 복사"),
    }

    /** Returns [text] as-is, or collapses all line breaks and surrounding spaces into single spaces. */
    fun format(text: String, singleLine: Boolean): String {
        if (!singleLine) return text
        return text
            .replace(Regex("""\r\n|\r|\n"""), " ")
            .replace(Regex("""[ \t]+"""), " ")
            .trim()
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
}
