package com.snaptext

import java.time.LocalDate

/** What a receipt says, as far as it can be told; the user checks it before it is saved. */
data class ReceiptGuess(val amount: Long?, val date: LocalDate?, val store: String)

/** Finds the paid amount, the date and the shop in the text of a receipt. */
object Receipts {
    // What was really paid comes before sums that a discount may still lower.
    private val paidLines = listOf(
        Regex("결\\s*제\\s*금\\s*액|받을\\s*금\\s*액|청\\s*구\\s*금\\s*액|승\\s*인\\s*금\\s*액|결\\s*제\\s*(?:합\\s*계|액)"),
        Regex("(?i)합\\s*계|총\\s*(?:금\\s*)?액|grand\\s*total|(?<!sub)(?<!sub[- ])total"),
    )
    private val notPaid = Regex("(?i)소\\s*계|할인|포인트|적립|거스름|잔돈|받은|수량|과세|면세|부가|봉사료")
    private val shortDate = Regex("(?<![\\d.,/-])(\\d{2})\\s*([./-])\\s*(\\d{1,2})\\s*\\2\\s*(\\d{1,2})(?![\\d,])")
    private val bought = Regex("거래|판매|결제|승인|일시|일자|날짜|(?i)date")
    private val otherDate = Regex("유효|기한|까지|교환|환불|반품|만료|소멸|이벤트")
    private val storeLabel = Regex("^\\s*(?:상호|가맹점|매장|점포|업체)\\s*(?:명)?\\s*[:：]?\\s*(.+)$")
    private val notStore = Regex("(?i)영수증|영수|receipt|신용|카드|매출전표|고객용|사업자|대표|전화|tel|주소|주문|테이블|번호|^\\s*\\[|환영|감사")

    fun read(text: String, today: LocalDate = LocalDate.now()) = ReceiptGuess(amount(text), date(text, today), store(text))

    private fun amount(text: String): Long? {
        val lines = text.lines()
        for (paid in paidLines) {
            val found = lines.mapIndexedNotNull { i, line ->
                if (!paid.containsMatchIn(line) || notPaid.containsMatchIn(line)) return@mapIndexedNotNull null
                // The number may have been read as a line of its own.
                last(line) ?: lines.getOrNull(i + 1)?.takeIf { next -> next.none(Char::isLetter) || next.trim().endsWith("원") }?.let(::last)
            }
            if (found.isNotEmpty()) return found.max()
        }
        val items = Amounts.find(text).filter { it.kind == AmountKind.ITEM }.sumOf { it.value }
        return items.takeIf { it > 0 }
    }

    private fun last(line: String): Long? = Amounts.amountRegex.findAll(line).lastOrNull()
        ?.groupValues?.get(2)?.filter(Char::isDigit)?.toLongOrNull()?.takeIf { it in 1..MAX_AMOUNT }

    private fun date(text: String, today: LocalDate): LocalDate? {
        class Found(val date: LocalDate, val line: String)
        fun day(y: String, m: String, d: String) = runCatching { LocalDate.of(y.toInt(), m.toInt(), d.toInt()) }.getOrNull()
        val found = text.lines().flatMap { line ->
            val full = SmartActions.fullDateRegex.findAll(line).mapNotNull { m -> day(m.groupValues[1], m.groupValues[2], m.groupValues[3]) }.toList()
            val dates = full.ifEmpty {
                shortDate.findAll(line).mapNotNull { m -> day("20" + m.groupValues[1], m.groupValues[3], m.groupValues[4]) }.toList()
            }
            dates.map { Found(it, line) }
        }.filter { !it.date.isAfter(today) && it.date.isAfter(today.minusYears(MAX_YEARS)) && !otherDate.containsMatchIn(it.line) }
        return (found.firstOrNull { bought.containsMatchIn(it.line) } ?: found.firstOrNull())?.date
    }

    private fun store(text: String): String {
        val lines = text.lines().map(String::trim).filter(String::isNotEmpty)
        val named = lines.firstNotNullOfOrNull { storeLabel.find(it)?.groupValues?.get(1)?.trim() }
        // Shops print their name at the top.
        val top = lines.take(5).firstOrNull { l ->
            l.count(Char::isLetter) >= 2 && l.length <= 24 && !notStore.containsMatchIn(l) &&
                l.count(Char::isDigit) * 2 < l.length && !Amounts.amountRegex.containsMatchIn(l)
        }
        return (named ?: top).orEmpty().take(MAX_STORE)
    }

    const val MAX_STORE = 30
    const val MAX_AMOUNT = 999_999_999L
    private const val MAX_YEARS = 10L
}
