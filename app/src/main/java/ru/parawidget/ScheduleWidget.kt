
package ru.parawidget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.RemoteViews
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class ScheduleWidget : AppWidgetProvider() {

    companion object {
        private const val ACTION_REFRESH = "ru.parawidget.REFRESH"
        private const val ACTION_PREVIOUS = "ru.parawidget.PREVIOUS"
        private const val ACTION_NEXT = "ru.parawidget.NEXT"
        private const val ACTION_WEEK = "ru.parawidget.WEEK"
        private const val PREFS = "widget_state"
        private const val KEY_DATE = "selected_date"

        fun baseDate(): Long {
            val calendar = Calendar.getInstance()
            if (calendar.get(Calendar.HOUR_OF_DAY) >= 18) {
                calendar.add(Calendar.DAY_OF_YEAR, 1)
            }
            calendar.set(Calendar.HOUR_OF_DAY, 0)
            calendar.set(Calendar.MINUTE, 0)
            calendar.set(Calendar.SECOND, 0)
            calendar.set(Calendar.MILLISECOND, 0)
            return calendar.timeInMillis
        }

        private fun selectedDate(context: Context): Long {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            if (!prefs.contains(KEY_DATE)) {
                val date = baseDate()
                prefs.edit().putLong(KEY_DATE, date).apply()
                return date
            }
            return prefs.getLong(KEY_DATE, baseDate())
        }

        private fun setSelectedDate(context: Context, date: Long) {
            val calendar = Calendar.getInstance().apply {
                timeInMillis = date
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putLong(KEY_DATE, calendar.timeInMillis).apply()
        }

        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(
                ComponentName(context, ScheduleWidget::class.java)
            )
            if (ids.isNotEmpty()) {
                ids.forEach { updateWidget(context, manager, it) }
                manager.notifyAppWidgetViewDataChanged(ids, R.id.widget_list)
            }
        }

        private fun actionIntent(
            context: Context,
            action: String,
            widgetId: Int,
            requestCode: Int
        ): PendingIntent {
            val intent = Intent(context, ScheduleWidget::class.java).apply {
                this.action = action
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                data = Uri.parse("parawidget://$action/$widgetId")
            }
            return PendingIntent.getBroadcast(
                context,
                requestCode + widgetId,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        private fun updateWidget(
            context: Context,
            manager: AppWidgetManager,
            widgetId: Int
        ) {
            val date = selectedDate(context)
            val calendar = Calendar.getInstance().apply { timeInMillis = date }
            val dateText = SimpleDateFormat(
                "EEEE, d MMMM",
                Locale("ru")
            ).format(calendar.time).replaceFirstChar { it.uppercaseChar() }

            val views = RemoteViews(context.packageName, R.layout.widget).apply {
                setTextViewText(R.id.widget_title, "942 (ОТОР) · $dateText")

                val serviceIntent = Intent(context, ScheduleListService::class.java).apply {
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                    putExtra("dateMillis", date)
                    data = Uri.parse("parawidget://schedule/$widgetId/$date")
                }
                setRemoteAdapter(R.id.widget_list, serviceIntent)
                setEmptyView(R.id.widget_list, R.id.widget_empty)

                setOnClickPendingIntent(
                    R.id.widget_previous,
                    actionIntent(context, ACTION_PREVIOUS, widgetId, 1000)
                )
                setOnClickPendingIntent(
                    R.id.widget_next,
                    actionIntent(context, ACTION_NEXT, widgetId, 2000)
                )
                setOnClickPendingIntent(
                    R.id.widget_refresh,
                    actionIntent(context, ACTION_REFRESH, widgetId, 3000)
                )

                val weekIntent = Intent(context, MainActivity::class.java).apply {
                    putExtra(MainActivity.EXTRA_SHOW_WEEK, true)
                    putExtra(MainActivity.EXTRA_DATE, date)
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                val weekPending = PendingIntent.getActivity(
                    context,
                    4000 + widgetId,
                    weekIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                setOnClickPendingIntent(R.id.widget_week, weekPending)
            }

            manager.updateAppWidget(widgetId, views)
        }
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        if (!context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).contains(KEY_DATE)) {
            setSelectedDate(context, baseDate())
        }
        appWidgetIds.forEach { updateWidget(context, appWidgetManager, it) }
        appWidgetManager.notifyAppWidgetViewDataChanged(appWidgetIds, R.id.widget_list)
        AlarmPlan.scheduleNext(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)

        when (intent.action) {
            ACTION_REFRESH -> {
                setSelectedDate(context, baseDate())
                updateAll(context)
            }
            ACTION_PREVIOUS, ACTION_NEXT -> {
                val current = selectedDate(context)
                val calendar = Calendar.getInstance().apply {
                    timeInMillis = current
                    add(
                        Calendar.DAY_OF_YEAR,
                        if (intent.action == ACTION_NEXT) 1 else -1
                    )
                }
                setSelectedDate(context, calendar.timeInMillis)
                updateAll(context)
            }
        }
    }
}
