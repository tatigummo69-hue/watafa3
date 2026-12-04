package ru.watafa3.schedule

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import java.time.LocalDate

class WidgetLessonsService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory =
        WidgetLessonsFactory(
            applicationContext,
            intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        )
}

class WidgetLessonsFactory(
    private val context: Context,
    private val widgetId: Int
) : RemoteViewsService.RemoteViewsFactory {
    private var lessons: List<Lesson> = emptyList()

    override fun onCreate() = load()
    override fun onDataSetChanged() = load()
    override fun onDestroy() { lessons = emptyList() }
    override fun getCount() = lessons.size

    override fun getViewAt(position: Int): RemoteViews? {
        if (position !in lessons.indices) return null
        val lesson = lessons[position]
        return RemoteViews(context.packageName, R.layout.widget_lesson_item).apply {
            val tap = PendingIntent.getBroadcast(
                context, widgetId * 100 + position,
                Intent(context, ScheduleWidget::class.java).setAction(ScheduleWidget.ACTION_WIDGET_TAP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            setOnClickPendingIntent(R.id.lesson_card_root, tap)
            val settings = context.getSharedPreferences("pick_settings", Context.MODE_PRIVATE)
            setViewVisibility(R.id.lesson_time, if (settings.getBoolean("show_time", true)) android.view.View.VISIBLE else android.view.View.GONE)
            setTextViewText(R.id.lesson_time, lesson.time)
            setViewVisibility(R.id.lesson_room, if (settings.getBoolean("show_room", true)) android.view.View.VISIBLE else android.view.View.GONE)
            setTextViewText(R.id.lesson_room, "ауд. ${lesson.room}")
            setTextViewText(R.id.lesson_name, lesson.name)
            val kind = when (lesson.kind.lowercase()) {
                "лек." -> "ЛЕКЦИЯ"
                "сем." -> "СЕМИНАР"
                "лаб." -> "ЛАБОРАТОРНАЯ"
                else -> lesson.kind.uppercase()
            }
            val options = AppWidgetManager.getInstance(context).getAppWidgetOptions(widgetId)
            val minWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 110)
            val minHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 110)
            setViewVisibility(R.id.lesson_kind, if (settings.getBoolean("show_kind", true) && minWidth >= 135) android.view.View.VISIBLE else android.view.View.GONE)
            setTextViewText(R.id.lesson_kind, kind)
            setViewVisibility(R.id.lesson_teacher, if (settings.getBoolean("show_teacher", true) && minWidth >= 175 && minHeight >= 145) android.view.View.VISIBLE else android.view.View.GONE)
            setTextViewText(R.id.lesson_teacher, lesson.teacher)
            when (settings.getString("widget_style", "Стекло")) {
                "Тёмный" -> setInt(R.id.lesson_card_root, "setBackgroundColor", 0xFF202024.toInt())
                "Светлый" -> { setInt(R.id.lesson_card_root, "setBackgroundColor", 0xFFE6E6E9.toInt()); setTextColor(R.id.lesson_time, 0xFF111114.toInt()); setTextColor(R.id.lesson_room, 0xFF111114.toInt()); setTextColor(R.id.lesson_name, 0xFF111114.toInt()); setTextColor(R.id.lesson_kind, 0xFF111114.toInt()); setTextColor(R.id.lesson_teacher, 0xFF44444A.toInt()) }
                "Чёрный" -> setInt(R.id.lesson_card_root, "setBackgroundColor", 0xFF000000.toInt())
                "Прозрачный" -> setInt(R.id.lesson_card_root, "setBackgroundColor", 0x00000000.toInt())
                else -> Unit
            }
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
        val settings = context.getSharedPreferences("pick_settings", Context.MODE_PRIVATE)
        val faculty = settings.getString("faculty", "ИВТФ") ?: "ИВТФ"
        val course = settings.getString("course", "1")?.toIntOrNull() ?: 1
        val group = settings.getString("group", "1-46") ?: "1-46"
        val subgroup = settings.getString("subgroup", "X") ?: "X"
        lessons = ScheduleDatabase(context).lessonsFor(date, faculty, course, group, subgroup)
    }
}
