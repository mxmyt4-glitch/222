
package ru.parawidget

import android.content.Context
import android.util.Xml
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.InputStream
import java.util.zip.ZipInputStream

data class Lesson(
    val date: String,
    val time: String,
    val subject: String,
    val kind: String,
    val topic: String,
    val teacher: String,
    val room: String
)

object ScheduleStore {
    private const val PREFS = "schedule_data"
    private const val KEY = "lessons"

    fun save(context: Context, lessons: List<Lesson>) {
        val array = JSONArray()
        lessons.forEach { lesson ->
            array.put(
                JSONObject()
                    .put("date", lesson.date)
                    .put("time", lesson.time)
                    .put("subject", lesson.subject)
                    .put("kind", lesson.kind)
                    .put("topic", lesson.topic)
                    .put("teacher", lesson.teacher)
                    .put("room", lesson.room)
            )
        }

        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY, array.toString())
            .apply()
    }

    fun load(context: Context): List<Lesson> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, "[]") ?: "[]"

        val array = JSONArray(raw)

        return (0 until array.length()).map { i ->
            val o = array.getJSONObject(i)

            Lesson(
                o.optString("date"),
                o.optString("time"),
                o.optString("subject"),
                o.optString("kind"),
                o.optString("topic"),
                o.optString("teacher"),
                o.optString("room")
            )
        }
    }
}

/**
 * XLSX reader based on the Open XML ZIP format.
 */
class XlsxScheduleParser(private val input: InputStream) {

    private val zipEntries = mutableMapOf<String, ByteArray>()
    private val sharedStrings = mutableListOf<String>()

    fun parse(): List<Lesson> {
        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (!entry.isDirectory) {
                    zipEntries[entry.name] = zip.readBytes()
                }
            }
        }

        zipEntries["xl/sharedStrings.xml"]?.let(::readSharedStrings)

        val sheetPath = findScheduleSheet()
        val sheetBytes = zipEntries[sheetPath]
            ?: error("Не найден лист «Расписание (список)»")

        val rows = readRows(sheetBytes)
        require(rows.isNotEmpty()) { "Лист расписания пуст" }

        val headerIndex = rows.indexOfFirst { row ->
            row.values.any { it.equals("Дата", true) } &&
                row.values.any { it.contains("Дисциплина", true) }
        }

        require(headerIndex >= 0) {
            "Не найдена строка заголовков (Дата, Дисциплина)"
        }

        val headers = rows[headerIndex]

        fun col(name: String): Int =
            headers.entries.firstOrNull {
                it.value.trim().equals(name, ignoreCase = true)
            }?.key ?: -1

        val dateCol = col("Дата")
        val timeCol = col("Время")
        val groupCol = col("Группа")
        val subjectCol = col("Дисциплина")
        val kindCol = col("Вид занятия / форма контроля")
        val topicCol = col("Тема")
        val teacherCol = col("Преподаватель")
        val roomCol = col("Аудитория")

        require(
            dateCol >= 0 &&
                timeCol >= 0 &&
                groupCol >= 0 &&
                subjectCol >= 0
        ) {
            "В таблице не хватает обязательных колонок"
        }

        val allowedTimes = setOf(
            "09:00 - 10:30",
            "10:45 - 12:15",
            "12:30 - 14:00",
            "16:00 - 17:30"
        )

        val specialLessonRegex = Regex(
            "зач[её]т|консультац",
            RegexOption.IGNORE_CASE
        )

        val result = mutableListOf<Lesson>()

        for (row in rows.drop(headerIndex + 1)) {

            fun value(index: Int): String =
                if (index < 0) "" else row[index].orEmpty().trim()

            val group = value(groupCol)
            val subject = value(subjectCol)
            val kind = value(kindCol)

            val time = value(timeCol)
                .replace('–', '-')
                .replace(Regex("\\s+"), " ")

            val date = normalizeDate(value(dateCol))

            val isSpecialLesson = specialLessonRegex.containsMatchIn(kind)

            if (!group.contains("942") ||
                !group.contains("ОТОР", ignoreCase = true)
            ) continue

            // Обычные строки без дисциплины пропускаем.
            // Зачёты и консультации сохраняем даже без дисциплины.
            if (subject.isBlank() && !isSpecialLesson) continue

            if (subject.contains("Самостоятельная работа", ignoreCase = true)) {
                continue
            }

            if (time !in allowedTimes) continue
            if (date.isBlank()) continue

            result += Lesson(
                date = date,
                time = time,
                subject = subject,
                kind = kind,
                topic = value(topicCol),
                teacher = value(teacherCol),
                room = value(roomCol)
            )
        }

        return result.distinctBy {
            "${it.date}|${it.time}|${it.subject}|${it.kind}|${it.teacher}|${it.room}"
        }.sortedWith(
            compareBy<Lesson> { it.date }.thenBy { it.time }
        )
    }

    private fun normalizeDate(raw: String): String {
        val s = raw.trim()
        if (Regex("\\d{2}\\.\\d{2}\\.\\d{4}").matches(s)) return s
        return s
    }

    private fun findScheduleSheet(): String {
        val workbook = zipEntries["xl/workbook.xml"]
            ?: error("Некорректный XLSX: нет workbook.xml")

        val rels = zipEntries["xl/_rels/workbook.xml.rels"]
            ?: error("Некорректный XLSX: нет workbook relationships")

        val relationshipTargets = mutableMapOf<String, String>()

        val relParser = Xml.newPullParser()
        relParser.setInput(rels.inputStream(), "UTF-8")

        var event = relParser.eventType

        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG &&
                relParser.name.substringAfter(':') == "Relationship"
            ) {
                val id = relParser.getAttributeValue(null, "Id")
                val target = relParser.getAttributeValue(null, "Target")

                if (id != null && target != null) {
                    val normalized = if (target.startsWith("/")) {
                        target.removePrefix("/")
                    } else {
                        "xl/" + target.removePrefix("./")
                    }

                    relationshipTargets[id] = normalized
                }
            }

            event = relParser.next()
        }

        val parser = Xml.newPullParser()
        parser.setInput(workbook.inputStream(), "UTF-8")

        event = parser.eventType

        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG &&
                parser.name.substringAfter(':') == "sheet"
            ) {
                val name = parser.getAttributeValue(null, "name")

                val rid = parser.getAttributeValue(
                    "http://schemas.openxmlformats.org/officeDocument/2006/relationships",
                    "id"
                ) ?: (0 until parser.attributeCount)
                    .firstOrNull {
                        parser.getAttributeName(it).substringAfter(':') == "id"
                    }
                    ?.let { parser.getAttributeValue(it) }

                if (name == "Расписание (список)" && rid != null) {
                    return relationshipTargets[rid]
                        ?: error("Не найдена ссылка на лист расписания")
                }
            }

            event = parser.next()
        }

        error("В книге нет листа «Расписание (список)»")
    }

    private fun readSharedStrings(bytes: ByteArray) {
        val parser = Xml.newPullParser()
        parser.setInput(bytes.inputStream(), "UTF-8")

        var current = StringBuilder()
        var inItem = false
        var inText = false
        var event = parser.eventType

        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                when (parser.name.substringAfter(':')) {
                    "si" -> {
                        current = StringBuilder()
                        inItem = true
                    }

                    "t" -> if (inItem) inText = true
                }
            } else if (event == XmlPullParser.TEXT && inText) {
                current.append(parser.text)
            } else if (event == XmlPullParser.END_TAG) {
                when (parser.name.substringAfter(':')) {
                    "t" -> inText = false

                    "si" -> {
                        sharedStrings.add(current.toString())
                        inItem = false
                    }
                }
            }

            event = parser.next()
        }
    }

    private fun readRows(bytes: ByteArray): List<Map<Int, String>> {
        val parser = Xml.newPullParser()
        parser.setInput(bytes.inputStream(), "UTF-8")

        val rows = mutableListOf<Map<Int, String>>()
        var row = mutableMapOf<Int, String>()
        var cellRef = ""
        var cellType = ""
        var value = StringBuilder()
        var inValue = false
        var inInlineText = false
        var event = parser.eventType

        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                when (parser.name.substringAfter(':')) {
                    "row" -> row = mutableMapOf()

                    "c" -> {
                        cellRef = parser.getAttributeValue(null, "r") ?: ""
                        cellType = parser.getAttributeValue(null, "t") ?: ""
                        value = StringBuilder()
                    }

                    "v" -> inValue = true

                    "t" -> if (cellType == "inlineStr") {
                        inInlineText = true
                    }
                }
            } else if (event == XmlPullParser.TEXT) {
                if (inValue || inInlineText) {
                    value.append(parser.text)
                }
            } else if (event == XmlPullParser.END_TAG) {
                when (parser.name.substringAfter(':')) {
                    "v" -> inValue = false
                    "t" -> inInlineText = false

                    "c" -> {
                        val column = cellRef
                            .takeWhile { it.isLetter() }
                            .fold(0) { acc, ch ->
                                acc * 26 + (ch.uppercaseChar() - 'A' + 1)
                            } - 1

                        val raw = value.toString()

                        val resolved = if (cellType == "s") {
                            sharedStrings.getOrNull(
                                raw.toIntOrNull() ?: -1
                            ) ?: raw
                        } else {
                            raw
                        }

                        if (column >= 0) {
                            row[column] = resolved
                        }
                    }

                    "row" -> rows.add(row.toMap())
                }
            }

            event = parser.next()
        }

        return rows
    }
}
