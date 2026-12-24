package com.snaptext

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import android.view.View
import android.widget.RemoteViews
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

/** "오늘의 문장" on the home screen: one of the collected book sentences, a different one each day. */
class QuoteWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val app = context.applicationContext
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                show(app)
            } catch (e: Exception) {
                Log.e("SnapText", "Widget failed", e)
            } finally {
                pending.finish()
            }
        }
    }

    override fun onDisabled(context: Context) {
        context.getSystemService(AlarmManager::class.java).cancel(update(context, IntArray(0)))
    }

    companion object {
        private fun ids(context: Context): IntArray =
            AppWidgetManager.getInstance(context)?.getAppWidgetIds(ComponentName(context, QuoteWidget::class.java)) ?: IntArray(0)

        private fun update(context: Context, ids: IntArray) = PendingIntent.getBroadcast(
            context, 1,
            Intent(context, QuoteWidget::class.java).setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        /** Draws the widget again, after the sentences or the day changed. */
        fun refresh(context: Context) {
            val ids = ids(context)
            if (ids.isNotEmpty()) runCatching { update(context, ids).send() }
        }

        /**
         * Today's sentence: the one [last] shown if that was today, or else the one collected after it,
         * starting over at the end. [quotes] are newest first.
         */
        fun pick(quotes: List<Quote>, last: Long?, lastDay: LocalDate?, today: LocalDate): Quote? {
            if (lastDay == today) quotes.firstOrNull { it.id == last }?.let { return it }
            return quotes.lastOrNull { last != null && it.id > last } ?: quotes.lastOrNull()
        }

        private suspend fun show(context: Context) {
            val ids = ids(context)
            if (ids.isEmpty()) return
            val prefs = context.getSharedPreferences("widget", Context.MODE_PRIVATE)
            val today = LocalDate.now()
            val quote = pick(
                CollectionStore.get(context).quotes.get(),
                prefs.getLong("quote", 0L), prefs.getString("day", null)?.let(LocalDate::parse), today,
            )
            if (quote != null) prefs.edit().putLong("quote", quote.id).putString("day", today.toString()).apply()
            val views = RemoteViews(context.packageName, R.layout.widget_quote).apply {
                setTextViewText(R.id.quote, quote?.text ?: context.getString(R.string.widget_quote_empty))
                setTextViewText(R.id.book, quote?.book.orEmpty())
                setViewVisibility(R.id.book, if (quote?.book.isNullOrEmpty()) View.GONE else View.VISIBLE)
                setOnClickPendingIntent(
                    R.id.widget,
                    PendingIntent.getActivity(
                        context, 1,
                        Intent(context, MainActivity::class.java).setAction(LaunchAction.ACTION_QUOTES).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    ),
                )
            }
            AppWidgetManager.getInstance(context).updateAppWidget(ids, views)
            // The next one shortly after midnight; there is no need to wake the phone for it.
            val midnight = today.plusDays(1).atTime(0, 1).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            context.getSystemService(AlarmManager::class.java).set(AlarmManager.RTC, midnight, update(context, ids))
        }

        fun canAdd(context: Context) = AppWidgetManager.getInstance(context)?.isRequestPinAppWidgetSupported == true
        fun add(context: Context) {
            AppWidgetManager.getInstance(context).requestPinAppWidget(ComponentName(context, QuoteWidget::class.java), null, null)
        }
    }
}
