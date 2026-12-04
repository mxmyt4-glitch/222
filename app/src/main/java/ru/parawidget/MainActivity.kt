package ru.parawidget

import android.app.Activity
import android.app.AlarmManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private val pickExcelRequest = 42

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(36, 44, 36, 32)
        }

        root.addView(TextView(this).apply {
            text = "Расписание · 942 (ОТОР)"
            textSize = 24f
        })
        root.addView(TextView(this).apply {
            text = "Импортируйте Excel-файл с расписанием. Для следующего месяца выберите новый файл — старое расписание заменится только после успешной проверки."
            textSize = 15f
            setPadding(0, 20, 0, 22)
        })

        root.addView(Button(this).apply {
            text = "Выбрать Excel"
            setOnClickListener {
                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    type = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                    addCategory(Intent.CATEGORY_OPENABLE)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
                }
                startActivityForResult(intent, pickExcelRequest)
            }
        })

        root.addView(Button(this).apply {
            text = "Обновить виджет сейчас"
            setOnClickListener {
                ScheduleWidget.updateAll(this@MainActivity)
                Toast.makeText(this@MainActivity, "Виджет обновлён", Toast.LENGTH_SHORT).show()
            }
        })

        root.addView(TextView(this).apply {
            text = "Правило даты: до 18:00 отображается текущий календарный день, начиная с 18:00 — следующий календарный день. Пустые слоты и самостоятельная работа не отображаются."
            textSize = 14f
            setPadding(0, 22, 0, 18)
        })

        root.addView(TextView(this).apply {
            text = "Автообновление запланировано один раз в день на 18:00 по времени телефона. Без периодического WorkManager и фонового сервиса."
            textSize = 13f
        })

        root.addView(Button(this).apply {
            text = "Разрешить точное обновление в 18:00"
            setOnClickListener { requestExactAlarmPermission() }
        })

        root.addView(TextView(this).apply {
            text = "После импорта Excel расписание сохраняется на телефоне. Интернет для ежедневного показа расписания не нужен."
            textSize = 13f
            setPadding(0, 18, 0, 0)
        })

        setContentView(root)
        ensureBundledSchedule()
        requestExactAlarmPermission()
        AlarmPlan.scheduleNext(this)
        ScheduleWidget.updateAll(this)
    }

    private fun ensureBundledSchedule() {
        if (ScheduleStore.load(this).isNotEmpty()) return
        try {
            assets.open("Декабрь.xlsx").use { stream ->
                val lessons = XlsxScheduleParser(stream).parse()
                if (lessons.isNotEmpty()) ScheduleStore.save(this, lessons)
            }
        } catch (_: Exception) {
            // The user can still import a workbook manually.
        }
    }

    private fun requestExactAlarmPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = getSystemService(ALARM_SERVICE) as AlarmManager
            if (!manager.canScheduleExactAlarms()) {
                try {
                    startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM))
                } catch (_: Exception) {
                    Toast.makeText(this, "Разрешите точные будильники в настройках Android", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    @Deprecated("Deprecated in Android 13 but still available for the document picker result")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != pickExcelRequest || resultCode != RESULT_OK) return
        val uri: Uri = data?.data ?: return
        try {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            val stream = contentResolver.openInputStream(uri) ?: error("Не удалось открыть выбранный файл")
            val lessons = XlsxScheduleParser(stream).parse()
            require(lessons.isNotEmpty()) { "Не найдены занятия группы 942 (ОТОР) в допустимых временных слотах" }
            ScheduleStore.save(this, lessons)
            ScheduleWidget.updateAll(this)
            Toast.makeText(this, "Импортировано занятий: ${lessons.size}", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Ошибка импорта: ${e.message ?: "неизвестная ошибка"}", Toast.LENGTH_LONG).show()
        }
    }
}
