
package ru.parawidget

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
    val title: String = "",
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

    override fun getLoadingView(): RemoteViews? = null

    override fun getViewTypeCount() = 2

    override fun getItemId(position: Int) = position.toLong()

    override fun hasStableIds() = true

    override fun getViewAt(position: Int): RemoteViews? {
        val row = rows.getOrNull(position) ?: return null

        if (row.header) {
            return RemoteViews(
                context.packageName,
                R.layout.widget_item_header
            ).apply {
                setTextViewText(R.id.item_header_text, row.title)
            }
        }

        return RemoteViews(
            context.packageName,
            R.layout.widget_item
        ).apply {
            setTextViewText(R.id.item_time, row.time)
            setTextViewText(R.id.item_subject, row.subject)
            setTextViewText(R.id.item_teacher, row.teacher)
            setTextViewText(R.id.item_room, row.room)
        }
    }

    private fun loadRows() {
        rows.clear()

        val dateMillis = intent.getLongExtra(
            "dateMillis",
            ScheduleWidget.baseDate()
        )

        val calendar = Calendar.getInstance().apply {
            timeInMillis = dateMillis
        }

        val date = SimpleDateFormat(
            "dd.MM.yyyy",
            Locale.getDefault()
        ).format(calendar.time)

        val lessons = ScheduleStore.load(context)
            .filter { it.date == date }
            .sortedBy { it.time }

        if (lessons.isEmpty()) {
            rows.add(
                ScheduleRow(
                    header = false,
                    subject = "Ничего нет"
                )
            )
            return
        }

        val specialLessonRegex = Regex(
            "зач[её]т|консультац",
            RegexOption.IGNORE_CASE
        )

        lessons.forEach { lesson ->

            val displaySubject = when {
                lesson.subject.isBlank() -> lesson.kind

                specialLessonRegex.containsMatchIn(lesson.kind) ->
                    "${lesson.subject} — ${lesson.kind}"

                else -> lesson.subject
            }

            rows.add(
                ScheduleRow(
                    header = false,
                    time = lesson.time,
                    subject = abbreviate(displaySubject),
                    teacher = lesson.teacher.replace("\n", ", "),
                    room = lesson.room.replace("\n", ", ")
                )
            )
        }
    }

    private fun abbreviate(value: String): String {
        val words = value.trim()
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }

        if (words.size < 4) return value

        return words.joinToString("") {
            if (it.equals("и", ignoreCase = true)) {
                "и"
            } else {
                it.first().uppercaseChar().toString()
            }
        }
    }
}
