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
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { updateOne(context, manager, it) }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_REFRESH) updateAll(context)
    }

    companion object {
        const val ACTION_REFRESH = "ru.parawidget.REFRESH"

        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, ScheduleWidget::class.java)
            manager.getAppWidgetIds(component).forEach { updateOne(context, manager, it) }
            AlarmPlan.scheduleNext(context)
        }

        private fun updateOne(context: Context, manager: AppWidgetManager, widgetId: Int) {
            val views = RemoteViews(context.packageName, R.layout.widget)
            val calendar = Calendar.getInstance()
            if (calendar.get(Calendar.HOUR_OF_DAY) >= 18) calendar.add(Calendar.DAY_OF_YEAR, 1)

            val date = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault()).format(calendar.time)
            val dayTitle = SimpleDateFormat("EEEE, d MMMM", Locale("ru")).format(calendar.time)
            val lessons = ScheduleStore.load(context)
                .filter { it.date == date }
                .sortedBy { it.time }

            val body = if (lessons.isEmpty()) {
                "На этот день занятий нет"
            } else {
                lessons.joinToString("\n\n") { lesson ->
                    buildString {
                        append(lesson.time).append('\n')
                        append(lesson.subject)
                        if (lesson.kind.isNotBlank()) append(" · ").append(lesson.kind)
                        if (lesson.topic.isNotBlank()) append(" · тема ").append(lesson.topic)
                        if (lesson.teacher.isNotBlank()) append('\n').append(lesson.teacher.replace("\n", ", "))
                        if (lesson.room.isNotBlank()) append('\n').append(lesson.room.replace("\n", ", "))
                    }
                }
            }

            views.setTextViewText(R.id.widget_title, "942 (ОТОР) · $dayTitle")
            views.setTextViewText(R.id.widget_body, body)

            val refreshIntent = Intent(context, ScheduleWidget::class.java).setAction(ACTION_REFRESH)
            val refreshPending = PendingIntent.getBroadcast(
                context, widgetId, refreshIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_refresh, refreshPending)

            val openIntent = Intent(context, MainActivity::class.java)
            val openPending = PendingIntent.getActivity(
                context, widgetId, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, openPending)
            manager.updateAppWidget(widgetId, views)
        }
    }
}
