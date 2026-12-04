package ru.watafa3.schedule

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.time.DayOfWeek

/**
 * Offline timetable database. The schema supports every faculty/course/group/subgroup.
 * The bundled seed currently contains only the verified ИВТФ / 1 / 1-46 / X timetable.
 */
class ScheduleDatabase(context: Context) : SQLiteOpenHelper(context, "pick_schedule.db", null, 1) {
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
        // Keep this database versioned so future semester imports can be migrated safely.
    }

    private fun seedVerifiedSchedule(db: SQLiteDatabase) {
        db.insertOrThrow("groups", null, ContentValues().apply {
            put("faculty", "ИВТФ"); put("course", 1); put("group_name", "1-46"); put("subgroup", "X")
        })
        val anchor = LocalDate.of(2026, 9, 14)
        for (dayOffset in 0 until 14) {
            val date = anchor.plusDays(dayOffset.toLong())
            val monday = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            val parity = Math.floorMod(ChronoUnit.WEEKS.between(anchor, monday), 2L).toInt()
            Lessons.forDate(date).forEach { lesson ->
                db.insertOrThrow("lessons", null, ContentValues().apply {
                    put("faculty", "ИВТФ"); put("course", 1); put("group_name", "1-46"); put("subgroup", "X")
                    put("week_parity", parity); put("weekday", date.dayOfWeek.value)
                    put("time", lesson.time); put("name", lesson.name); put("kind", lesson.kind)
                    put("teacher", lesson.teacher); put("room", lesson.room)
                })
            }
        }
    }

    fun groupsFor(faculty: String, course: Int): List<String> {
        val result = mutableListOf<String>()
        readableDatabase.rawQuery(
            "SELECT DISTINCT group_name FROM groups WHERE faculty=? AND course=? ORDER BY group_name",
            arrayOf(faculty, course.toString())
        ).use { cursor -> while (cursor.moveToNext()) result.add(cursor.getString(0)) }
        return result
    }

    fun lessonsFor(date: LocalDate, faculty: String, course: Int, group: String, subgroup: String): List<Lesson> {
        val anchor = LocalDate.of(2026, 9, 14)
        val monday = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val parity = Math.floorMod(ChronoUnit.WEEKS.between(anchor, monday), 2L).toInt()
        val result = mutableListOf<Lesson>()
        readableDatabase.rawQuery(
            """SELECT time,name,kind,teacher,room FROM lessons
               WHERE faculty=? AND course=? AND group_name=? AND subgroup=? AND week_parity=? AND weekday=?
               ORDER BY time""".trimIndent(),
            arrayOf(faculty, course.toString(), group, subgroup, parity.toString(), date.dayOfWeek.value.toString())
        ).use { cursor ->
            while (cursor.moveToNext()) result.add(Lesson(
                cursor.getString(0), cursor.getString(1), cursor.getString(2), cursor.getString(3), cursor.getString(4)
            ))
        }
        return result
    }
}
