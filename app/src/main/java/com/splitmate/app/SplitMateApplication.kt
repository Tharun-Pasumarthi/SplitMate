package com.splitmate.app

import android.app.Application
import com.splitmate.app.data.notification.PendingExpenseNotificationHelper
import com.splitmate.app.data.notification.PendingExpenseReminderScheduler
import com.splitmate.app.data.preferences.UserPreferencesRepository
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class SplitMateApplication : Application() {

    @Inject
    lateinit var preferencesRepository: UserPreferencesRepository

    @Inject
    lateinit var reminderScheduler: PendingExpenseReminderScheduler

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        PendingExpenseNotificationHelper.ensureNotificationChannel(this)
        appScope.launch {
            val prefs = preferencesRepository.userPreferences.first()
            reminderScheduler.syncSchedule(prefs.pendingRemindersEnabled)
        }
    }
}
