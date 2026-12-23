package com.snaptext

/** What the photo seems to be; it decides which chips the chat shows. */
enum class DocKind { RECEIPT, CARD, GENERAL }

/** The four one-tap questions above the chat's input field. */
enum class ChatChip(val label: String) {
    SUMMARY("요약"),
    TABLE("표로 정리"),
    DATES_AMOUNTS("날짜·금액"),
    TRANSLATE("번역"),
    TOTAL("합계 확인"),
    CONTACT("연락처 저장"),
}

enum class Fact { DATE, AMOUNT, PHONE, ADDRESS, EMAIL, LINK, ACCOUNT }

/** What a question asks for. Everything except [Ask] and [FixTypos] is answered on the phone. */
sealed interface ChatIntent {
    data class Help(val answer: String) : ChatIntent
    data object Summary : ChatIntent
    data object Table : ChatIntent
    data class Facts(val kinds: Set<Fact>) : ChatIntent
    data object Total : ChatIntent
    data object Contact : ChatIntent
    /** [target] is a language tag (ko, en, ja, zh), or null to pick by the language of the text. */
    data class Translate(val target: String?) : ChatIntent
    data object TidyLines : ChatIntent
    data object FixTypos : ChatIntent
    data object Ask : ChatIntent
}

/** A piece of a before/after comparison. */
data class DiffPart(val text: String, val op: Op) {
    enum class Op { SAME, ADDED, REMOVED }
}

/** The parts of the chat that need neither a model nor the internet. */
object ChatTools {

    // ------------------------------------------------------------ Chips

    fun kindOf(text: String): DocKind {
        if (SmartActions.extract(text).any { it.type == SmartActionType.CONTACT }) return DocKind.CARD
        val amounts = Amounts.find(text)
        val hasTotal = amounts.any { it.kind == AmountKind.TOTAL }
        return if (amounts.size >= 2 && hasTotal || amounts.size >= 4) DocKind.RECEIPT else DocKind.GENERAL
    }

    fun chipsFor(kind: DocKind): List<ChatChip> = when (kind) {
        DocKind.RECEIPT -> listOf(ChatChip.TOTAL, ChatChip.TABLE, ChatChip.DATES_AMOUNTS, ChatChip.TRANSLATE)
        DocKind.CARD -> listOf(ChatChip.CONTACT, ChatChip.SUMMARY, ChatChip.DATES_AMOUNTS, ChatChip.TRANSLATE)
        DocKind.GENERAL -> listOf(ChatChip.SUMMARY, ChatChip.TABLE, ChatChip.DATES_AMOUNTS, ChatChip.TRANSLATE)
    }

    fun intentOf(chip: ChatChip): ChatIntent = when (chip) {
        ChatChip.SUMMARY -> ChatIntent.Summary
        ChatChip.TABLE -> ChatIntent.Table
        ChatChip.DATES_AMOUNTS -> ChatIntent.Facts(setOf(Fact.DATE, Fact.AMOUNT))
        ChatChip.TRANSLATE -> ChatIntent.Translate(null)
        ChatChip.TOTAL -> ChatIntent.Total
        ChatChip.CONTACT -> ChatIntent.Contact
    }

    // ------------------------------------------------------------ Typed questions

    private val factWords = linkedMapOf(
        Fact.DATE to Regex("날짜|일자|일시"),
        Fact.AMOUNT to Regex("금액|가격|요금|액수"),
        Fact.PHONE to Regex("전화|연락처|휴대폰\\s*번호|핸드폰\\s*번호"),
        Fact.ADDRESS to Regex("주소"),
        Fact.EMAIL to Regex("(?i)이메일|메일\\s*주소|e-?mail"),
        Fact.LINK to Regex("(?i)링크|url|웹\\s*주소|홈페이지"),
        Fact.ACCOUNT to Regex("계좌"),
    )
    // "~만", "뽑아", "모아" and the like: the question wants the items themselves, not a judgement about them.
    private val pickCue = Regex("만(?:\\s|$)|만\\s*(?:뽑|모아|골라|알려|보여|정리)|뽑|모아|골라|추출|찾아|알려|보여|정리|뭐|몇\\s*번")
    private val explainCue = Regex("왜|이유|비교|설명|의미|뜻|계산|차이|얼마나|이후|이전|까지|부터|가장|제일")

    fun parse(question: String): ChatIntent {
        val q = question.trim()
        ChatHelp.answer(q)?.let { return ChatIntent.Help(it) }
        if (Regex("번역|(?:영어|일본어|중국어|한국어|한글|영문)로").containsMatchIn(q)) {
            val target = when {
                Regex("(?:영어|영문)로?").containsMatchIn(q) -> "en"
                Regex("일본어|일어").containsMatchIn(q) -> "ja"
                Regex("중국어").containsMatchIn(q) -> "zh"
                Regex("한국어|한글|우리말").containsMatchIn(q) -> "ko"
                else -> null
            }
            // "영어로 요약해줘" asks for more than a translation.
            if (!q.contains("요약") && !q.contains("설명")) return ChatIntent.Translate(target)
            return ChatIntent.Ask
        }
        if (Regex("오탈자|오타|맞춤법|띄어\\s*쓰기|다듬").containsMatchIn(q)) return ChatIntent.FixTypos
        if (Regex("줄\\s*바꿈|줄\\s*정리|문단\\s*정리").containsMatchIn(q)) return ChatIntent.TidyLines
        if (Regex("(?:^|\\s)표로|표\\s*(?:만들|정리)|엑셀").containsMatchIn(q)) return ChatIntent.Table
        if (Regex("연락처.{0,4}(?:저장|추가|등록)").containsMatchIn(q)) return ChatIntent.Contact
        if (Regex("합계|총액|총\\s*금액|모두\\s*얼마|다\\s*해서\\s*얼마|총\\s*얼마").containsMatchIn(q) && !explainCue.containsMatchIn(q)) {
            return ChatIntent.Total
        }
        // Anything with a wish of its own ("회의 부분만 요약", "한 줄로 요약") goes past the plain summary.
        if (Regex("^(?:이\\s*(?:글|문서|내용)을?\\s*)?(?:(?:세|3)\\s*줄(?:로|만)?\\s*|간단히\\s*|짧게\\s*)?요약\\S*(?:\\s*(?:해\\s*줘|해\\s*주세요|부탁\\S*))?[.!?~]*$").matches(q)) {
            return ChatIntent.Summary
        }
        if (!explainCue.containsMatchIn(q)) {
            var rest = q
            // "메일 주소" and "웹 주소" are not street addresses.
            val kinds = LinkedHashSet<Fact>()
            for (f in listOf(Fact.EMAIL, Fact.LINK) + factWords.keys) {
                val re = factWords.getValue(f)
                if (re.containsMatchIn(rest)) {
                    kinds += f
                    rest = re.replace(rest, " ")
                }
            }
            // Only when little else is asked: "환불 금액 조건을 알려줘" is not a list of amounts.
            val leftover = rest.replace(Regex("[와과랑,·및]|하고|그리고|이랑|좀|다|전부|모두|모든|번호|만|이|가|은|는|을|를|주세요|줘|요|뭐야|뭐|여기|서|에"), " ")
                .replace(Regex("뽑\\S*|모아\\S*|모으\\S*|골라\\S*|추출\\S*|찾아\\S*|알려\\S*|보여\\S*|정리\\S*|있\\S*|[\\s?.!~]+"), "")
            if (kinds.isNotEmpty() && leftover.length <= 1 && (pickCue.containsMatchIn(q) || q.length <= 12)) {
                return ChatIntent.Facts(kinds)
            }
        }
        return ChatIntent.Ask
    }

    // ------------------------------------------------------------ Dates, amounts, contacts

    /** The facts of each kind in the order they appear, each once. */
    fun facts(text: String, kinds: Set<Fact>): Map<Fact, List<String>> {
        val actions = SmartActions.extract(text, maxItems = 200)
        fun of(type: SmartActionType) = actions.filter { it.type == type }.map { it.value }
        return Fact.entries.filter { it in kinds }.associateWith { kind ->
            when (kind) {
                Fact.DATE -> dates(text)
                Fact.AMOUNT -> amounts(text)
                Fact.PHONE -> of(SmartActionType.PHONE)
                Fact.EMAIL -> of(SmartActionType.EMAIL)
                Fact.LINK -> of(SmartActionType.URL)
                Fact.ACCOUNT -> of(SmartActionType.ACCOUNT)
                Fact.ADDRESS -> SmartActions.addressRegex.findAll(text)
                    .map { it.value.trim().replace(Regex("\\s+"), " ") }.toList()
            }.distinct()
        }
    }

    fun factsText(text: String, kinds: Set<Fact>): String? {
        val found = facts(text, kinds)
        if (found.values.all { it.isEmpty() }) return null
        val several = found.size > 1
        return found.entries.joinToString("\n\n") { (kind, items) ->
            val lines = if (items.isEmpty()) listOf("찾지 못했어요.") else items.map { if (several) "- $it" else it }
            if (several) "${label(kind)}\n${lines.joinToString("\n")}" else lines.joinToString("\n")
        }
    }

    fun label(fact: Fact): String = when (fact) {
        Fact.DATE -> "날짜"
        Fact.AMOUNT -> "금액"
        Fact.PHONE -> "전화번호"
        Fact.ADDRESS -> "주소"
        Fact.EMAIL -> "이메일"
        Fact.LINK -> "링크"
        Fact.ACCOUNT -> "계좌번호"
    }

    private fun dates(text: String): List<String> {
        val full = SmartActions.fullDateRegex.findAll(text).toList()
        val short = SmartActions.monthDayRegex.findAll(text)
            .filter { m -> full.none { it.range.first <= m.range.first && m.range.first <= it.range.last } }
        fun valid(month: String, day: String) = month.toInt() in 1..12 && day.toInt() in 1..31
        return (
            full.filter { valid(it.groupValues[2], it.groupValues[3]) }
                .map { it.range.first to "${it.groupValues[1]}년 ${it.groupValues[2].toInt()}월 ${it.groupValues[3].toInt()}일" } +
                short.filter { valid(it.groupValues[1], it.groupValues[2]) }
                    .map { it.range.first to "${it.groupValues[1].toInt()}월 ${it.groupValues[2].toInt()}일" }
            ).sortedBy { it.first }.map { it.second }
    }

    private class Money(val label: String, val value: Long)

    /** Every amount marked with "원" in a line, or else the last one (the line total on receipts). */
    private fun moneyIn(line: String): List<Money> {
        val all = Amounts.amountRegex.findAll(line).toList()
        val won = all.filter { line.substring(it.range.last + 1).trimStart().startsWith("원") }
        val used = if (won.size > 1) won else listOfNotNull(all.lastOrNull())
        var from = 0
        return used.mapNotNull { m ->
            val label = line.substring(from, m.range.first).trim { it in " \t:：,.·-₩\\원" }
            from = m.range.last + 1
            val value = m.groupValues[2].filter(Char::isDigit).toLongOrNull()?.takeIf { it >= 100 } ?: return@mapNotNull null
            Money(label, if (m.groupValues[1].isNotEmpty()) -value else value)
        }
    }

    private fun amounts(text: String): List<String> = text.lines().flatMap { moneyIn(it) }.map { m ->
        val label = m.label.takeLast(MAX_LABEL).trim()
        if (label.isEmpty()) Amounts.format(m.value) else "$label ${Amounts.format(m.value)}"
    }

    /** The printed total next to the sum of the items, so a misread digit stands out. */
    fun totalText(text: String): String? {
        val amounts = Amounts.find(text)
        if (amounts.isEmpty()) return null
        val items = amounts.filter { it.kind == AmountKind.ITEM }
        val sum = items.sumOf { it.value }
        val total = amounts.filter { it.kind == AmountKind.TOTAL }.maxOfOrNull { it.value }
        return when {
            total == null -> "합계 줄은 찾지 못했어요.\n금액 ${items.size}개를 더하면 ${Amounts.format(sum)}이에요."
            items.isEmpty() -> "적힌 합계는 ${Amounts.format(total)}이에요."
            sum == total -> "합계는 ${Amounts.format(total)}이에요.\n항목 ${items.size}개를 더한 값과 같아요."
            else -> "적힌 합계는 ${Amounts.format(total)}인데, 항목 ${items.size}개를 더하면 ${Amounts.format(sum)}이에요.\n" +
                "할인이나 세금 때문일 수도 있고, 숫자를 잘못 읽었을 수도 있어요."
        }
    }

    // ------------------------------------------------------------ Table

    /**
     * Tab-separated rows. [layoutTable] comes from where the words sit in the photo; when that shows
     * no columns, lines with an amount are split into item and amount instead.
     */
    fun table(layoutTable: String, text: String): String? {
        val rows = layoutTable.lines().filter { it.isNotBlank() }
        if (rows.count { '\t' in it } >= 2) return rows.joinToString("\n")
        val money = text.lines().mapNotNull { line -> moneyIn(line).lastOrNull()?.takeIf { it.label.isNotEmpty() } }
        if (money.size < 2) return null
        return "항목\t금액\n" + money.joinToString("\n") { "${it.label.replace('\t', ' ')}\t${Amounts.format(it.value)}" }
    }

    // ------------------------------------------------------------ Summary

    private val sentenceEnd = Regex("(?<=[.!?。])\\s+|(?<=[다요음함됨임]\\.)\\s*|\\n+")
    private val wordRegex = Regex("[가-힣]{2,}|[A-Za-z]{3,}")

    /** Picks the [count] sentences that share the most words with the rest, in their original order. */
    fun keySentences(text: String, count: Int = 3): List<String> {
        val all = text.split(sentenceEnd).map { it.trim() }.filter { it.length >= 6 && wordRegex.containsMatchIn(it) }.distinct()
        if (all.size <= count) return all
        // The first two letters stand in for the stem, so "회의는" and "회의를" count as one word.
        fun stems(s: String) = wordRegex.findAll(s).map { it.value.lowercase().let { w -> if (w[0] in '가'..'힣') w.take(2) else w } }.toSet()
        val stems = all.map(::stems)
        val freq = stems.flatten().groupingBy { it }.eachCount()
        val scores = all.indices.map { i ->
            val s = stems[i]
            if (s.isEmpty()) return@map 0.0
            val shared = s.sumOf { (freq.getValue(it) - 1).toDouble() } / kotlin.math.sqrt(s.size.toDouble())
            val facts = if (all[i].any(Char::isDigit)) 0.5 else 0.0
            val lead = if (i == 0) 1.0 else 0.0
            shared + facts + lead
        }
        return all.indices.sortedByDescending { scores[it] }.take(count).sorted().map { all[it] }
    }

    // ------------------------------------------------------------ Line breaks

    private val listStart = Regex("^(?:[-•·*▶■□○●◦※#]|\\d{1,2}[.)]|[①-⑳]|[가-하][.)])")
    private val lineEnd = Regex("[.!?。:：;)\\]\\d]$|(?:니다|어요|아요|세요|해요|이다|한다|했다|있다|없다)$")

    /** Joins lines cut in the middle of a sentence, and removes doubled spaces and blank lines. */
    fun tidyLines(text: String): String {
        val lines = text.lines().map { it.trim().replace(Regex("[ \\t]{2,}"), " ") }
        // Lines much shorter than the usual width ended on purpose (titles, names, receipt rows).
        val widths = lines.filter { it.isNotEmpty() }.map { it.length }.sorted()
        if (widths.isEmpty()) return ""
        val full = widths[(widths.size * 3) / 4] * 0.6
        val out = ArrayList<String>()
        var canJoin = false
        for (line in lines) {
            if (line.isEmpty()) {
                if (out.isNotEmpty() && out.last().isNotEmpty()) out += ""
                canJoin = false
                continue
            }
            if (canJoin && !listStart.containsMatchIn(line)) out[out.lastIndex] = out.last() + " " + line else out += line
            canJoin = line.length >= maxOf(full, MIN_WRAPPED.toDouble()) &&
                !lineEnd.containsMatchIn(line) && !Amounts.amountRegex.containsMatchIn(line)
        }
        return out.joinToString("\n").trim()
    }

    // ------------------------------------------------------------ Before / after

    /** Word-by-word comparison, for marking what a rewrite changed. */
    fun diff(before: String, after: String): List<DiffPart> {
        val token = Regex("\\s+|\\S+")
        val a = token.findAll(before).map { it.value }.toList()
        val b = token.findAll(after).map { it.value }.toList()
        var start = 0
        while (start < a.size && start < b.size && a[start] == b[start]) start++
        var end = 0
        while (end < a.size - start && end < b.size - start && a[a.size - 1 - end] == b[b.size - 1 - end]) end++
        val x = a.subList(start, a.size - end)
        val y = b.subList(start, b.size - end)
        val parts = ArrayList<DiffPart>()
        fun add(text: String, op: DiffPart.Op) {
            val last = parts.lastOrNull()
            if (last?.op == op) parts[parts.lastIndex] = DiffPart(last.text + text, op) else parts += DiffPart(text, op)
        }
        a.subList(0, start).forEach { add(it, DiffPart.Op.SAME) }
        if (x.size.toLong() * y.size > MAX_DIFF_CELLS) {
            x.forEach { add(it, DiffPart.Op.REMOVED) }
            y.forEach { add(it, DiffPart.Op.ADDED) }
        } else {
            val lcs = Array(x.size + 1) { IntArray(y.size + 1) }
            for (i in x.indices.reversed()) for (j in y.indices.reversed()) {
                lcs[i][j] = if (x[i] == y[j]) lcs[i + 1][j + 1] + 1 else maxOf(lcs[i + 1][j], lcs[i][j + 1])
            }
            var i = 0
            var j = 0
            while (i < x.size || j < y.size) {
                when {
                    i < x.size && j < y.size && x[i] == y[j] -> { add(x[i], DiffPart.Op.SAME); i++; j++ }
                    j >= y.size || i < x.size && lcs[i + 1][j] >= lcs[i][j + 1] -> add(x[i++], DiffPart.Op.REMOVED)
                    else -> add(y[j++], DiffPart.Op.ADDED)
                }
            }
        }
        a.subList(a.size - end, a.size).forEach { add(it, DiffPart.Op.SAME) }
        return parts
    }

    private const val MAX_LABEL = 24
    /** Shorter lines are never taken for wrapped ones. */
    private const val MIN_WRAPPED = 12
    private const val MAX_DIFF_CELLS = 4_000_000L
}
