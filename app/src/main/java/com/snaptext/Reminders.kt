package com.snaptext

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** Once a day, at the hour from the settings: quiz cards to go over and coupons about to end. All on the phone. */
object Reminders {
    val HOURS = listOf(9 to "아침 9시", 12 to "낮 12시", 20 to "저녁 8시")
    const val ACTION_RUN = "com.snaptext.action.REMIND"
    private const val QUIZ = "quiz"
    private const val COUPON = "coupon"

    private fun prefs(context: Context) = context.getSharedPreferences("reminders", Context.MODE_PRIVATE)
    private fun ranOn(context: Context, day: LocalDate) = prefs(context).getString("lastRun", null) == day.toString()

    /** The next time to look: today's hour if it is still ahead and today is not done yet, or else tomorrow's. */
    fun nextRun(now: LocalDateTime, hour: Int, ranToday: Boolean): LocalDateTime {
        val today = now.toLocalDate().atTime(hour, 0)
        return if (!ranToday && now < today) today else today.plusDays(1)
    }

    /** Sets (or, with both reminders off, removes) the alarm for the next look. */
    fun schedule(context: Context) {
        val s = SettingsRepository.get(context).settings.value
        val alarms = context.getSystemService(AlarmManager::class.java)
        val run = PendingIntent.getBroadcast(
            context, 0, Intent(context, ReminderReceiver::class.java).setAction(ACTION_RUN),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        if (!s.quizReminder && !s.couponReminder) {
            alarms.cancel(run)
            return
        }
        val now = LocalDateTime.now()
        val at = nextRun(now, s.reminderHour, ranOn(context, now.toLocalDate()))
        // To the minute is not needed, so no exact-alarm permission.
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), run)
    }

    /** Shows what is due today, once a day. */
    suspend fun run(context: Context) {
        val today = LocalDate.now()
        val s = SettingsRepository.get(context).settings.value
        if (ranOn(context, today) || LocalDateTime.now() < today.atTime(s.reminderHour, 0)) return
        prefs(context).edit().putString("lastRun", today.toString()).apply()
        val store = CollectionStore.get(context)
        if (s.quizReminder) {
            val due = store.decks.get().sumOf { Review.dueCount(it, today) }
            if (due > 0) notify(context, QUIZ, "오늘 복습할 카드 ${due}장", "잊을 때쯤 한 번 더 풀면 오래 기억돼요.", LaunchAction.ACTION_QUIZ)
        }
        if (s.couponReminder) {
            val soon = Coupons.toRemind(store.coupons.get(), today)
            if (soon.isNotEmpty()) {
                val lines = soon.map { "${it.name.ifEmpty { "쿠폰" }} · ${Coupons.status(it, today)}" }
                notify(context, COUPON, if (soon.size == 1) lines[0] else "곧 끝나는 쿠폰 ${soon.size}개", if (soon.size == 1) "잊기 전에 쓰세요." else lines.joinToString("\n"), LaunchAction.ACTION_COUPONS)
            }
        }
    }

    fun allowed(context: Context): Boolean = NotificationManagerCompat.from(context).areNotificationsEnabled() &&
        (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)

    @SuppressLint("MissingPermission") // asked in allowed()
    private fun notify(context: Context, channel: String, title: String, text: String, action: String) {
        if (!allowed(context)) return
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(channel, if (channel == QUIZ) "퀴즈 복습" else "쿠폰 기한", NotificationManager.IMPORTANCE_DEFAULT),
        )
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java).setAction(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val note = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_tile_scan)
            .setContentTitle(title)
            .setContentText(text.replace("\n", ", "))
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            // What a coupon is for stays off a locked screen.
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(channel.hashCode(), note)
    }
}

/** The daily alarm, and the moments after which alarms are gone or wrong: a restart, an update, a clock change. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                Reminders.run(app)
                Reminders.schedule(app)
                if (intent.action != Reminders.ACTION_RUN) QuoteWidget.refresh(app)
            } catch (e: Exception) {
                Log.e("SnapText", "Reminder failed", e)
            } finally {
                pending.finish()
            }
        }
    }
}
