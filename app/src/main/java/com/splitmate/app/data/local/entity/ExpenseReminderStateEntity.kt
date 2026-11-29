package com.splitmate.app.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Tracks the last time a periodic reminder notification was shown for a pending expense.
 */
@Entity(
    tableName = "expense_reminder_state",
    foreignKeys = [
        ForeignKey(
            entity = ExpenseEntity::class,
            parentColumns = ["id"],
            childColumns = ["expenseId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["lastNotifiedAt"])
    ]
)
data class ExpenseReminderStateEntity(
    @PrimaryKey
    val expenseId: Long,
    val lastNotifiedAt: Long,
    val notifiedCount: Int = 1
)
