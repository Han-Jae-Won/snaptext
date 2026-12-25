package com.snaptext

import java.time.LocalDate

enum class SmartActionType {
    URL,
    EMAIL,
    PHONE,
    ACCOUNT,
    CONTACT,
    EVENT,
    ADDRESS,
    PARCEL,
    WIFI,
}

data class SmartAction(
    val type: SmartActionType,
    val value: String,
    val label: String,
    val extras: Map<String, String> = emptyMap(),
)

object SmartActions {
    private val urlRegex = Regex("""(?i)\b(?:https?://|www\.)[^\s<>()\[\]{}"'`,;]+""")
    private val emailRegex = Regex("""\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}\b""")
    private val phoneRegex = Regex("""(?<!\d)(?:01[016789]|02|0[3-6][1-5]|070|080|050\d)[-\s.]?\d{3,4}[-\s.]?\d{4}(?!\d)|(?<!\d)1[568]\d{2}[-\s.]?\d{4}(?!\d)""")
    private val accountRegex = Regex("""(?<!\d)\d{3,6}-\d{2,6}-\d{2,7}(?:-\d{1,4})?(?!\d)""")
    private val dateRegex = Regex("""^(?:19|20)\d{2}-(?:0?[1-9]|1[0-2])-(?:0?[1-9]|[12]\d|3[01])$""")

    // 2026.12.24 / 2026-12-24 / 2026/12/24 / 2026년 12월 24일
    internal val fullDateRegex = Regex("""(?<!\d)((?:19|20)\d{2})\s*[.\-/년]\s*(\d{1,2})\s*[.\-/월]\s*(\d{1,2})(?!\d)""")
    // 12월 24일
    internal val monthDayRegex = Regex("""(?<!\d)(\d{1,2})\s*월\s*(\d{1,2})\s*일""")
    // 19:30 / 오후 7시 30분 / 7시
    private val clockRegex = Regex("""(?<!\d)([01]?\d|2[0-3]):([0-5]\d)(?!\d)""")
    private val lateMidnight = Regex("""^[^\d]*밤\s*12\s*시""")
    private val hourRegex = Regex("""(오전|오후|저녁|밤|낮|아침)?\s*(\d{1,2})\s*시(?:\s*(\d{1,2})\s*분|\s*(반))?""")

    // 서울 강남구 테헤란로 123 / 경기도 성남시 분당구 판교역로 235 / 강남구 역삼동 123-4
    internal val addressRegex = Regex(
        """(?:(?:서울|부산|대구|인천|광주|대전|울산|세종|경기|강원|충청?북|충청?남|전라?북|전라?남|경상?북|경상?남|제주)[가-힣]*\s+)?""" +
            """(?:[가-힣]+(?:시|군)\s+)?[가-힣]+(?:구|군|시)\s+[가-힣0-9]+(?:로|길|동|읍|면)\s*\d+(?:-\d+)?(?:\s*[가-힣0-9]+(?:로|길)\s*\d+(?:-\d+)?)?""",
    )
    private val parcelRegex = Regex("""(?i)(?:운송장|송장|등기|tracking)\s*(?:번호|no\.?|number)?\s*[:：]?\s*([0-9][0-9\- ]{8,18}[0-9])""")
    private val wifiNameRegex = Regex("""(?im)^.*?(?:ssid|wi-?fi|와이파이|네트워크)\s*(?:이름|명|name)?\s*[:：]\s*(\S+)""")
    private val wifiPassRegex = Regex("""(?im)(?:password|passwd|pw|p/w|pass|비밀번호|비번|암호)\s*[:：]\s*(\S+)""")
    private val companyRegex = Regex("""(?i)(\(주\)|㈜|주식회사|inc\.?|co\.,?\s*ltd|corp\.?|company)""")
    private val titleRegex = Regex("""(대표|이사|부장|차장|과장|대리|팀장|실장|매니저|사원|주임|선임|책임|수석|원장|교수|manager|director|ceo|cto|engineer|designer)""", RegexOption.IGNORE_CASE)
    private val nameLineRegex = Regex("""^([가-힣]{2,4})(?:\s+(?:대표|이사|부장|차장|과장|대리|팀장|실장|매니저|사원|주임|선임|책임|수석|원장|교수))?$""")

    fun extract(text: String, maxItems: Int = 12, today: LocalDate = LocalDate.now()): List<SmartAction> {
        if (text.isBlank()) return emptyList()
        val found = mutableListOf<SmartAction>()
        val seen = HashSet<String>()

        fun add(action: SmartAction) {
            if (found.size >= maxItems) return
            // Two things on one day are two events; the same event printed twice is one.
            val title = if (action.type == SmartActionType.EVENT) action.extras["title"].orEmpty() else ""
            val key = "${action.type.name}:${action.value.lowercase()}:$title"
            if (seen.add(key)) found += action
        }
        fun add(type: SmartActionType, raw: String, display: String = raw) = add(SmartAction(type, raw, display))

        contact(text)?.let(::add)

        urlRegex.findAll(text).forEach { m ->
            val cleaned = m.value.trimEnd('.', ',', ';', ':', ')', ']', '}', '!', '?')
            val normalized = if (cleaned.startsWith("http", ignoreCase = true)) cleaned else "https://$cleaned"
            val shortLabel = cleaned.removePrefix("https://").removePrefix("http://").take(24)
            add(SmartActionType.URL, normalized, shortLabel)
        }

        emailRegex.findAll(text).forEach { m ->
            add(SmartActionType.EMAIL, m.value, m.value.take(24))
        }

        val phoneDigitSet = HashSet<String>()
        phoneRegex.findAll(text).forEach { m ->
            val value = m.value.trim().replace(Regex("""[\s.]+"""), "-")
            val digits = value.filter { it.isDigit() }
            if (digits.length in 8..12) {
                phoneDigitSet += digits
                add(SmartActionType.PHONE, value, value)
            }
        }

        val parcels = parcelRegex.findAll(text).map { it.groupValues[1].filter(Char::isDigit) }
            .filter { it.length in 10..14 }.toSet()
        parcels.forEach { add(SmartActionType.PARCEL, it, "택배 조회 $it") }

        accountRegex.findAll(text).forEach { m ->
            val value = m.value
            val digits = value.filter { it.isDigit() }
            if (digits.length >= 10 && digits !in phoneDigitSet && digits !in parcels && !dateRegex.matches(value)) {
                add(SmartActionType.ACCOUNT, value, value)
            }
        }

        wifi(text)?.let(::add)
        events(text, today).forEach(::add)
        addressRegex.find(text)?.let { m ->
            val addr = m.value.trim().replace(Regex("""\s+"""), " ")
            add(SmartActionType.ADDRESS, addr, "지도 · ${addr.take(16)}")
        }

        return found
    }

    /** A business card: a mobile number plus a company, a job title, or a name and an email. */
    private fun contact(text: String): SmartAction? {
        val phones = phoneRegex.findAll(text).map { it.value.trim().replace(Regex("""[\s.]+"""), "-") }.toList()
        val phone = phones.firstOrNull { it.startsWith("01") } ?: return null
        val email = emailRegex.find(text)?.value
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val company = lines.firstOrNull { companyRegex.containsMatchIn(it) }
        val name = Regex("""(?:이름|성명|name)\s*[:：]\s*([가-힣A-Za-z ]{2,20})""", RegexOption.IGNORE_CASE).find(text)?.groupValues?.get(1)?.trim()
            ?: lines.firstNotNullOfOrNull { nameLineRegex.matchEntire(it)?.groupValues?.get(1) }
        // Card-like: a company or job title, or at least a name next to the email.
        if (company == null && !titleRegex.containsMatchIn(text) && (email == null || name == null)) return null
        val extras = buildMap {
            put("phone", phone)
            name?.let { put("name", it) }
            email?.let { put("email", it) }
            company?.let { put("company", it.take(40)) }
        }
        return SmartAction(SmartActionType.CONTACT, phone, "연락처 저장" + (name?.let { " · $it" } ?: ""), extras)
    }

    private fun wifi(text: String): SmartAction? {
        val pass = wifiPassRegex.find(text)?.groupValues?.get(1) ?: return null
        val ssid = wifiNameRegex.find(text)?.groupValues?.get(1)?.takeIf { !it.equals(pass, ignoreCase = false) }
        // Without a network name, only treat it as Wi-Fi when the text says so.
        if (ssid == null && !Regex("""(?i)wi-?fi|와이파이""").containsMatchIn(text)) return null
        val extras = buildMap {
            put("password", pass)
            ssid?.let { put("ssid", it) }
        }
        return SmartAction(SmartActionType.WIFI, ssid ?: pass, "Wi-Fi 연결" + (ssid?.let { " · ${it.take(12)}" } ?: ""), extras)
    }

    private class Day(val date: LocalDate, val from: Int, val to: Int)

    // "(화)" or " 화요일" right after a date.
    private val weekdayRegex = Regex("""^\s*(?:\(\s*([월화수목금토일])\s*(?:요일)?\s*\)|([월화수목금토일])요일)""")
    private const val WEEKDAYS = "월화수목금토일"
    private val rangeRegex = Regex("""^\s*(?:\(\s*[월화수목금토일]\s*(?:요일)?\s*\)|[월화수목금토일]요일)?\s*(?:부터|[~∼〜～–-])\s*$""")
    private val timeWords = Regex("""(?:일\s*시|일\s*자|날\s*짜|기\s*간|시\s*간)\s*[:：]|\(\s*[월화수목금토일]\s*(?:요일)?\s*\)|[월화수목금토일]요일|까지|부터""")

    /**
     * A date without a year ("1월 5일") is this year's, unless that is long past: then the next one is meant.
     * A weekday next to it ([after] is the text following the date) settles the year.
     */
    internal fun withYear(month: Int, day: Int, after: String, today: LocalDate): LocalDate? {
        val years = listOf(today.year, today.year + 1, today.year - 1)
        fun on(y: Int) = runCatching { LocalDate.of(y, month, day) }.getOrNull()
        val m = weekdayRegex.find(after)
        if (m != null) {
            val weekday = WEEKDAYS.indexOf(m.groupValues[1].ifEmpty { m.groupValues[2] }) + 1
            years.mapNotNull(::on).firstOrNull { it.dayOfWeek.value == weekday }?.let { return it }
        }
        // 29 February may exist only in one of them.
        return on(today.year)?.takeIf { it >= today.minusDays(LONG_PAST_DAYS) } ?: on(today.year + 1) ?: on(today.year)
    }

    private const val LONG_PAST_DAYS = 90L
    private const val MAX_EVENTS = 5

    /** Every date in the text, in order. */
    private fun days(text: String, today: LocalDate): List<Day> {
        val full = fullDateRegex.findAll(text).toList()
        val short = monthDayRegex.findAll(text).filter { m -> full.none { m.range.first in it.range } }
        return (
            full.mapNotNull { m ->
                val (y, mo, d) = m.destructured
                runCatching { LocalDate.of(y.toInt(), mo.toInt(), d.toInt()) }.getOrNull()?.let { Day(it, m.range.first, m.range.last + 1) }
            } + short.mapNotNull { m ->
                val (mo, d) = m.destructured
                withYear(mo.toInt(), d.toInt(), text.substring(m.range.last + 1).lineSequence().first(), today)
                    ?.let { Day(it, m.range.first, m.range.last + 1) }
            }
            ).sortedBy { it.from }
    }

    /** The dates in the text (each with its time and end day, if there are any) as calendar events. */
    private fun events(text: String, today: LocalDate): List<SmartAction> {
        val days = days(text, today)
        val docTitle = text.lines().map { it.trim() }.firstOrNull { it.isNotEmpty() }?.take(40).orEmpty()
        class Found(val day: Day, val last: Day?, val time: String?, val date: LocalDate)
        val found = ArrayList<Found>()
        var i = 0
        while (i < days.size) {
            val day = days[i]
            // "1월 5일 ~ 1월 7일" is one event.
            val last = days.getOrNull(i + 1)?.takeIf { it.date > day.date && rangeRegex.matches(text.substring(day.to, it.from)) }
            val from = (last ?: day).to
            i += if (last == null) 1 else 2
            // Look for a time on the same line, after the date and before the next one.
            val rest = text.substring(from, days.getOrNull(i)?.from ?: text.length).lineSequence().first()
            val time = if (last == null) time(rest) else null
            // "12월 31일 밤 12시" is the midnight that ends the day.
            val midnight = time != null && lateMidnight.containsMatchIn(rest)
            found += Found(day, last, time, if (midnight) day.date.plusDays(1) else day.date)
        }
        // What is over needs no reminder, unless there is nothing else.
        val shown = found.filter { (it.last?.date ?: it.date) >= today }.ifEmpty { found.take(1) }.take(MAX_EVENTS)
        return shown.map { f ->
            val own = if (shown.size > 1) ownTitle(text, f.day) else null
            val date = f.date
            val extras = buildMap {
                put("date", date.toString())
                f.last?.let { put("end", it.date.toString()) }
                f.time?.let { put("time", it) }
                put("title", own ?: docTitle)
            }
            val label = "일정 · " + (if (date.year != today.year) "${date.year}년 " else "") + "${date.monthValue}월 ${date.dayOfMonth}일" +
                (f.last?.let { " ~ ${it.date.monthValue}월 ${it.date.dayOfMonth}일" } ?: "") +
                (f.time?.let { " $it" } ?: "") + (own?.let { " ${it.take(12)}" } ?: "")
            SmartAction(SmartActionType.EVENT, date.toString() + (f.time?.let { "T$it" } ?: ""), label, extras)
        }
    }

    /** With several dates, what the line of [day] says about it: "1월 5일 개학식" is 개학식. */
    private fun ownTitle(text: String, day: Day): String? {
        val start = text.lastIndexOf('\n', day.from) + 1
        val line = text.substring(start, text.indexOf('\n', day.to).let { if (it < 0) text.length else it })
        return line.replace(fullDateRegex, " ").replace(monthDayRegex, " ").replace(timeWords, " ").replace(clockRegex, " ").replace(hourRegex, " ")
            .replace(Regex("""\s+"""), " ").trim { !it.isLetterOrDigit() && it !in "()[]" }
            .take(40).takeIf { t -> t.count(Char::isLetter) >= 2 }
    }

    private fun time(rest: String): String? {
        clockRegex.find(rest)?.let { return "%02d:%s".format(it.groupValues[1].toInt(), it.groupValues[2]) }
        val m = hourRegex.find(rest) ?: return null
        var h = m.groupValues[2].toInt()
        if (m.groupValues[1] in setOf("오후", "저녁", "밤") && h < 12) h += 12
        if (m.groupValues[1] == "낮" && h in 1..5) h += 12
        if (m.groupValues[1] in setOf("오전", "밤") && h == 12) h = 0
        val minute = m.groupValues[3].toIntOrNull() ?: if (m.groupValues[4].isNotEmpty()) 30 else 0
        return if (h in 0..23 && minute in 0..59) "%02d:%02d".format(h, minute) else null
    }
}
