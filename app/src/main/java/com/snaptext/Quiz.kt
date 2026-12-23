package com.snaptext

/** A sentence and the words in it that could be blanked, best first. */
data class QuizDraft(val text: String, val answers: List<String>)

/** Makes fill-in-the-blank cards by rule: terms being explained, figures with a unit, and nouns. No model involved. */
object Quiz {
    const val MAX_CARDS = 50
    private const val BLANK = "＿＿＿"
    private const val MIN_LETTERS = 8
    private const val MAX_LENGTH = 200

    private val vocabulary = Regex("^([A-Za-z][A-Za-z' -]*[A-Za-z])\\s*[:：=–-]?\\s*([가-힣][가-힣\\s,~()/]*)$")
    private val definition = Regex("^(?:[-•·*]\\s*|\\d{1,2}[.)]\\s*)?([가-힣A-Za-z][가-힣A-Za-z0-9 ]{0,18}?)\\s*(?:[:：=]\\s*|\\s[-–]\\s).{4,}$")
    private val figure = Regex("(?<![\\d.,])\\d[\\d,.]*\\s?(?:년대|년|세기|월|일|시간|시|분|초|퍼센트|%|℃|도|원|명|개|번|배|살|세|km|cm|mm|kg|g|m|조|억|만)|(?<![\\d.,])\\d{2,}(?:[,.]\\d+)*(?!\\d)")
    private val word = Regex("[가-힣A-Za-z][가-힣A-Za-z0-9]*")
    private val particle = Regex("(?:에서는|에서|에게|으로|까지|부터|이라는|라는|이란|란|은|는|이|가|을|를|의|에|로|와|과|도|만)$")
    private val verbLike = Regex("(?:다|요|고|며|면|서|한|된|할|될|하는|되는|하여|있는|없는|그리고|그러나|하지만|또한|따라서)$")

    /** [nouns] come from [Nouns]; without them, words are guessed by their endings. */
    fun drafts(text: String, nouns: List<Noun>): List<QuizDraft> {
        val counts = nouns.associate { it.word to it.count }
        val used = HashSet<String>()
        return sentences(text).distinct().filter { it.length <= MAX_LENGTH }.mapNotNull { s ->
            val answers = answers(s, counts)
            if (answers.isEmpty()) return@mapNotNull null
            // A word already asked for goes to the back, so the cards don't all ask the same thing.
            val sorted = answers.sortedBy { it in used }
            used += sorted[0]
            QuizDraft(s, sorted)
        }.take(MAX_CARDS)
    }

    /** Glossary lines end without a full stop, so they are kept apart instead of being joined with the next line. */
    private fun sentences(text: String): List<String> {
        val blocks = ArrayList<String>()
        var open = false
        for (line in text.lines().map(String::trim)) {
            val alone = definition.matches(line) || vocabulary.matches(line)
            if (alone || !open) blocks += line else blocks[blocks.lastIndex] += "\n" + line
            open = !alone
        }
        return blocks.flatMap(Quotes::sentences)
    }

    private fun answers(s: String, counts: Map<String, Int>): List<String> {
        vocabulary.matchEntire(s)?.let { m -> return listOf(m.groupValues[2].trim(), m.groupValues[1].trim()) }
        val scores = LinkedHashMap<String, Double>()
        fun add(answer: String, score: Double) {
            // Something must be left to answer from.
            if (hide(s, answer).replace(BLANK, "").count(Char::isLetterOrDigit) < 4) return
            scores[answer] = maxOf(scores[answer] ?: 0.0, score)
        }
        definition.matchEntire(s)?.let { add(it.groupValues[1].trim(), 100.0) }
        if (s.count(Char::isLetterOrDigit) >= MIN_LETTERS) {
            figure.findAll(s).forEach { add(it.value.trim().trimEnd('.', ','), 4.0) }
            val words = word.findAll(s).map { it.value }.toList()
            words.forEach { w -> nounAt(w, counts)?.let { add(it, it.length.coerceAtMost(6) * 0.7 + (counts[it] ?: 1).coerceAtMost(3)) } }
            if (scores.isEmpty()) words.forEach { w ->
                val stem = w.replace(particle, "")
                if (stem.length >= 2 && !verbLike.containsMatchIn(w)) add(stem, stem.length.toDouble())
            }
        }
        return scores.entries.sortedByDescending { it.value }.map { it.key }.take(6)
    }

    /** The nouns a word starts with, taken together: "조선시대에" gives 조선시대. */
    private fun nounAt(w: String, counts: Map<String, Int>): String? {
        var end = 0
        while (end < w.length) {
            val next = (w.length downTo end + 2).firstOrNull { w.substring(end, it) in counts } ?: break
            end = next
        }
        return w.substring(0, end).takeIf { it.length >= 2 }
    }

    /** The question: every place that would give the answer away is blanked. */
    fun hide(text: String, answer: String): String {
        val before = if (answer.first().isDigit()) "(?<!\\d)(?<!\\d[.,])" else ""
        val after = if (answer.last().isDigit()) "(?!\\d)(?![.,]\\d)" else ""
        return text.replace(Regex(before + Regex.escape(answer) + after), BLANK)
    }
}
