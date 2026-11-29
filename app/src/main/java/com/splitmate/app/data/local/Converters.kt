package com.splitmate.app.data.local

import androidx.room.TypeConverter
import com.splitmate.app.domain.model.ExpenseType
import com.splitmate.app.domain.model.PaymentMethod
import com.splitmate.app.domain.model.PaymentStatus
import com.splitmate.app.domain.model.ReminderType
import com.splitmate.app.domain.model.SplitMethod

class Converters {
    @TypeConverter
    fun fromExpenseType(value: ExpenseType): String = value.name

    @TypeConverter
    fun toExpenseType(value: String): ExpenseType = ExpenseType.valueOf(value)

    @TypeConverter
    fun fromSplitMethod(value: SplitMethod?): String? = value?.name

    @TypeConverter
    fun toSplitMethod(value: String?): SplitMethod? = value?.let { SplitMethod.valueOf(it) }

    @TypeConverter
    fun fromPaymentStatus(value: PaymentStatus): String = value.name

    @TypeConverter
    fun toPaymentStatus(value: String): PaymentStatus = PaymentStatus.valueOf(value)

    @TypeConverter
    fun fromPaymentMethod(value: PaymentMethod): String = value.name

    @TypeConverter
    fun toPaymentMethod(value: String): PaymentMethod = PaymentMethod.valueOf(value)

    @TypeConverter
    fun fromReminderType(value: ReminderType): String = value.name

    @TypeConverter
    fun toReminderType(value: String): ReminderType = ReminderType.valueOf(value)
}
