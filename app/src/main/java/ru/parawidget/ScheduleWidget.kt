
package ru.parawidget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class ScheduleWidget : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        manager: AppWidgetManager,
        ids: IntArray
    ) {
        ids.forEach { updateOne(context, manager, it) }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)

        val id = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        )

        when (intent.action) {
            ACTION_REFRESH -> updateAll(context)

            ACTION_PREVIOUS, ACTION_NEXT, ACTION_WEEK -> {
                if (id == AppWidgetManager.INVALID_APPWIDGET_ID) return

                val prefs = context.getSharedPreferences("widget_state", Context.MODE_PRIVATE)
                val offset = prefs.getInt("offset_$id", 0)
                val week = prefs.getBoolean("week_$id", false)

                when (intent.action) {
                    ACTION_PREVIOUS ->
                        prefs.edit().putInt("offset_$id", offset - if (week) 7 else 1).apply()

                    ACTION_NEXT ->
                        prefs.edit().putInt("offset_$id", offset + if (week) 7 else 1).apply()

                    ACTION_WEEK ->
                        prefs.edit().putBoolean("week_$id", !week).apply()
                }

                updateOne(context, AppWidgetManager.getInstance(context), id)
            }
        }
    }

    companion object {
        const val ACTION_REFRESH = "ru.parawidget.REFRESH"
        const val ACTION_PREVIOUS = "ru.parawidget.PREVIOUS"
        const val ACTION_NEXT = "ru.parawidget.NEXT"
        const val ACTION_WEEK = "ru.parawidget.WEEK"

        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, ScheduleWidget::class.java)

            manager.getAppWidgetIds(component).forEach {
                updateOne(context, manager, it)
            }

            AlarmPlan.scheduleNext(context)
        }

        private fun updateOne(
            context: Context,
            manager: AppWidgetManager,
            widgetId: Int
        ) {
            val prefs = context.getSharedPreferences("widget_state", Context.MODE_PRIVATE)
            val offset = prefs.getInt("offset_$widgetId", 0)
            val week = prefs.getBoolean("week_$widgetId", false)

            val calendar = Calendar.getInstance().apply {
                if (get(Calendar.HOUR_OF_DAY) >= 18) add(Calendar.DAY_OF_YEAR, 1)
                add(Calendar.DAY_OF_YEAR, offset)
            }

            val dateText = SimpleDateFormat(
                "EEEE, d MMMM",
                Locale("ru")
            ).format(calendar.time)

            val views = RemoteViews(context.packageName, R.layout.widget)

            views.setTextViewText(
                R.id.widget_title,
                if (week) "942 (ОТОР) · Неделя" else "942 (ОТОР) · $dateText"
            )

            views.setTextViewText(
                R.id.widget_week,
                if (week) "День" else "Нед"
            )

            val serviceIntent = Intent(context, ScheduleListService::class.java).apply {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                putExtra("offset", offset)
                putExtra("week", week)
                data = android.net.Uri.parse(toUri(Intent.URI_INTENT_SCHEME))
            }

            views.setRemoteAdapter(R.id.widget_list, serviceIntent)
            views.setEmptyView(R.id.widget_list, R.id.widget_empty)

            fun button(id: Int, action: String) {
                val intent = Intent(context, ScheduleWidget::class.java).apply {
                    this.action = action
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                }

                val pending = PendingIntent.getBroadcast(
                    context,
                    widgetId * 10 + id,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                views.setOnClickPendingIntent(id, pending)
            }

            button(R.id.widget_previous, ACTION_PREVIOUS)
            button(R.id.widget_next, ACTION_NEXT)
            button(R.id.widget_week, ACTION_WEEK)
            button(R.id.widget_refresh, ACTION_REFRESH)

            manager.updateAppWidget(widgetId, views)
            manager.notifyAppWidgetViewDataChanged(widgetId, R.id.widget_list)
        }
    }
}
