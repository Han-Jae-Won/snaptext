package com.snaptext

/** How a money line on a receipt is used. */
enum class AmountKind {
    /** A purchased item (counted in the sum by default). */
    ITEM,
    /** Tax, discount, payment method, change and other summary lines. */
    SUMMARY,
    /** The receipt's own total. */
    TOTAL,
}

data class Amount(val value: Long, val line: String, val kind: AmountKind)

/** Finds money amounts in OCR text, one per line (the last one, which is the line total on receipts). */
object Amounts {
    // 4,500 / -1,000 / 4500원 / 12,000 원
    internal val amountRegex = Regex("""(?<![\d,.])(-\s?)?(\d{1,3}(?:,\d{3})+|\d{3,}(?=\s*원))(?![\d,])""")
    private val totalRegex = Regex("""(?i)(합\s*계|총\s*액|총\s*금\s*액|결\s*제\s*금\s*액|받을\s*금액|청구\s*금액|판매\s*총액|grand\s*total|^\s*total)""")
    private val summaryRegex = Regex(
        """(?i)(소계|과세|면세|부가세|부가가치세|공급가|할인|봉사료|거스름|잔돈|현금|카드|승인|받은|포인트|적립|subtotal|tax|vat|change|cash|card|discount|tip)""",
    )

    fun find(text: String): List<Amount> = text.lines().mapNotNull { raw ->
        val line = raw.trim()
        val m = amountRegex.findAll(line).lastOrNull() ?: return@mapNotNull null
        val digits = m.groupValues[2].filter(Char::isDigit)
        val value = digits.toLongOrNull()?.takeIf { it >= 100 } ?: return@mapNotNull null
        val signed = if (m.groupValues[1].isNotEmpty()) -value else value
        val kind = when {
            totalRegex.containsMatchIn(line) && !Regex("""(?i)subtotal|소계""").containsMatchIn(line) -> AmountKind.TOTAL
            summaryRegex.containsMatchIn(line) -> AmountKind.SUMMARY
            else -> AmountKind.ITEM
        }
        Amount(signed, line, kind)
    }

    /** Per-person share, rounded up to the next 10 won so nobody pays short. */
    fun perPerson(sum: Long, people: Int): Long {
        if (people <= 1) return sum
        val each = (sum + people - 1) / people
        return (each + 9) / 10 * 10
    }

    fun format(value: Long): String = "%,d원".format(value)
}
