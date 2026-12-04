package ru.watafa3.schedule

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

class ScheduleWidget : AppWidgetProvider() {
    override fun onReceive(c: Context, i: Intent) {
        super.onReceive(c, i)
        if (i.action == ACTION_TOGGLE) {
            val prefs = c.getSharedPreferences("widget", Context.MODE_PRIVATE)
            prefs.edit().putBoolean("tomorrow", !prefs.getBoolean("tomorrow", false)).apply()
            val manager = AppWidgetManager.getInstance(c)
            val ids = manager.getAppWidgetIds(ComponentName(c, ScheduleWidget::class.java))
            manager.notifyAppWidgetViewDataChanged(ids, R.id.lessons)
            ids.forEach { update(c, manager, it) }
        }
    }

    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) {
        ids.forEach { update(c, m, it) }
    }

    private fun update(c: Context, m: AppWidgetManager, id: Int) {
        val tomorrow = c.getSharedPreferences("widget", Context.MODE_PRIVATE)
            .getBoolean("tomorrow", false)
        val date = LocalDate.now().plusDays(if (tomorrow) 1 else 0)
        val day = date.format(DateTimeFormatter.ofPattern("EEE, d MMM", Locale("ru")))
        val views = RemoteViews(c.packageName, R.layout.widget_layout)
        views.setTextViewText(
            R.id.day,
            (if (tomorrow) "ЗАВТРА · " else "СЕГОДНЯ · ") + day.uppercase(Locale("ru"))
        )
        val selection = c.getSharedPreferences("pick_settings", Context.MODE_PRIVATE)
        val faculty = selection.getString("faculty", "ИВТФ") ?: "ИВТФ"
        val course = selection.getString("course", "1")?.toIntOrNull() ?: 1
        val group = selection.getString("group", "1-46") ?: "1-46"
        val subgroup = selection.getString("subgroup", "X") ?: "X"
        val database = ScheduleDatabase(c)
        val hasData = database.hasLessonsForGroup(faculty, course, group, subgroup)
        val hasToday = database.lessonsFor(date, faculty, course, group, subgroup).isNotEmpty()
        views.setTextViewText(
            R.id.empty,
            if (!hasData) "Нет сохранённого расписания. Открой Pick с интернетом для синхронизации."
            else if (!hasToday) "Пар нет" else ""
        )
        val serviceIntent = Intent(c, WidgetLessonsService::class.java).apply {
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            data = android.net.Uri.parse(toUri(Intent.URI_INTENT_SCHEME))
        }
        views.setRemoteAdapter(R.id.lessons, serviceIntent)
        views.setEmptyView(R.id.lessons, R.id.empty)
        views.setTextViewText(R.id.toggle, if (tomorrow) "← Сегодня" else "Завтра →")
        val toggle = PendingIntent.getBroadcast(
            c, id,
            Intent(c, ScheduleWidget::class.java).setAction(ACTION_TOGGLE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.toggle, toggle)
        val open = PendingIntent.getActivity(
            c, id + 1000, Intent(c, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.widget_root, open)
        m.updateAppWidget(id, views)
    }

    companion object {
        fun updateOne(c: Context, m: AppWidgetManager, id: Int) { ScheduleWidget().update(c, m, id) }
        const val ACTION_TOGGLE = "ru.watafa3.schedule.TOGGLE_DAY"
    }
}
