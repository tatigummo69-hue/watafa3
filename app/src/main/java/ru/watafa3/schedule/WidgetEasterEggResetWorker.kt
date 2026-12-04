package ru.watafa3.schedule

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

class WidgetEasterEggResetWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val prefs = applicationContext.getSharedPreferences("widget", Context.MODE_PRIVATE)
        prefs.edit().putBoolean("show_easter_egg", false).apply()
        val manager = AppWidgetManager.getInstance(applicationContext)
        val ids = manager.getAppWidgetIds(ComponentName(applicationContext, ScheduleWidget::class.java))
        ids.forEach { ScheduleWidget.updateOne(applicationContext, manager, it) }
        manager.notifyAppWidgetViewDataChanged(ids, R.id.lessons)
        return Result.success()
    }
}
