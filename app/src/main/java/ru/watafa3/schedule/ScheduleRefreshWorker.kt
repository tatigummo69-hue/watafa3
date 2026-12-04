package ru.watafa3.schedule

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

class ScheduleRefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val catalogOk = suspendCancellableCoroutine<Boolean> { continuation ->
            ScheduleSync.syncCatalog(applicationContext) { if (continuation.isActive) continuation.resume(it) }
        }
        val scheduleOk = suspendCancellableCoroutine<Boolean> { continuation ->
            ScheduleSync.syncSelected(applicationContext) { if (continuation.isActive) continuation.resume(it) }
        }
        if (scheduleOk) {
            val manager = AppWidgetManager.getInstance(applicationContext)
            val ids = manager.getAppWidgetIds(ComponentName(applicationContext, ScheduleWidget::class.java))
            manager.notifyAppWidgetViewDataChanged(ids, R.id.lessons)
            ids.forEach { ScheduleWidget.updateOne(applicationContext, manager, it) }
        }
        return if (catalogOk || scheduleOk) Result.success() else Result.retry()
    }

    companion object {
        private const val UNIQUE_NAME = "pick_periodic_schedule_sync"
        fun schedule(context: Context) {
            val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
            val request = PeriodicWorkRequestBuilder<ScheduleRefreshWorker>(6, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_NAME, ExistingPeriodicWorkPolicy.UPDATE, request
            )
        }
    }
}
