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

    fun extract(text: String, maxItems: Int = 8, today: LocalDate = LocalDate.now()): List<SmartAction> {
        if (text.isBlank()) return emptyList()
        val found = mutableListOf<SmartAction>()
        val seen = HashSet<String>()

        fun add(action: SmartAction) {
            if (found.size >= maxItems) return
            val key = "${action.type.name}:${action.value.lowercase()}"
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
        event(text, today)?.let(::add)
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

    /** The first date in the text (with a time if there is one), as a calendar event. */
    private fun event(text: String, today: LocalDate): SmartAction? {
        val full = fullDateRegex.find(text)
        val md = if (full == null) monthDayRegex.find(text) else null
        val (y, mo, d, at) = when {
            full != null -> listOf(full.groupValues[1].toInt(), full.groupValues[2].toInt(), full.groupValues[3].toInt(), full.range.last)
            md != null -> listOf(today.year, md.groupValues[1].toInt(), md.groupValues[2].toInt(), md.range.last)
            else -> return null
        }
        val date = runCatching { LocalDate.of(y, mo, d) }.getOrNull() ?: return null
        // Look for a time on the same line, after the date.
        val rest = text.substring(at + 1).lineSequence().firstOrNull().orEmpty()
        var hour: Int? = null
        var minute = 0
        clockRegex.find(rest)?.let {
            hour = it.groupValues[1].toInt()
            minute = it.groupValues[2].toInt()
        } ?: hourRegex.find(rest)?.let {
            var h = it.groupValues[2].toInt()
            val pm = it.groupValues[1] in setOf("오후", "저녁", "밤")
            if (pm && h < 12) h += 12
            if (h in 0..23) {
                hour = h
                minute = it.groupValues[3].toIntOrNull() ?: if (it.groupValues[4].isNotEmpty()) 30 else 0
            }
        }
        val title = text.lines().map { it.trim() }.firstOrNull { it.isNotEmpty() }?.take(40).orEmpty()
        val extras = buildMap {
            put("date", date.toString())
            hour?.let { put("time", "%02d:%02d".format(it, minute)) }
            put("title", title)
        }
        val label = "일정 · ${date.monthValue}월 ${date.dayOfMonth}일" + (hour?.let { " %02d:%02d".format(it, minute) } ?: "")
        return SmartAction(SmartActionType.EVENT, date.toString() + (extras["time"]?.let { "T$it" } ?: ""), label, extras)
    }
}
