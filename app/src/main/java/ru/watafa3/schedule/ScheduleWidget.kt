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
        if (i.action == ACTION_TOGGLE || i.action == ACTION_WIDGET_TAP) {
            val prefs = c.getSharedPreferences("widget", Context.MODE_PRIVATE)
            if (i.action == ACTION_TOGGLE) {
                prefs.edit().putBoolean("tomorrow", !prefs.getBoolean("tomorrow", false)).apply()
            }
            val taps = prefs.getInt("easter_taps", 0) + 1
            val showEgg = taps >= 5
            prefs.edit().putInt("easter_taps", if (showEgg) 0 else taps)
                .putBoolean("show_easter_egg", showEgg).apply()
            if (showEgg) {
                val request = androidx.work.OneTimeWorkRequestBuilder<WidgetEasterEggResetWorker>()
                    .setInitialDelay(5, java.util.concurrent.TimeUnit.SECONDS)
                    .build()
                androidx.work.WorkManager.getInstance(c).enqueueUniqueWork(
                    "pick_easter_egg_reset", androidx.work.ExistingWorkPolicy.REPLACE, request
                )
            }
            val manager = AppWidgetManager.getInstance(c)
            val ids = manager.getAppWidgetIds(ComponentName(c, ScheduleWidget::class.java))
            manager.notifyAppWidgetViewDataChanged(ids, R.id.lessons)
            ids.forEach { update(c, manager, it) }
        }
    }

    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) {
        ids.forEach { update(c, m, it) }
    }

    override fun onAppWidgetOptionsChanged(c: Context, m: AppWidgetManager, id: Int, newOptions: android.os.Bundle) {
        update(c, m, id)
        m.notifyAppWidgetViewDataChanged(id, R.id.lessons)
    }

    private fun update(c: Context, m: AppWidgetManager, id: Int) {
        val prefs = c.getSharedPreferences("widget", Context.MODE_PRIVATE)
        val tomorrow = prefs.getBoolean("tomorrow", false)
        val showEgg = prefs.getBoolean("show_easter_egg", false)
        val date = LocalDate.now().plusDays(if (tomorrow) 1 else 0)
        val day = date.format(DateTimeFormatter.ofPattern("EEE, d MMM", Locale("ru")))
        val views = RemoteViews(c.packageName, R.layout.widget_layout)
        val options = m.getAppWidgetOptions(id)
        views.setViewVisibility(R.id.easter_egg, if (showEgg) android.view.View.VISIBLE else android.view.View.GONE)
        views.setViewVisibility(R.id.day, if (showEgg) android.view.View.GONE else android.view.View.VISIBLE)
        views.setViewVisibility(R.id.lessons, if (showEgg) android.view.View.GONE else android.view.View.VISIBLE)
        views.setViewVisibility(R.id.empty, if (showEgg) android.view.View.GONE else android.view.View.VISIBLE)
        views.setViewVisibility(R.id.toggle, if (showEgg) android.view.View.GONE else android.view.View.VISIBLE)
        views.setTextViewText(R.id.easter_egg, "ДАРИЙ\nГРЯЗНУЛЬКА")
        val minWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 110)
        val minHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 110)
        views.setViewVisibility(R.id.day, if (showEgg || minHeight < 120) android.view.View.GONE else android.view.View.VISIBLE)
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
        serviceIntent.putExtra("widget_min_width", minWidth)
        serviceIntent.putExtra("widget_min_height", minHeight)
        views.setRemoteAdapter(R.id.lessons, serviceIntent)
        views.setEmptyView(R.id.lessons, R.id.empty)
        views.setTextViewText(R.id.toggle, if (tomorrow) "← Сегодня" else "Завтра →")
        val style = selection.getString("widget_style", "Стекло")
        val background = when (style) {
            "Тёмный" -> R.drawable.widget_bg_dark
            "Светлый" -> R.drawable.widget_bg_light
            "Чёрный" -> R.drawable.widget_bg_black
            "Прозрачный" -> R.drawable.widget_bg_clear
            else -> R.drawable.widget_bg
        }
        views.setInt(R.id.widget_root, "setBackgroundResource", background)
        if (style == "Светлый") {
            views.setTextColor(R.id.day, 0xFF151519.toInt())
            views.setTextColor(R.id.toggle, 0xFF151519.toInt())
        } else {
            views.setTextColor(R.id.day, 0xFFFFFFFF.toInt())
            views.setTextColor(R.id.toggle, 0xFFFFFFFF.toInt())
        }
        val toggle = PendingIntent.getBroadcast(
            c, id,
            Intent(c, ScheduleWidget::class.java).setAction(ACTION_TOGGLE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.toggle, toggle)
        val tap = PendingIntent.getBroadcast(
            c, id + 2000,
            Intent(c, ScheduleWidget::class.java).setAction(ACTION_WIDGET_TAP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.widget_root, tap)
        views.setOnClickPendingIntent(R.id.day, tap)
        views.setOnClickPendingIntent(R.id.empty, tap)
        views.setPendingIntentTemplate(R.id.lessons, tap)
        m.updateAppWidget(id, views)
    }

    companion object {
        fun updateOne(c: Context, m: AppWidgetManager, id: Int) { ScheduleWidget().update(c, m, id) }
        const val ACTION_TOGGLE = "ru.watafa3.schedule.TOGGLE_DAY"
        const val ACTION_WIDGET_TAP = "ru.watafa3.schedule.WIDGET_TAP"
    }
}
