package com.snaptext

import java.time.LocalDate
import java.time.temporal.ChronoUnit

data class CouponGuess(val name: String, val until: LocalDate?)

/** Finds the last day and the name in the text of a coupon; the user checks them before they are saved. */
object Coupons {
    const val MAX_NAME = 40
    /** Days before the last one on which to remind. */
    private val remindBefore = setOf(7L, 1L, 0L)

    private val shortDate = Regex("(?<![\\d.,/-])(\\d{2})\\s*([./-])\\s*(\\d{1,2})\\s*\\2\\s*(\\d{1,2})(?![\\d,])")
    private val packedDate = Regex("(?<!\\d)(20\\d{2})(0[1-9]|1[0-2])(0[1-9]|[12]\\d|3[01])(?!\\d)")
    private val untilCue = Regex("유효|기한|만료|까지|(?i)expir|valid")
    private val otherCue = Regex("발행|구매|구입|주문|결제|발급|등록일|선물\\s*받은")
    private val nameLabel = Regex("^\\s*(?:상품\\s*명|상품|쿠폰\\s*명|품명)\\s*[:：]?\\s*(.{2,})$")
    private val notName = Regex(
        "(?i)유효|기간|기한|까지|교환처|사용처|주문|번호|발행|바코드|쿠폰\\s*상태|고객|문의|선물|기프티콘|모바일|상품권\\s*안내|카카오|gift|coupon|^\\s*쿠폰\\s*$",
    )

    fun read(text: String, today: LocalDate = LocalDate.now()) = CouponGuess(name(text), until(text, today))

    private fun until(text: String, today: LocalDate): LocalDate? {
        val lines = text.lines()
        val marked = lines.flatMapIndexed { i, line ->
            if (!untilCue.containsMatchIn(line)) return@flatMapIndexed emptyList()
            // The date may have been read as a line of its own below its label.
            dates(line, today).ifEmpty { lines.getOrNull(i + 1)?.takeIf { !otherCue.containsMatchIn(it) }?.let { dates(it, today) }.orEmpty() }
        }
        // The end of "2026.12.01 ~ 2027.03.01".
        marked.maxOrNull()?.let { return it }
        return lines.filterNot(otherCue::containsMatchIn).flatMap { dates(it, today) }.filter { it >= today }.maxOrNull()
    }

    private fun dates(line: String, today: LocalDate): List<LocalDate> {
        fun day(y: String, m: String, d: String) = runCatching { LocalDate.of(y.toInt(), m.toInt(), d.toInt()) }.getOrNull()
        val full = SmartActions.fullDateRegex.findAll(line).mapNotNull { m -> day(m.groupValues[1], m.groupValues[2], m.groupValues[3]) } +
            packedDate.findAll(line).mapNotNull { m -> day(m.groupValues[1], m.groupValues[2], m.groupValues[3]) }
        return full.toList().ifEmpty {
            shortDate.findAll(line).mapNotNull { m -> day("20" + m.groupValues[1], m.groupValues[3], m.groupValues[4]) }.toList()
        }.ifEmpty {
            SmartActions.monthDayRegex.findAll(line).mapNotNull { m ->
                SmartActions.withYear(m.groupValues[1].toInt(), m.groupValues[2].toInt(), line.substring(m.range.last + 1), today)
            }.toList()
        }
    }

    private fun name(text: String): String {
        val lines = text.lines().map(String::trim).filter(String::isNotEmpty)
        val found = lines.firstNotNullOfOrNull { nameLabel.find(it)?.groupValues?.get(1)?.trim() }
            ?: lines.take(8).firstOrNull { l ->
                l.count(Char::isLetter) >= 2 && l.count(Char::isDigit) * 2 < l.length && !notName.containsMatchIn(l)
            }
        return found.orEmpty().take(MAX_NAME)
    }

    fun daysLeft(coupon: Coupon, today: LocalDate): Long = ChronoUnit.DAYS.between(today, coupon.until)

    fun toRemind(coupons: List<Coupon>, today: LocalDate): List<Coupon> =
        coupons.filter { !it.used && daysLeft(it, today) in remindBefore }.sortedBy { it.until }

    /** Usable ones first, the most urgent on top; then what is used or over, latest first. */
    fun sorted(coupons: List<Coupon>, today: LocalDate): List<Coupon> {
        val (live, done) = coupons.partition { !it.used && it.until >= today }
        return live.sortedBy { it.until } + done.sortedByDescending { it.until }
    }

    fun status(coupon: Coupon, today: LocalDate): String {
        val left = daysLeft(coupon, today)
        return when {
            coupon.used -> "썼어요"
            left < 0 -> "기한이 지났어요"
            left == 0L -> "오늘까지"
            left == 1L -> "내일까지"
            else -> "${left}일 남음"
        }
    }
}
