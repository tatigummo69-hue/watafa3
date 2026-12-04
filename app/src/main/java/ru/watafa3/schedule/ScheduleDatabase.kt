package ru.watafa3.schedule

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.time.LocalDate

data class DatedLesson(val date: String, val lesson: Lesson)
data class CatalogGroup(val faculty: String, val course: Int, val name: String, val subgroups: List<String>)

/**
 * Local offline cache. Network updates replace only the selected group's timetable.
 */
class ScheduleDatabase(context: Context) : SQLiteOpenHelper(context, "pick_schedule.db", null, 2) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE groups (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                faculty TEXT NOT NULL,
                course INTEGER NOT NULL,
                group_name TEXT NOT NULL,
                subgroup TEXT NOT NULL,
                UNIQUE(faculty, course, group_name, subgroup)
            )
        """.trimIndent())
        db.execSQL("""
            CREATE TABLE lessons (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                faculty TEXT NOT NULL,
                course INTEGER NOT NULL,
                group_name TEXT NOT NULL,
                subgroup TEXT NOT NULL,
                week_parity INTEGER NOT NULL,
                weekday INTEGER NOT NULL,
                lesson_date TEXT NOT NULL,
                time TEXT NOT NULL,
                name TEXT NOT NULL,
                kind TEXT NOT NULL,
                teacher TEXT NOT NULL,
                room TEXT NOT NULL
            )
        """.trimIndent())
        seedVerifiedSchedule(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE lessons ADD COLUMN lesson_date TEXT")
            db.delete("lessons", null, null)
            db.delete("groups", null, null)
            seedVerifiedSchedule(db)
        }
    }

    private fun seedVerifiedSchedule(db: SQLiteDatabase) {
        db.insertOrThrow("groups", null, ContentValues().apply {
            put("faculty", "ИВТФ"); put("course", 1); put("group_name", "1-46"); put("subgroup", "X")
        })
        val anchor = LocalDate.of(2026, 9, 14)
        for (dayOffset in 0 until 14) {
            val date = anchor.plusDays(dayOffset.toLong())
            Lessons.forDate(date).forEach { lesson ->
                db.insertOrThrow("lessons", null, values("ИВТФ", 1, "1-46", "X", date, lesson))
            }
        }
    }

    private fun values(faculty: String, course: Int, group: String, subgroup: String, date: LocalDate, lesson: Lesson) =
        ContentValues().apply {
            put("faculty", faculty); put("course", course); put("group_name", group); put("subgroup", subgroup)
            put("week_parity", 0); put("weekday", date.dayOfWeek.value); put("lesson_date", date.toString())
            put("time", lesson.time); put("name", lesson.name); put("kind", lesson.kind)
            put("teacher", lesson.teacher); put("room", lesson.room)
        }

    fun replaceSchedule(faculty: String, course: Int, group: String, subgroup: String, rows: List<DatedLesson>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val groupValues = ContentValues().apply {
                put("faculty", faculty); put("course", course); put("group_name", group); put("subgroup", subgroup)
            }
            db.insertWithOnConflict("groups", null, groupValues, SQLiteDatabase.CONFLICT_IGNORE)
            db.delete("lessons", "faculty=? AND course=? AND group_name=? AND subgroup=?",
                arrayOf(faculty, course.toString(), group, subgroup))
            rows.forEach { row ->
                val date = LocalDate.parse(row.date)
                db.insertOrThrow("lessons", null, values(faculty, course, group, subgroup, date, row.lesson))
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun replaceCatalog(entries: List<CatalogGroup>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("groups", null, null)
            entries.forEach { entry ->
                entry.subgroups.distinct().forEach { subgroup ->
                    db.insertWithOnConflict("groups", null, ContentValues().apply {
                        put("faculty", entry.faculty)
                        put("course", entry.course)
                        put("group_name", entry.name)
                        put("subgroup", subgroup)
                    }, SQLiteDatabase.CONFLICT_IGNORE)
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun subgroupsFor(faculty: String, course: Int, group: String): List<String> {
        val result = mutableListOf<String>()
        readableDatabase.rawQuery(
            """SELECT DISTINCT subgroup FROM groups
               WHERE faculty=? AND course=? AND group_name=?
               ORDER BY CASE subgroup WHEN 'X' THEN 0 WHEN 'Y' THEN 1 ELSE 2 END""".trimIndent(),
            arrayOf(faculty, course.toString(), group)
        ).use { cursor -> while (cursor.moveToNext()) result.add(cursor.getString(0)) }
        return result
    }

    fun groupsFor(faculty: String, course: Int): List<String> {
        val result = mutableListOf<String>()
        readableDatabase.rawQuery(
            "SELECT DISTINCT group_name FROM groups WHERE faculty=? AND course=? ORDER BY group_name",
            arrayOf(faculty, course.toString())
        ).use { cursor -> while (cursor.moveToNext()) result.add(cursor.getString(0)) }
        return result
    }

    fun hasLessonsForGroup(faculty: String, course: Int, group: String, subgroup: String): Boolean {
        readableDatabase.rawQuery(
            "SELECT 1 FROM lessons WHERE faculty=? AND course=? AND group_name=? AND subgroup=? LIMIT 1",
            arrayOf(faculty, course.toString(), group, subgroup)
        ).use { return it.moveToFirst() }
    }

    fun lessonsFor(date: LocalDate, faculty: String, course: Int, group: String, subgroup: String): List<Lesson> {
        val result = mutableListOf<Lesson>()
        readableDatabase.rawQuery(
            """SELECT time,name,kind,teacher,room FROM lessons
               WHERE faculty=? AND course=? AND group_name=? AND subgroup=? AND lesson_date=?
               ORDER BY time""".trimIndent(),
            arrayOf(faculty, course.toString(), group, subgroup, date.toString())
        ).use { cursor ->
            while (cursor.moveToNext()) result.add(Lesson(
                cursor.getString(0), cursor.getString(1), cursor.getString(2), cursor.getString(3), cursor.getString(4)
            ))
        }
        return result
    }
}
