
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

            ACTION_REFRESH -> {
                if (id != AppWidgetManager.INVALID_APPWIDGET_ID) {
                    resetDate(context, id)
                    updateOne(
                        context,
                        AppWidgetManager.getInstance(context),
                        id
                    )
                } else {
                    updateAll(context)
                }
            }

            ACTION_PREVIOUS, ACTION_NEXT -> {
                if (id == AppWidgetManager.INVALID_APPWIDGET_ID) return

                val date = getSelectedDate(context, id)

                val calendar = Calendar.getInstance().apply {
                    timeInMillis = date
                    add(
                        Calendar.DAY_OF_YEAR,
                        if (intent.action == ACTION_NEXT) 1 else -1
                    )
                }

                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit()
                    .putLong("date_$id", startOfDay(calendar))
                    .apply()

                updateOne(
                    context,
                    AppWidgetManager.getInstance(context),
                    id
                )
            }
        }
    }

    companion object {

        const val ACTION_REFRESH = "ru.parawidget.REFRESH"
        const val ACTION_PREVIOUS = "ru.parawidget.PREVIOUS"
        const val ACTION_NEXT = "ru.parawidget.NEXT"

        private const val PREFS = "widget_state"

        fun startOfDay(calendar: Calendar): Long {
            return (calendar.clone() as Calendar).apply {
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
        }

        fun baseDate(): Long {
            val calendar = Calendar.getInstance()

            if (calendar.get(Calendar.HOUR_OF_DAY) >= 18) {
                calendar.add(Calendar.DAY_OF_YEAR, 1)
            }

            return startOfDay(calendar)
        }

        fun getSelectedDate(
            context: Context,
            widgetId: Int
        ): Long {
            val prefs = context.getSharedPreferences(
                PREFS,
                Context.MODE_PRIVATE
            )

            val stored = prefs.getLong("date_$widgetId", -1L)

            if (stored > 0L) return stored

            val initial = baseDate()

            prefs.edit()
                .putLong("date_$widgetId", initial)
                .apply()

            return initial
        }

        private fun resetDate(
            context: Context,
            widgetId: Int
        ) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putLong("date_$widgetId", baseDate())
                .apply()
        }

        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)

            val component = ComponentName(
                context,
                ScheduleWidget::class.java
            )

            manager.getAppWidgetIds(component).forEach { id ->
                resetDate(context, id)
                updateOne(context, manager, id)
            }

            AlarmPlan.scheduleNext(context)
        }

        private fun updateOne(
            context: Context,
            manager: AppWidgetManager,
            widgetId: Int
        ) {
            val dateMillis = getSelectedDate(context, widgetId)

            val calendar = Calendar.getInstance().apply {
                timeInMillis = dateMillis
            }

            val dateText = SimpleDateFormat(
                "EEEE, d MMMM",
                Locale("ru")
            ).format(calendar.time)
                .replaceFirstChar { it.uppercaseChar() }

            val views = RemoteViews(
                context.packageName,
                R.layout.widget
            )

            views.setTextViewText(
                R.id.widget_title,
                "942 (ОТОР) · $dateText"
            )

            // Список занятий выбранной календарной даты
            val serviceIntent = Intent(
                context,
                ScheduleListService::class.java
            ).apply {
                putExtra(
                    AppWidgetManager.EXTRA_APPWIDGET_ID,
                    widgetId
                )
                putExtra("dateMillis", dateMillis)

                data = Uri.parse(
                    toUri(Intent.URI_INTENT_SCHEME)
                )
            }

            views.setRemoteAdapter(
                R.id.widget_list,
                serviceIntent
            )

            views.setEmptyView(
                R.id.widget_list,
                R.id.widget_empty
            )

            // Кнопки переключения и обновления
            fun setBroadcastButton(
                viewId: Int,
                action: String
            ) {
                val buttonIntent = Intent(
                    context,
                    ScheduleWidget::class.java
                ).apply {
                    this.action = action

                    putExtra(
                        AppWidgetManager.EXTRA_APPWIDGET_ID,
                        widgetId
                    )

                    data = Uri.parse(
                        "parawidget://$action/$widgetId"
                    )
                }

                val pendingIntent = PendingIntent.getBroadcast(
                    context,
                    widgetId * 100 + viewId,
                    buttonIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or
                        PendingIntent.FLAG_IMMUTABLE
                )

                views.setOnClickPendingIntent(
                    viewId,
                    pendingIntent
                )
            }

            setBroadcastButton(
                R.id.widget_previous,
                ACTION_PREVIOUS
            )

            setBroadcastButton(
                R.id.widget_next,
                ACTION_NEXT
            )

            setBroadcastButton(
                R.id.widget_refresh,
                ACTION_REFRESH
            )

            // Кнопка «Нед» напрямую открывает MainActivity
            val weekIntent = Intent(
                context,
                MainActivity::class.java
            ).apply {
                putExtra(
                    MainActivity.EXTRA_SHOW_WEEK,
                    true
                )

                putExtra(
                    MainActivity.EXTRA_DATE,
                    dateMillis
                )

                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP
                )

                data = Uri.parse(
                    "parawidget://week/$widgetId"
                )
            }

            val weekPendingIntent = PendingIntent.getActivity(
                context,
                widgetId * 100 + R.id.widget_week,
                weekIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or
                    PendingIntent.FLAG_IMMUTABLE
            )

            views.setOnClickPendingIntent(
                R.id.widget_week,
                weekPendingIntent
            )

            manager.updateAppWidget(widgetId, views)

            manager.notifyAppWidgetViewDataChanged(
                widgetId,
                R.id.widget_list
            )
        }
    }
}
