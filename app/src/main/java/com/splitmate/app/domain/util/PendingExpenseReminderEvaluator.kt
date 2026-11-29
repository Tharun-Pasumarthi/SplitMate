package com.splitmate.app.domain.util

import com.splitmate.app.data.local.entity.ExpenseReminderStateEntity
import com.splitmate.app.data.local.entity.ExpenseWithDetails
import com.splitmate.app.domain.model.ExpenseType
import com.splitmate.app.domain.model.PaymentStatus
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

enum class ReminderDirection {
    COLLECT_FROM_OTHERS,
    I_SHOULD_REPAY
}

data class PendingExpenseDueItem(
    val expenseId: Long,
    val label: String,
    val description: String?,
    val expenseDateMillis: Long,
    val outstandingPaise: Long,
    val debtorNames: List<String>,
    val daysPending: Long,
    val lastNotifiedAt: Long?,
    val direction: ReminderDirection = ReminderDirection.COLLECT_FROM_OTHERS
)

/**
 * Evaluates which pending expenses require a periodic reminder notification.
 *
 * Covers both shared expenses where others owe the user and personal expenses where someone else
 * spent and the user needs to repay them, notifying every [intervalDays] (default 5 days) until settled.
 */
object PendingExpenseReminderEvaluator {

    const val DEFAULT_INTERVAL_DAYS = 5

    fun findAllPendingExpenses(
        expenses: List<ExpenseWithDetails>,
        statesByExpenseId: Map<Long, ExpenseReminderStateEntity>,
        todayDate: LocalDate = LocalDate.now()
    ): List<PendingExpenseDueItem> {
        return expenses.mapNotNull { details ->
            toPendingItemOrNull(
                details = details,
                state = statesByExpenseId[details.expense.id],
                todayDate = todayDate
            )
        }.sortedWith(
            compareByDescending<PendingExpenseDueItem> { it.daysPending }
                .thenByDescending { it.outstandingPaise }
        )
    }

    fun findDuePendingExpenses(
        expenses: List<ExpenseWithDetails>,
        statesByExpenseId: Map<Long, ExpenseReminderStateEntity>,
        todayDate: LocalDate = LocalDate.now(),
        intervalDays: Int = DEFAULT_INTERVAL_DAYS,
        ignoreInterval: Boolean = false,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): List<PendingExpenseDueItem> {
        val safeInterval = intervalDays.coerceAtLeast(1).toLong()
        return findAllPendingExpenses(expenses, statesByExpenseId, todayDate)
            .filter { item ->
                if (ignoreInterval) {
                    true
                } else {
                    val lastNotified = item.lastNotifiedAt
                    if (lastNotified == null) {
                        item.daysPending >= safeInterval
                    } else {
                        val lastNotifiedDate = Instant.ofEpochMilli(lastNotified)
                            .atZone(zoneId)
                            .toLocalDate()
                        ChronoUnit.DAYS.between(lastNotifiedDate, todayDate) >= safeInterval
                    }
                }
            }
    }

    private fun toPendingItemOrNull(
        details: ExpenseWithDetails,
        state: ExpenseReminderStateEntity?,
        todayDate: LocalDate
    ): PendingExpenseDueItem? {
        val expense = details.expense
        val expenseLocalDate = DateUtils.utcMillisToLocalDate(expense.date)
        val daysPending = ChronoUnit.DAYS.between(expenseLocalDate, todayDate).coerceAtLeast(0L)

        if (expense.expenseType == ExpenseType.PERSONAL) {
            if (!expense.personalPaidByOther) return null
            val remaining = expense.remainingRepaymentPaise
            val status = expense.repaymentStatus ?: PaymentStatus.PENDING
            if (remaining <= 0L || status == PaymentStatus.PAID) return null

            val lenderName = details.paidByPerson?.name?.takeIf { it.isNotBlank() } ?: "Friend"
            return PendingExpenseDueItem(
                expenseId = expense.id,
                label = expense.label,
                description = expense.description,
                expenseDateMillis = expense.date,
                outstandingPaise = remaining,
                debtorNames = listOf(lenderName),
                daysPending = daysPending,
                lastNotifiedAt = state?.lastNotifiedAt,
                direction = ReminderDirection.I_SHOULD_REPAY
            )
        }

        val unpaidDebtors = details.nonUserParticipants.filter {
            it.participant.remainingPaise > 0L && it.participant.paymentStatus != PaymentStatus.PAID
        }
        if (unpaidDebtors.isEmpty()) return null

        val outstandingPaise = unpaidDebtors.sumOf { it.participant.remainingPaise }
        if (outstandingPaise <= 0L) return null

        val debtorNames = unpaidDebtors.mapNotNull { it.person?.name?.takeIf { name -> name.isNotBlank() } }
            .distinct()
            .ifEmpty { listOf("Contact") }

        return PendingExpenseDueItem(
            expenseId = expense.id,
            label = expense.label,
            description = expense.description,
            expenseDateMillis = expense.date,
            outstandingPaise = outstandingPaise,
            debtorNames = debtorNames,
            daysPending = daysPending,
            lastNotifiedAt = state?.lastNotifiedAt,
            direction = ReminderDirection.COLLECT_FROM_OTHERS
        )
    }
}
