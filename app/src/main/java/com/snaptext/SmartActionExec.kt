package com.snaptext

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.net.wifi.WifiNetworkSuggestion
import android.os.Build
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.Settings
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

// Android side of smart actions: opens the matching app for each detected item.

fun SmartActions.execute(context: Context, action: SmartAction) {
    fun open(intent: Intent, fallbackCopy: String, toast: String) {
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { ShareHelper.copyToClipboard(context, fallbackCopy, toast) }
    }
    when (action.type) {
        SmartActionType.URL -> open(Intent(Intent.ACTION_VIEW, Uri.parse(action.value)), action.value, "링크를 복사했어요.")
        SmartActionType.EMAIL -> open(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:${action.value}")), action.value, "이메일을 복사했어요.")
        SmartActionType.PHONE -> open(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${action.value}")), action.value, "전화번호를 복사했어요.")
        SmartActionType.ACCOUNT -> ShareHelper.copyToClipboard(context, action.value, "번호 복사됨 · ${action.value}")
        SmartActionType.CONTACT -> {
            val e = action.extras
            val intent = Intent(ContactsContract.Intents.Insert.ACTION).apply {
                type = ContactsContract.RawContacts.CONTENT_TYPE
                e["name"]?.let { putExtra(ContactsContract.Intents.Insert.NAME, it) }
                e["phone"]?.let { putExtra(ContactsContract.Intents.Insert.PHONE, it) }
                e["email"]?.let { putExtra(ContactsContract.Intents.Insert.EMAIL, it) }
                e["company"]?.let { putExtra(ContactsContract.Intents.Insert.COMPANY, it) }
            }
            open(intent, action.value, "전화번호를 복사했어요.")
        }
        SmartActionType.EVENT -> {
            val e = action.extras
            val date = LocalDate.parse(e["date"])
            val time = e["time"]
            val zone = ZoneId.systemDefault()
            val start = if (time != null) {
                val (h, m) = time.split(":").map { it.toInt() }
                LocalDateTime.of(date.year, date.month, date.dayOfMonth, h, m).atZone(zone)
            } else {
                date.atStartOfDay(zone)
            }
            val startMs = start.toInstant().toEpochMilli()
            // An all-day event ends at the start of the day after its last one.
            val endMs = if (time != null) startMs + 3_600_000L else (e["end"]?.let(LocalDate::parse) ?: date)
                .plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val intent = Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI).apply {
                putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMs)
                putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMs)
                if (time == null) putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, true)
                putExtra(CalendarContract.Events.TITLE, e["title"].orEmpty())
            }
            open(intent, action.label, "일정을 복사했어요.")
        }
        SmartActionType.ADDRESS ->
            open(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(action.value))), action.value, "주소를 복사했어요.")
        SmartActionType.PARCEL -> {
            val url = "https://search.naver.com/search.naver?query=" + Uri.encode("${action.value} 택배조회")
            open(Intent(Intent.ACTION_VIEW, Uri.parse(url)), action.value, "송장번호를 복사했어요.")
        }
        SmartActionType.WIFI -> connectWifi(context, action.extras["ssid"], action.extras["password"].orEmpty())
    }
}

/** Copies the password, then asks Android to add the network (Android 11+) or opens Wi-Fi settings. */
fun SmartActions.connectWifi(context: Context, ssid: String?, password: String) {
    ShareHelper.copyToClipboard(context, password, "Wi-Fi 비밀번호를 복사했어요.")
    if (ssid != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        val added = runCatching {
            val builder = WifiNetworkSuggestion.Builder().setSsid(ssid)
            if (password.isNotEmpty()) builder.setWpa2Passphrase(password)
            val intent = Intent(Settings.ACTION_WIFI_ADD_NETWORKS)
                .putParcelableArrayListExtra(Settings.EXTRA_WIFI_NETWORK_LIST, arrayListOf(builder.build()))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }.isSuccess
        if (added) return
    }
    runCatching { context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}
