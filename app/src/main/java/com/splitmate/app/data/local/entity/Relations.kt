package com.splitmate.app.data.local.entity

import androidx.room.Embedded
import androidx.room.Relation
import com.splitmate.app.domain.model.ExpenseType
import com.splitmate.app.domain.model.PaymentStatus

data class ParticipantWithPerson(
    @Embedded val participant: ExpenseParticipantEntity,
    @Relation(
        parentColumn = "personId",
        entityColumn = "id"
    )
    val person: PersonEntity?
)

data class PaymentWithDetails(
    @Embedded val payment: PaymentEntity,
    @Relation(
        parentColumn = "personId",
        entityColumn = "id"
    )
    val person: PersonEntity?,
    @Relation(
        parentColumn = "expenseId",
        entityColumn = "id"
    )
    val expense: ExpenseEntity?
)

data class ReminderWithPerson(
    @Embedded val reminder: ReminderEntity,
    @Relation(
        parentColumn = "personId",
        entityColumn = "id"
    )
    val person: PersonEntity?
)

data class ExpenseWithDetails(
    @Embedded val expense: ExpenseEntity,
    @Relation(
        entity = ExpenseParticipantEntity::class,
        parentColumn = "id",
        entityColumn = "expenseId"
    )
    val participants: List<ParticipantWithPerson>,
    @Relation(
        entity = PaymentEntity::class,
        parentColumn = "id",
        entityColumn = "expenseId"
    )
    val payments: List<PaymentWithDetails>,
    @Relation(
        entity = ReminderEntity::class,
        parentColumn = "id",
        entityColumn = "expenseId"
    )
    val reminders: List<ReminderWithPerson>,
    @Relation(
        parentColumn = "paidByPersonId",
        entityColumn = "id"
    )
    val paidByPerson: PersonEntity? = null
) {
    val nonUserParticipants: List<ParticipantWithPerson>
        get() = participants.filter { !it.participant.isUser }

    val totalOwedPaise: Long
        get() = nonUserParticipants.sumOf { it.participant.shareAmountPaise }

    val totalPaidPaise: Long
        get() = nonUserParticipants.sumOf { it.participant.paidAmountPaise }

    val totalRemainingPaise: Long
        get() = nonUserParticipants.sumOf { it.participant.remainingPaise }

    val overallPaymentStatus: PaymentStatus?
        get() {
            if (expense.expenseType == ExpenseType.PERSONAL) {
                return if (expense.personalPaidByOther) {
                    expense.repaymentStatus ?: PaymentStatus.PENDING
                } else {
                    null
                }
            }
            val debtors = nonUserParticipants
            if (debtors.isEmpty()) return null
            return when {
                debtors.all { it.participant.paymentStatus == PaymentStatus.PAID } -> PaymentStatus.PAID
                debtors.all { it.participant.paymentStatus == PaymentStatus.PENDING } -> PaymentStatus.PENDING
                else -> PaymentStatus.PARTIALLY_PAID
            }
        }
}
