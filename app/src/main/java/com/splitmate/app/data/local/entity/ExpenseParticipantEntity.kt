package com.splitmate.app.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.splitmate.app.domain.model.PaymentStatus

@Entity(
    tableName = "expense_participants",
    foreignKeys = [
        ForeignKey(
            entity = ExpenseEntity::class,
            parentColumns = ["id"],
            childColumns = ["expenseId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = PersonEntity::class,
            parentColumns = ["id"],
            childColumns = ["personId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index(value = ["expenseId"]),
        Index(value = ["personId"]),
        Index(value = ["expenseId", "personId"], unique = true)
    ]
)
data class ExpenseParticipantEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val expenseId: Long,
    val personId: Long?,
    val shareAmountPaise: Long,
    val paidAmountPaise: Long = 0L,
    val isUser: Boolean,
    val paymentStatus: PaymentStatus
) {
    val remainingPaise: Long
        get() = (shareAmountPaise - paidAmountPaise).coerceAtLeast(0L)
}
