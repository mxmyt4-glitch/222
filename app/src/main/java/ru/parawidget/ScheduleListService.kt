
package ru.parawidget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class ScheduleListService : RemoteViewsService() {

    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory {
        return ScheduleFactory(applicationContext, intent)
    }
}

private data class ScheduleRow(
    val header: Boolean,
    val title: String,
    val time: String = "",
    val subject: String = "",
    val teacher: String = "",
    val room: String = ""
)

private class ScheduleFactory(
    private val context: android.content.Context,
    private val intent: Intent
) : RemoteViewsService.RemoteViewsFactory {

    private val rows = mutableListOf<ScheduleRow>()

    override fun onCreate() {
        loadRows()
    }

    override fun onDataSetChanged() {
        loadRows()
    }

    override fun onDestroy() {
        rows.clear()
    }

    override fun getCount() = rows.size

    override fun getViewAt(position: Int): RemoteViews? {
        val row = rows.getOrNull(position) ?: return null

        if (row.header) {
            return RemoteViews(context.packageName, R.layout.widget_item_header).apply {
                setTextViewText(R.id.item_header_text, row.title)
            }
        }

        return RemoteViews(context.packageName, R.layout.widget_item).apply {
            setTextViewText(R.id.item_time, row.time)
            setTextViewText(R.id.item_subject, row.subject)
            setTextViewText(R.id.item_teacher, row.teacher)
            setTextViewText(R.id.item_room, row.room)
        }
    }

    override fun getLoadingView(): RemoteViews? = null

    override fun getViewTypeCount() = 2

    override fun getItemId(position: Int) = position.toLong()

    override fun hasStableIds() = true

    private fun loadRows() {
        rows.clear()

        val offset = intent.getIntExtra("offset", 0)
        val week = intent.getBooleanExtra("week", false)

        val base = Calendar.getInstance().apply {
            if (get(Calendar.HOUR_OF_DAY) >= 18) add(Calendar.DAY_OF_YEAR, 1)
            add(Calendar.DAY_OF_YEAR, offset)
        }

        val lessons = ScheduleStore.load(context)
        val dateFormat = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault())
        val titleFormat = SimpleDateFormat("EEEE, d MMMM", Locale("ru"))

        if (!week) {
            val date = dateFormat.format(base.time)
            val dayLessons = lessons.filter { it.date == date }.sortedBy { it.time }

            if (dayLessons.isEmpty()) {
                rows.add(ScheduleRow(false, "", "", "Ничего нет"))
                return
            }

            dayLessons.forEach { addLesson(it) }
            return
        }

        val monday = base.clone() as Calendar
        monday.firstDayOfWeek = Calendar.MONDAY
        val dayOfWeek = monday.get(Calendar.DAY_OF_WEEK)
        val difference = (dayOfWeek - Calendar.MONDAY + 7) % 7
        monday.add(Calendar.DAY_OF_YEAR, -difference)

        repeat(7) {
            val date = dateFormat.format(monday.time)
            val dayTitle = titleFormat.format(monday.time)
                .replaceFirstChar { it.uppercaseChar() }

            rows.add(ScheduleRow(true, dayTitle))

            val dayLessons = lessons.filter { it.date == date }.sortedBy { it.time }

            if (dayLessons.isEmpty()) {
                rows.add(ScheduleRow(false, "", "", "Ничего нет"))
            } else {
                dayLessons.forEach { addLesson(it) }
            }

            monday.add(Calendar.DAY_OF_YEAR, 1)
        }
    }

    private fun addLesson(lesson: Lesson) {
        rows.add(
            ScheduleRow(
                header = false,
                title = "",
                time = lesson.time,
                subject = abbreviate(lesson.subject),
                teacher = lesson.teacher.replace("\n", ", "),
                room = lesson.room.replace("\n", ", ")
            )
        )
    }

    private fun abbreviate(value: String): String {
        val words = value.trim().split(Regex("\\s+")).filter { it.isNotBlank() }

        if (words.size < 4) return value

        return words.joinToString("") { word ->
            if (word.equals("и", ignoreCase = true)) {
                "и"
            } else {
                word.first().uppercaseChar().toString()
            }
        }
    }
}
