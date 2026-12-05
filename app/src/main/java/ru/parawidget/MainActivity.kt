
package ru.parawidget

import android.app.Activity
import android.app.AlarmManager
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class MainActivity : Activity() {

    companion object {
        const val EXTRA_SHOW_WEEK = "show_week"
        const val EXTRA_DATE = "week_date"
    }

    private val pickExcelRequest = 42

    private val backgroundColor = Color.rgb(24, 24, 24)
    private val cardColor = Color.rgb(48, 48, 48)
    private val white = Color.rgb(245, 245, 245)
    private val muted = Color.rgb(180, 180, 180)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        ensureBundledSchedule()

        val showWeek = intent.getBooleanExtra(EXTRA_SHOW_WEEK, false)
        if (showWeek) {
            showWeekScreen(intent.getLongExtra(EXTRA_DATE, ScheduleWidget.baseDate()))
        } else {
            showHomeScreen()
        }

        if (!showWeek) {
            requestExactAlarmPermission()
            AlarmPlan.scheduleNext(this)
            ScheduleWidget.updateAll(this)
        }
    }

    private fun showHomeScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(28), dp(20), dp(24))
            setBackgroundColor(backgroundColor)
        }

        root.addView(text("Расписание · 942 (ОТОР)", 25, white, true))

        root.addView(text(
            "Импортируйте Excel-файл с расписанием. Старый файл заменяется только после успешной проверки.",
            14, muted
        ).apply {
            setPadding(0, dp(14), 0, dp(20))
        })

        root.addView(actionButton("Выбрать Excel") {
            val picker = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                type = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                addCategory(Intent.CATEGORY_OPENABLE)
                addFlags(
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                )
            }
            startActivityForResult(picker, pickExcelRequest)
        })

        root.addView(actionButton("Обновить виджет и вернуться к текущей дате") {
            ScheduleWidget.updateAll(this)
            Toast.makeText(this, "Виджет обновлён", Toast.LENGTH_SHORT).show()
        })

        root.addView(text(
            "До 18:00 отображается текущая календарная дата, с 18:00 — следующий календарный день.",
            13, muted
        ).apply {
            setPadding(0, dp(22), 0, dp(12))
        })

        root.addView(text(
            "Автообновление выполняется один раз в день в 18:00 по времени телефона.",
            13, muted
        ))

        root.addView(actionButton("Разрешить точное обновление в 18:00") {
            requestExactAlarmPermission()
        })

        setContentView(root)
    }

    private fun showWeekScreen(selectedDate: Long) {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(backgroundColor)
            setPadding(dp(16), dp(20), dp(16), dp(16))
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val title = text("Расписание на неделю", 22, white, true)
        header.addView(title, LinearLayout.LayoutParams(0, -2, 1f))

        val back = Button(this).apply {
            text = "Назад"
            setOnClickListener { showHomeScreen() }
        }
        header.addView(back)

        root.addView(header)

        val monday = Calendar.getInstance().apply {
            timeInMillis = selectedDate
            val difference = (get(Calendar.DAY_OF_WEEK) - Calendar.MONDAY + 7) % 7
            add(Calendar.DAY_OF_YEAR, -difference)
        }

        val dateFormat = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault())
        val titleFormat = SimpleDateFormat("EEEE, d MMMM", Locale("ru"))

        val firstDay = titleFormat.format(monday.time)
            .replaceFirstChar { it.uppercaseChar() }
        val lastDay = (monday.clone() as Calendar).apply {
            add(Calendar.DAY_OF_YEAR, 6)
        }

        root.addView(text(
            "$firstDay — ${SimpleDateFormat("d MMMM", Locale("ru")).format(lastDay.time)}",
            14, muted
        ).apply {
            setPadding(0, dp(5), 0, dp(16))
        })

        val scroll = ScrollView(this).apply {
            isFillViewport = true
        }

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        val allLessons = ScheduleStore.load(this)

        repeat(7) {
            val date = dateFormat.format(monday.time)
            val dayTitle = titleFormat.format(monday.time)
                .replaceFirstChar { it.uppercaseChar() }

            val dayLessons = allLessons
                .filter { it.date == date }
                .sortedBy { it.time }

            val dayCard = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(12), dp(14), dp(12))
                background = rounded(cardColor, 14)
            }

            dayCard.addView(text(dayTitle, 17, white, true))

            if (dayLessons.isEmpty()) {
                dayCard.addView(text("Ничего нет", 14, muted).apply {
                    setPadding(0, dp(8), 0, 0)
                })
            } else {
                dayLessons.forEach { lesson ->
                    val lessonCard = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(dp(11), dp(9), dp(11), dp(9))
                        background = rounded(Color.rgb(65, 65, 65), 10)
                    }

                    lessonCard.addView(text(lesson.time, 12, muted, true))
                    lessonCard.addView(text(abbreviate(lesson.subject), 16, white, true).apply {
                        setPadding(0, dp(4), 0, 0)
                    })

                    if (lesson.teacher.isNotBlank()) {
                        lessonCard.addView(text(
                            lesson.teacher.replace("\n", ", "),
                            13, muted
                        ).apply { setPadding(0, dp(4), 0, 0) })
                    }

                    if (lesson.room.isNotBlank()) {
                        lessonCard.addView(text(
                            lesson.room.replace("\n", ", "),
                            13, muted
                        ))
                    }

                    dayCard.addView(lessonCard, LinearLayout.LayoutParams(
                        -1, -2
                    ).apply {
                        topMargin = dp(8)
                    })
                }
            }

            content.addView(dayCard, LinearLayout.LayoutParams(
                -1, -2
            ).apply {
                bottomMargin = dp(12)
            })

            monday.add(Calendar.DAY_OF_YEAR, 1)
        }

        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        setContentView(root)
    }

    private fun text(
        value: String,
        size: Int,
        color: Int,
        bold: Boolean = false
    ) = TextView(this).apply {
        text = value
        textSize = size.toFloat()
        setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

    private fun actionButton(label: String, action: () -> Unit) =
        Button(this).apply {
            text = label
            isAllCaps = false
            setOnClickListener { action() }
        }

    private fun rounded(color: Int, radius: Int): GradientDrawable {
        return GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun abbreviate(value: String): String {
        val words = value.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.size < 4) return value

        return words.joinToString("") {
            if (it.equals("и", ignoreCase = true)) "и"
            else it.first().uppercaseChar().toString()
        }
    }

    private fun ensureBundledSchedule() {
        if (ScheduleStore.load(this).isNotEmpty()) return

        try {
            assets.open("Декабрь.xlsx").use { stream ->
                val lessons = XlsxScheduleParser(stream).parse()
                if (lessons.isNotEmpty()) ScheduleStore.save(this, lessons)
            }
        } catch (_: Exception) {
            // Можно импортировать файл вручную.
        }
    }

    private fun requestExactAlarmPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = getSystemService(ALARM_SERVICE) as AlarmManager
            if (!manager.canScheduleExactAlarms()) {
                try {
                    startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM))
                } catch (_: Exception) {
                    Toast.makeText(
                        this,
                        "Разрешите точные будильники в настройках Android",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    @Deprecated("Deprecated in Android 13 but still available for the document picker result")
    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {
        super.onActivityResult(requestCode, resultCode, data)

        if (requestCode != pickExcelRequest || resultCode != RESULT_OK) return

        val uri: Uri = data?.data ?: return

        try {
            contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )

            val stream = contentResolver.openInputStream(uri)
                ?: error("Не удалось открыть выбранный файл")

            val lessons = XlsxScheduleParser(stream).parse()

            require(lessons.isNotEmpty()) {
                "Не найдены занятия группы 942 (ОТОР) в допустимых временных слотах"
            }

            ScheduleStore.save(this, lessons)
            ScheduleWidget.updateAll(this)

            Toast.makeText(
                this,
                "Импортировано занятий: ${lessons.size}",
                Toast.LENGTH_LONG
            ).show()

        } catch (e: Exception) {
            Toast.makeText(
                this,
                "Ошибка импорта: ${e.message ?: "неизвестная ошибка"}",
                Toast.LENGTH_LONG
            ).show()
        }
    }
}
