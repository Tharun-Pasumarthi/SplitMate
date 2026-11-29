package com.splitmate.app.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.splitmate.app.domain.model.ExpenseType
import com.splitmate.app.domain.model.PaymentStatus
import com.splitmate.app.domain.model.SplitMethod

@Entity(
    tableName = "expenses",
    foreignKeys = [
        ForeignKey(
            entity = PersonEntity::class,
            parentColumns = ["id"],
            childColumns = ["paidByPersonId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index(value = ["date"]),
        Index(value = ["expenseType"]),
        Index(value = ["paidByPersonId"])
    ]
)
data class ExpenseEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val label: String,
    val description: String? = null,
    val date: Long,
    val totalAmountPaise: Long,
    val expenseType: ExpenseType,
    val splitMethod: SplitMethod? = null,
    val personalPaidByOther: Boolean = false,
    val paidByPersonId: Long? = null,
    val repaidAmountPaise: Long = 0L,
    val repaymentStatus: PaymentStatus? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    val remainingRepaymentPaise: Long
        get() = if (expenseType == ExpenseType.PERSONAL && personalPaidByOther) {
            (totalAmountPaise - repaidAmountPaise).coerceAtLeast(0L)
        } else {
            0L
        }
}
