package com.splitmate.app.domain.util

import com.splitmate.app.domain.model.ExpenseType
import com.splitmate.app.domain.model.PaymentStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MoneyCalculatorTest {

    @Test
    fun parseRupeesToPaise_validAndInvalidInputs() {
        assertEquals(150000L, MoneyCalculator.parseRupeesToPaise("1500"))
        assertEquals(150050L, MoneyCalculator.parseRupeesToPaise("1,500.5"))
        assertEquals(123456L, MoneyCalculator.parseRupeesToPaise("₹1,234.56"))
        assertEquals(5L, MoneyCalculator.parseRupeesToPaise("0.05"))
        assertNull(MoneyCalculator.parseRupeesToPaise("-100"))
        assertNull(MoneyCalculator.parseRupeesToPaise("12.345"))
        assertNull(MoneyCalculator.parseRupeesToPaise("abc"))
        assertNull(MoneyCalculator.parseRupeesToPaise(""))
    }

    @Test
    fun formatRupees_indianGroupingAndDecimals() {
        assertEquals("₹1,500", MoneyCalculator.formatRupees(150000L))
        assertEquals("₹1,25,000", MoneyCalculator.formatRupees(12500000L))
        assertEquals("₹250.50", MoneyCalculator.formatRupees(25050L))
        assertEquals("250.00", MoneyCalculator.formatUpiAmount(25000L))
    }

    @Test
    fun calculateEqualSplit_exactDivision() {
        val shares = MoneyCalculator.calculateEqualSplit(totalPaise = 120000L, participantCount = 4)
        assertEquals(listOf(30000L, 30000L, 30000L, 30000L), shares)
        assertEquals(120000L, shares.sum())
    }

    @Test
    fun calculateEqualSplit_distributesRemainderDeterministically() {
        val shares = MoneyCalculator.calculateEqualSplit(totalPaise = 10000L, participantCount = 3)
        assertEquals(listOf(3334L, 3333L, 3333L), shares)
        assertEquals(10000L, shares.sum())

        val tinyShares = MoneyCalculator.calculateEqualSplit(totalPaise = 5L, participantCount = 3)
        assertEquals(listOf(2L, 2L, 1L), tinyShares)
        assertEquals(5L, tinyShares.sum())
    }

    @Test
    fun validateCustomSplit_checksSumNegativesAndEmptiness() {
        assertEquals(
            SplitValidationResult.Valid,
            MoneyCalculator.validateCustomSplit(120000L, listOf(40000L, 50000L, 30000L))
        )

        val mismatch = MoneyCalculator.validateCustomSplit(120000L, listOf(40000L, 50000L))
        assertTrue(mismatch is SplitValidationResult.Mismatch)
        assertEquals(30000L, (mismatch as SplitValidationResult.Mismatch).differencePaise)

        assertEquals(
            SplitValidationResult.NegativeAmount,
            MoneyCalculator.validateCustomSplit(10000L, listOf(12000L, -2000L))
        )
        assertEquals(
            SplitValidationResult.EmptyParticipants,
            MoneyCalculator.validateCustomSplit(10000L, emptyList())
        )
        assertEquals(
            SplitValidationResult.ZeroTotal,
            MoneyCalculator.validateCustomSplit(0L, listOf(0L))
        )
    }

    @Test
    fun paymentStatusAndRemainingBalance() {
        assertEquals(25000L, MoneyCalculator.calculateRemainingPaise(25000L, 0L))
        assertEquals(PaymentStatus.PENDING, MoneyCalculator.determinePaymentStatus(25000L, 0L))

        assertEquals(15000L, MoneyCalculator.calculateRemainingPaise(25000L, 10000L))
        assertEquals(PaymentStatus.PARTIALLY_PAID, MoneyCalculator.determinePaymentStatus(25000L, 10000L))

        assertEquals(0L, MoneyCalculator.calculateRemainingPaise(25000L, 25000L))
        assertEquals(PaymentStatus.PAID, MoneyCalculator.determinePaymentStatus(25000L, 25000L))
    }

    @Test
    fun computeDashboardSummary_combinesPersonalSplitAndPaidForSomeoneAccurately() {
        val inputs = listOf(
            // Personal: ₹1,500
            ExpenseSummaryInput(
                expenseType = ExpenseType.PERSONAL,
                totalAmountPaise = 150000L,
                participants = emptyList()
            ),
            // Split: ₹1,200 among 4 (user ₹300, 3 friends ₹300 each, 1 friend paid ₹300)
            ExpenseSummaryInput(
                expenseType = ExpenseType.SPLIT,
                totalAmountPaise = 120000L,
                participants = listOf(
                    ParticipantSummaryInput(isUser = true, shareAmountPaise = 30000L, paidAmountPaise = 30000L, paymentStatus = PaymentStatus.PAID),
                    ParticipantSummaryInput(isUser = false, shareAmountPaise = 30000L, paidAmountPaise = 30000L, paymentStatus = PaymentStatus.PAID),
                    ParticipantSummaryInput(isUser = false, shareAmountPaise = 30000L, paidAmountPaise = 0L, paymentStatus = PaymentStatus.PENDING),
                    ParticipantSummaryInput(isUser = false, shareAmountPaise = 30000L, paidAmountPaise = 0L, paymentStatus = PaymentStatus.PENDING)
                )
            ),
            // Paid for someone: ₹250 for Rahul, Rahul paid ₹100
            ExpenseSummaryInput(
                expenseType = ExpenseType.PAID_FOR_SOMEONE,
                totalAmountPaise = 25000L,
                participants = listOf(
                    ParticipantSummaryInput(isUser = false, shareAmountPaise = 25000L, paidAmountPaise = 10000L, paymentStatus = PaymentStatus.PARTIALLY_PAID)
                )
            )
        )

        val summary = MoneyCalculator.computeDashboardSummary(inputs)
        // Total = 1500 + 1200 + 250 = 2950 (295000 paise)
        assertEquals(295000L, summary.totalExpensesPaise)
        // Personal = 1500 + 300 (user split share) = 1800 (180000 paise)
        assertEquals(180000L, summary.personalExpensesPaise)
        // Owed to me = 900 + 250 = 1150 (115000 paise)
        assertEquals(115000L, summary.totalOwedToMePaise)
        // Received = 300 + 100 = 400 (40000 paise)
        assertEquals(40000L, summary.totalReceivedPaise)
        // Outstanding = 1150 - 400 = 750 (75000 paise)
        assertEquals(75000L, summary.totalOutstandingPaise)
        // Pending payments = 2 friends from split + Rahul = 3
        assertEquals(3, summary.pendingPaymentsCount)
    }
}
