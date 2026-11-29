package com.splitmate.app.domain.util

import com.splitmate.app.data.local.entity.ExpenseEntity
import com.splitmate.app.data.local.entity.ExpenseParticipantEntity
import com.splitmate.app.data.local.entity.ExpenseReminderStateEntity
import com.splitmate.app.data.local.entity.ExpenseWithDetails
import com.splitmate.app.data.local.entity.ParticipantWithPerson
import com.splitmate.app.data.local.entity.PersonEntity
import com.splitmate.app.domain.model.ExpenseType
import com.splitmate.app.domain.model.PaymentStatus
import com.splitmate.app.domain.model.SplitMethod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class PendingExpenseReminderEvaluatorTest {

    private val today = LocalDate.of(2026, 11, 28)
    private val zone = ZoneOffset.UTC

    @Test
    fun ignoresPersonalAndFullyPaidExpenses() {
        val personal = makeExpense(id = 1L, label = "Coffee", daysAgo = 7, type = ExpenseType.PERSONAL, participants = emptyList())
        val settled = makeExpense(
            id = 2L,
            label = "Cab",
            daysAgo = 10,
            type = ExpenseType.PAID_FOR_SOMEONE,
            participants = listOf(participant(expenseId = 2L, personId = 1L, name = "Rahul", share = 50000L, paid = 50000L, status = PaymentStatus.PAID))
        )

        val allPending = PendingExpenseReminderEvaluator.findAllPendingExpenses(listOf(personal, settled), emptyMap(), today)
        val due = PendingExpenseReminderEvaluator.findDuePendingExpenses(listOf(personal, settled), emptyMap(), today, 5, false, zone)

        assertTrue(allPending.isEmpty())
        assertTrue(due.isEmpty())
    }

    @Test
    fun triggersFirstReminderAfter5DaysAndRepeatsEvery5DaysUntilPaid() {
        val expense5DaysOld = makeExpense(
            id = 10L,
            label = "Dinner",
            daysAgo = 5,
            type = ExpenseType.SPLIT,
            participants = listOf(
                participant(expenseId = 10L, personId = 1L, name = "Rahul", share = 50000L, paid = 20000L, status = PaymentStatus.PARTIALLY_PAID),
                participant(expenseId = 10L, personId = 2L, name = "Amit", share = 50000L, paid = 0L, status = PaymentStatus.PENDING)
            )
        )
        val expense3DaysOld = makeExpense(
            id = 11L,
            label = "Snacks",
            daysAgo = 3,
            type = ExpenseType.PAID_FOR_SOMEONE,
            participants = listOf(
                participant(expenseId = 11L, personId = 1L, name = "Rahul", share = 15000L, paid = 0L, status = PaymentStatus.PENDING)
            )
        )

        // Day 5: Dinner (5 days old) is due; Snacks (3 days old) is not yet due automatically
        val dueInitially = PendingExpenseReminderEvaluator.findDuePendingExpenses(
            expenses = listOf(expense5DaysOld, expense3DaysOld),
            statesByExpenseId = emptyMap(),
            todayDate = today,
            intervalDays = 5,
            ignoreInterval = false,
            zoneId = zone
        )
        assertEquals(listOf(10L), dueInitially.map { it.expenseId })
        assertEquals(80000L, dueInitially.first().outstandingPaise)
        assertEquals(listOf("Rahul", "Amit"), dueInitially.first().debtorNames)

        // Manual check with ignoreInterval = true returns every pending expense immediately
        val manualAll = PendingExpenseReminderEvaluator.findDuePendingExpenses(
            expenses = listOf(expense5DaysOld, expense3DaysOld),
            statesByExpenseId = emptyMap(),
            todayDate = today,
            intervalDays = 5,
            ignoreInterval = true,
            zoneId = zone
        )
        assertEquals(listOf(10L, 11L), manualAll.map { it.expenseId })

        // Suppose Dinner was notified today (Day 5). On Day 9 (4 days later), it is NOT due yet.
        val notifiedTodayMillis = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val states = mapOf(10L to ExpenseReminderStateEntity(expenseId = 10L, lastNotifiedAt = notifiedTodayMillis, notifiedCount = 1))
        val day9Check = PendingExpenseReminderEvaluator.findDuePendingExpenses(
            expenses = listOf(expense5DaysOld),
            statesByExpenseId = states,
            todayDate = today.plusDays(4),
            intervalDays = 5,
            ignoreInterval = false,
            zoneId = zone
        )
        assertTrue(day9Check.isEmpty())

        // On Day 10 (5 days after last notification), Dinner IS due again.
        val day10Check = PendingExpenseReminderEvaluator.findDuePendingExpenses(
            expenses = listOf(expense5DaysOld),
            statesByExpenseId = states,
            todayDate = today.plusDays(5),
            intervalDays = 5,
            ignoreInterval = false,
            zoneId = zone
        )
        assertEquals(listOf(10L), day10Check.map { it.expenseId })
    }

    @Test
    fun notifiesEvery5DaysForPersonalPaidByOtherUntilRepaid() {
        val personalOwn = makeExpense(
            id = 20L,
            label = "Groceries",
            daysAgo = 7,
            type = ExpenseType.PERSONAL,
            participants = emptyList()
        )
        val personalBorrowedUnpaid = ExpenseWithDetails(
            expense = ExpenseEntity(
                id = 21L,
                label = "Pharmacy",
                date = DateUtils.localDateToUtcMillis(today.minusDays(6)),
                totalAmountPaise = 40000L,
                expenseType = ExpenseType.PERSONAL,
                personalPaidByOther = true,
                paidByPersonId = 3L,
                repaidAmountPaise = 15000L,
                repaymentStatus = PaymentStatus.PARTIALLY_PAID
            ),
            participants = emptyList(),
            payments = emptyList(),
            reminders = emptyList(),
            paidByPerson = PersonEntity(id = 3L, name = "Vikram", phoneNumber = "9876543210")
        )
        val personalBorrowedSettled = ExpenseWithDetails(
            expense = ExpenseEntity(
                id = 22L,
                label = "Fuel",
                date = DateUtils.localDateToUtcMillis(today.minusDays(8)),
                totalAmountPaise = 50000L,
                expenseType = ExpenseType.PERSONAL,
                personalPaidByOther = true,
                paidByPersonId = 3L,
                repaidAmountPaise = 50000L,
                repaymentStatus = PaymentStatus.PAID
            ),
            participants = emptyList(),
            payments = emptyList(),
            reminders = emptyList(),
            paidByPerson = PersonEntity(id = 3L, name = "Vikram", phoneNumber = "9876543210")
        )

        val due = PendingExpenseReminderEvaluator.findDuePendingExpenses(
            expenses = listOf(personalOwn, personalBorrowedUnpaid, personalBorrowedSettled),
            statesByExpenseId = emptyMap(),
            todayDate = today,
            intervalDays = 5,
            ignoreInterval = false,
            zoneId = zone
        )

        assertEquals(1, due.size)
        assertEquals(21L, due[0].expenseId)
        assertEquals(ReminderDirection.I_SHOULD_REPAY, due[0].direction)
        assertEquals(25000L, due[0].outstandingPaise)
        assertEquals(listOf("Vikram"), due[0].debtorNames)
    }

    private fun makeExpense(
        id: Long,
        label: String,
        daysAgo: Long,
        type: ExpenseType,
        participants: List<ParticipantWithPerson>
    ): ExpenseWithDetails {
        val dateMillis = DateUtils.localDateToUtcMillis(today.minusDays(daysAgo))
        return ExpenseWithDetails(
            expense = ExpenseEntity(
                id = id,
                label = label,
                date = dateMillis,
                totalAmountPaise = 100000L,
                expenseType = type,
                splitMethod = if (type == ExpenseType.SPLIT) SplitMethod.EQUAL else null
            ),
            participants = participants,
            payments = emptyList(),
            reminders = emptyList()
        )
    }

    private fun participant(
        expenseId: Long,
        personId: Long,
        name: String,
        share: Long,
        paid: Long,
        status: PaymentStatus
    ): ParticipantWithPerson {
        return ParticipantWithPerson(
            participant = ExpenseParticipantEntity(
                id = personId,
                expenseId = expenseId,
                personId = personId,
                shareAmountPaise = share,
                paidAmountPaise = paid,
                isUser = false,
                paymentStatus = status
            ),
            person = PersonEntity(id = personId, name = name, phoneNumber = "9876543210")
        )
    }
}
