package com.splitmate.app.data.export

import com.splitmate.app.data.local.entity.ExpenseEntity
import com.splitmate.app.data.local.entity.ExpenseParticipantEntity
import com.splitmate.app.data.local.entity.ExpenseWithDetails
import com.splitmate.app.data.local.entity.ParticipantWithPerson
import com.splitmate.app.data.local.entity.PaymentEntity
import com.splitmate.app.data.local.entity.PersonEntity
import com.splitmate.app.data.repository.ExportSnapshot
import com.splitmate.app.domain.model.ExpenseType
import com.splitmate.app.domain.model.PaymentMethod
import com.splitmate.app.domain.model.PaymentStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class CsvDataManagerTest {

    @Test
    fun exportAndParseCsv_roundTripsQuotedTextAndAmounts() {
        val rahul = PersonEntity(id = 1L, name = "Rahul, Sharma", phoneNumber = "+91 9876543210", upiId = "rahul@upi")
        val expense = ExpenseEntity(
            id = 10L,
            label = "Movie \"IMAX\"",
            description = "Evening show, snacks",
            date = 1732752000000L,
            totalAmountPaise = 25000L,
            expenseType = ExpenseType.PAID_FOR_SOMEONE
        )
        val participant = ExpenseParticipantEntity(
            id = 20L,
            expenseId = 10L,
            personId = 1L,
            shareAmountPaise = 25000L,
            paidAmountPaise = 10000L,
            isUser = false,
            paymentStatus = PaymentStatus.PARTIALLY_PAID
        )
        val payment = PaymentEntity(
            id = 30L,
            expenseId = 10L,
            personId = 1L,
            amountPaise = 10000L,
            paymentDate = 1732752000000L,
            paymentMethod = PaymentMethod.UPI,
            notes = "GPay transfer"
        )

        val csv = CsvDataManager.exportToCsv(
            ExportSnapshot(
                people = listOf(rahul),
                expenses = listOf(
                    ExpenseWithDetails(
                        expense = expense,
                        participants = listOf(ParticipantWithPerson(participant, rahul)),
                        payments = emptyList(),
                        reminders = emptyList()
                    )
                ),
                payments = listOf(payment)
            )
        )

        val parsed = CsvDataManager.parseCsv(csv)
        assertEquals(1, parsed.people.size)
        assertEquals("Rahul, Sharma", parsed.people[0].name)
        assertEquals(1, parsed.expenses.size)
        assertEquals("Movie \"IMAX\"", parsed.expenses[0].label)
        assertEquals("Evening show, snacks", parsed.expenses[0].description)
        assertEquals(25000L, parsed.expenses[0].totalAmountPaise)
        assertEquals(1, parsed.participants.size)
        assertEquals(10000L, parsed.participants[0].paidAmountPaise)
        assertEquals(1, parsed.payments.size)
        assertEquals(PaymentMethod.UPI, parsed.payments[0].paymentMethod)
    }
}
