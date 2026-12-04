package ru.watafa3.schedule

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import java.time.LocalDate

class WidgetLessonsService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory =
        WidgetLessonsFactory(applicationContext)
}

class WidgetLessonsFactory(private val context: Context) : RemoteViewsService.RemoteViewsFactory {
    private var lessons: List<Lesson> = emptyList()

    override fun onCreate() = load()
    override fun onDataSetChanged() = load()
    override fun onDestroy() { lessons = emptyList() }
    override fun getCount() = lessons.size

    override fun getViewAt(position: Int): RemoteViews? {
        if (position !in lessons.indices) return null
        val lesson = lessons[position]
        return RemoteViews(context.packageName, R.layout.widget_lesson_item).apply {
            setTextViewText(R.id.lesson_time, lesson.time)
            setTextViewText(R.id.lesson_room, "ауд. ${lesson.room}")
            setTextViewText(R.id.lesson_name, lesson.name)
            val kind = when (lesson.kind.lowercase()) {
                "лек." -> "ЛЕКЦИЯ"
                "сем." -> "СЕМИНАР"
                "лаб." -> "ЛАБОРАТОРНАЯ"
                else -> lesson.kind.uppercase()
            }
            setTextViewText(R.id.lesson_kind, kind)
            setTextViewText(R.id.lesson_teacher, lesson.teacher)
        }
    }

    override fun getLoadingView(): RemoteViews? = null
    override fun getViewTypeCount() = 1
    override fun getItemId(position: Int) = position.toLong()
    override fun hasStableIds() = true

    private fun load() {
        val tomorrow = context.getSharedPreferences("widget", Context.MODE_PRIVATE)
            .getBoolean("tomorrow", false)
        val date = LocalDate.now().plusDays(if (tomorrow) 1 else 0)
        lessons = Lessons.forDate(date)
    }
}
