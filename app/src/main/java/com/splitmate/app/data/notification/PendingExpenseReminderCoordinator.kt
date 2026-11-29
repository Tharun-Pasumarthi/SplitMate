package com.splitmate.app.data.notification

import android.content.Context
import com.splitmate.app.data.local.SplitMateDao
import com.splitmate.app.data.local.entity.ExpenseReminderStateEntity
import com.splitmate.app.data.preferences.UserPreferencesRepository
import com.splitmate.app.domain.util.PendingExpenseReminderEvaluator
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

sealed interface ReminderCheckResult {
    data object Disabled : ReminderCheckResult
    data object PermissionMissing : ReminderCheckResult
    data object NoneDue : ReminderCheckResult
    data class Notified(val count: Int) : ReminderCheckResult
}

@Singleton
class PendingExpenseReminderCoordinator @Inject constructor(
    private val dao: SplitMateDao,
    private val preferencesRepository: UserPreferencesRepository,
    @ApplicationContext private val context: Context
) {

    suspend fun checkAndNotifyDueExpenses(
        forceNotifyAllPending: Boolean = false,
        nowMillis: Long = System.currentTimeMillis(),
        todayDate: LocalDate = LocalDate.now(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): ReminderCheckResult {
        val prefs = preferencesRepository.userPreferences.first()
        if (!forceNotifyAllPending && !prefs.pendingRemindersEnabled) {
            return ReminderCheckResult.Disabled
        }

        if (!PendingExpenseNotificationHelper.hasNotificationPermission(context)) {
            return ReminderCheckResult.PermissionMissing
        }

        val expenses = dao.getAllExpensesWithDetailsOnce()
        val states = dao.getAllExpenseReminderStatesOnce().associateBy { it.expenseId }

        val dueItems = PendingExpenseReminderEvaluator.findDuePendingExpenses(
            expenses = expenses,
            statesByExpenseId = states,
            todayDate = todayDate,
            intervalDays = prefs.pendingReminderIntervalDays,
            ignoreInterval = forceNotifyAllPending,
            zoneId = zoneId
        )

        if (dueItems.isEmpty()) {
            return ReminderCheckResult.NoneDue
        }

        val postedCount = PendingExpenseNotificationHelper.showPendingExpenseNotifications(
            context = context,
            items = dueItems,
            currencySymbol = prefs.currencySymbol
        )
        if (postedCount <= 0) {
            return ReminderCheckResult.PermissionMissing
        }

        // Manual "Send Pending Reminder Now" checks test delivery immediately without
        // resetting the automatic 5-day interval timer for unpaid expenses.
        if (!forceNotifyAllPending) {
            val updatedStates = dueItems.map { item ->
                val previousCount = states[item.expenseId]?.notifiedCount ?: 0
                ExpenseReminderStateEntity(
                    expenseId = item.expenseId,
                    lastNotifiedAt = nowMillis,
                    notifiedCount = previousCount + 1
                )
            }
            dao.upsertExpenseReminderStates(updatedStates)
        }

        return ReminderCheckResult.Notified(postedCount)
    }
}
