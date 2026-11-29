package com.splitmate.app.data.notification

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

class PendingExpenseReminderWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface WorkerEntryPoint {
        fun coordinator(): PendingExpenseReminderCoordinator
    }

    override suspend fun doWork(): Result {
        val coordinator = EntryPointAccessors.fromApplication(
            applicationContext,
            WorkerEntryPoint::class.java
        ).coordinator()

        return runCatching {
            coordinator.checkAndNotifyDueExpenses(forceNotifyAllPending = false)
            Result.success()
        }.getOrElse {
            Result.retry()
        }
    }
}

/**
 * Schedules a daily WorkManager check that notifies per pending expense every N days (default 5).
 */
@Singleton
class PendingExpenseReminderScheduler @Inject constructor(
    @ApplicationContext private val context: Context
) {
    companion object {
        const val UNIQUE_WORK_NAME = "splitmate_pending_expense_5day_reminder"
    }

    fun syncSchedule(enabled: Boolean) {
        val workManager = runCatching { WorkManager.getInstance(context) }.getOrNull() ?: return
        if (enabled) {
            // Run daily so each pending expense is notified accurately on its own 5-day cycle.
            val request = PeriodicWorkRequestBuilder<PendingExpenseReminderWorker>(
                1,
                TimeUnit.DAYS
            ).build()
            workManager.enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        } else {
            workManager.cancelUniqueWork(UNIQUE_WORK_NAME)
        }
    }
}
