package com.snaptext

import android.content.Context
import android.content.Intent
import android.net.Uri

enum class SmartActionType {
    URL,
    EMAIL,
    PHONE,
    ACCOUNT,
}

data class SmartAction(
    val type: SmartActionType,
    val value: String,
    val label: String,
)

object SmartActions {
    private val urlRegex = Regex("""(?i)\b(?:https?://|www\.)[^\s<>()\[\]{}"'`,;]+""")
    private val emailRegex = Regex("""\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}\b""")
    private val phoneRegex = Regex("""(?<!\d)(?:01[016789]|02|0[3-6][1-5]|070|080|050\d)[-\s.]?\d{3,4}[-\s.]?\d{4}(?!\d)|(?<!\d)1[568]\d{2}[-\s.]?\d{4}(?!\d)""")
    private val accountRegex = Regex("""(?<!\d)\d{3,6}-\d{2,6}-\d{2,7}(?:-\d{1,4})?(?!\d)""")
    private val dateRegex = Regex("""^(?:19|20)\d{2}-(?:0?[1-9]|1[0-2])-(?:0?[1-9]|[12]\d|3[01])$""")

    fun extract(text: String, maxItems: Int = 6): List<SmartAction> {
        if (text.isBlank()) return emptyList()
        val found = mutableListOf<SmartAction>()
        val seen = HashSet<String>()

        fun add(type: SmartActionType, raw: String, display: String = raw) {
            if (found.size >= maxItems) return
            val key = "${type.name}:${raw.lowercase()}"
            if (seen.add(key)) found += SmartAction(type, raw, display)
        }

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

        accountRegex.findAll(text).forEach { m ->
            val value = m.value
            val digits = value.filter { it.isDigit() }
            if (digits.length >= 10 && digits !in phoneDigitSet && !dateRegex.matches(value)) {
                add(SmartActionType.ACCOUNT, value, value)
            }
        }

        return found
    }

    fun execute(context: Context, action: SmartAction) {
        when (action.type) {
            SmartActionType.URL -> {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(action.value)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { context.startActivity(intent) }
                    .onFailure { ShareHelper.copyToClipboard(context, action.value, "링크를 복사했어요.") }
            }
            SmartActionType.EMAIL -> {
                val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:${action.value}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { context.startActivity(intent) }
                    .onFailure { ShareHelper.copyToClipboard(context, action.value, "이메일을 복사했어요.") }
            }
            SmartActionType.PHONE -> {
                val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${action.value}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { context.startActivity(intent) }
                    .onFailure { ShareHelper.copyToClipboard(context, action.value, "전화번호를 복사했어요.") }
            }
            SmartActionType.ACCOUNT -> {
                ShareHelper.copyToClipboard(context, action.value, "번호 복사됨 · ${action.value}")
            }
        }
    }
}
