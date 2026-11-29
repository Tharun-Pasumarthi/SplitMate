package com.splitmate.app.domain.util

import com.splitmate.app.domain.model.ExpenseType
import com.splitmate.app.domain.model.PaymentStatus

sealed interface SplitValidationResult {
    data object Valid : SplitValidationResult
    data object EmptyParticipants : SplitValidationResult
    data object NegativeAmount : SplitValidationResult
    data object ZeroTotal : SplitValidationResult
    data class Mismatch(
        val expectedPaise: Long,
        val actualPaise: Long,
        val differencePaise: Long
    ) : SplitValidationResult
}

data class DashboardSummary(
    val totalExpensesPaise: Long = 0L,
    val personalExpensesPaise: Long = 0L,
    val totalOwedToMePaise: Long = 0L,
    val totalReceivedPaise: Long = 0L,
    val totalOutstandingPaise: Long = 0L,
    val pendingPaymentsCount: Int = 0
)

data class ExpenseSummaryInput(
    val expenseType: ExpenseType,
    val totalAmountPaise: Long,
    val participants: List<ParticipantSummaryInput>
)

data class ParticipantSummaryInput(
    val isUser: Boolean,
    val shareAmountPaise: Long,
    val paidAmountPaise: Long,
    val paymentStatus: PaymentStatus
)

object MoneyCalculator {

    /**
     * Parses a user-entered decimal rupee string into exact integer paise.
     * Returns null if malformed, negative, or containing more than 2 decimal places.
     */
    fun parseRupeesToPaise(rawInput: String): Long? {
        val cleaned = rawInput.trim().replace(",", "").replace("₹", "").trim()
        if (cleaned.isEmpty() || cleaned.startsWith("-")) return null

        val parts = cleaned.split(".")
        if (parts.size > 2) return null

        val wholePartStr = parts[0].ifEmpty { "0" }
        if (!wholePartStr.all { it.isDigit() }) return null

        val fracPartStr = if (parts.size == 2) parts[1] else ""
        if (!fracPartStr.all { it.isDigit() } || fracPartStr.length > 2) return null

        return try {
            val whole = wholePartStr.toLong()
            val paise = when (fracPartStr.length) {
                0 -> 0L
                1 -> fracPartStr.toLong() * 10L
                2 -> fracPartStr.toLong()
                else -> return null
            }
            Math.addExact(Math.multiplyExact(whole, 100L), paise)
        } catch (_: ArithmeticException) {
            null
        }
    }

    /**
     * Formats integer paise to Indian-grouped currency text without floating-point arithmetic.
     */
    fun formatRupees(
        paise: Long,
        symbol: String = "₹",
        alwaysShowDecimals: Boolean = false
    ): String {
        val isNegative = paise < 0L
        val absPaise = if (isNegative) -paise else paise
        val whole = absPaise / 100L
        val rem = absPaise % 100L
        val groupedWhole = formatIndianGrouping(whole)
        val amountText = if (rem == 0L && !alwaysShowDecimals) {
            groupedWhole
        } else {
            val dec = rem.toString().padStart(2, '0')
            "$groupedWhole.$dec"
        }
        return if (isNegative) "-$symbol$amountText" else "$symbol$amountText"
    }

    /**
     * Formats integer paise into a plain numeric string suitable for inputs and WhatsApp templates.
     */
    fun formatPlainAmount(paise: Long, alwaysShowDecimals: Boolean = false): String {
        val absPaise = kotlin.math.abs(paise)
        val whole = absPaise / 100L
        val rem = absPaise % 100L
        return if (rem == 0L && !alwaysShowDecimals) {
            whole.toString()
        } else {
            "$whole.${rem.toString().padStart(2, '0')}"
        }
    }

    /**
     * Formats integer paise into the 2-decimal string expected by UPI intent URIs (e.g. "250.00").
     */
    fun formatUpiAmount(paise: Long): String {
        val safePaise = paise.coerceAtLeast(0L)
        val whole = safePaise / 100L
        val rem = safePaise % 100L
        return "$whole.${rem.toString().padStart(2, '0')}"
    }

    private fun formatIndianGrouping(number: Long): String {
        val str = number.toString()
        if (str.length <= 3) return str
        val lastThree = str.takeLast(3)
        val rest = str.dropLast(3)
        val restGrouped = rest.reversed().chunked(2).joinToString(",").reversed()
        return "$restGrouped,$lastThree"
    }

    /**
     * Splits totalPaise equally across participantCount with deterministic remainder distribution.
     * The first (totalPaise % participantCount) participants receive +1 paisa so the sum is exact.
     */
    fun calculateEqualSplit(totalPaise: Long, participantCount: Int): List<Long> {
        require(totalPaise >= 0L) { "Total amount cannot be negative" }
        require(participantCount > 0) { "Participant count must be positive" }

        val baseShare = totalPaise / participantCount
        val remainder = (totalPaise % participantCount).toInt()
        return List(participantCount) { index ->
            if (index < remainder) baseShare + 1L else baseShare
        }
    }

    /**
     * Validates custom split shares in integer paise.
     */
    fun validateCustomSplit(totalPaise: Long, sharesPaise: List<Long>): SplitValidationResult {
        if (totalPaise <= 0L) return SplitValidationResult.ZeroTotal
        if (sharesPaise.isEmpty()) return SplitValidationResult.EmptyParticipants
        if (sharesPaise.any { it < 0L }) return SplitValidationResult.NegativeAmount

        val actualSum = sharesPaise.sum()
        return if (actualSum == totalPaise) {
            SplitValidationResult.Valid
        } else {
            SplitValidationResult.Mismatch(
                expectedPaise = totalPaise,
                actualPaise = actualSum,
                differencePaise = totalPaise - actualSum
            )
        }
    }

    fun calculateRemainingPaise(owedPaise: Long, paidPaise: Long): Long {
        return (owedPaise - paidPaise).coerceAtLeast(0L)
    }

    fun determinePaymentStatus(owedPaise: Long, paidPaise: Long): PaymentStatus {
        return when {
            owedPaise <= 0L -> PaymentStatus.PAID
            paidPaise <= 0L -> PaymentStatus.PENDING
            paidPaise < owedPaise -> PaymentStatus.PARTIALLY_PAID
            else -> PaymentStatus.PAID
        }
    }

    /**
     * Computes exact dashboard metrics from expense records without double counting or float rounding.
     */
    fun computeDashboardSummary(expenses: List<ExpenseSummaryInput>): DashboardSummary {
        var totalExpenses = 0L
        var personalExpenses = 0L
        var totalOwedToMe = 0L
        var totalReceived = 0L
        var totalOutstanding = 0L
        var pendingCount = 0

        for (expense in expenses) {
            totalExpenses += expense.totalAmountPaise

            when (expense.expenseType) {
                ExpenseType.PERSONAL -> {
                    personalExpenses += expense.totalAmountPaise
                }

                ExpenseType.SPLIT, ExpenseType.PAID_FOR_SOMEONE -> {
                    for (participant in expense.participants) {
                        if (participant.isUser) {
                            personalExpenses += participant.shareAmountPaise
                        } else {
                            totalOwedToMe += participant.shareAmountPaise
                            totalReceived += participant.paidAmountPaise
                            val remaining = calculateRemainingPaise(
                                owedPaise = participant.shareAmountPaise,
                                paidPaise = participant.paidAmountPaise
                            )
                            totalOutstanding += remaining
                            if (remaining > 0L && participant.paymentStatus != PaymentStatus.PAID) {
                                pendingCount++
                            }
                        }
                    }
                }
            }
        }

        return DashboardSummary(
            totalExpensesPaise = totalExpenses,
            personalExpensesPaise = personalExpenses,
            totalOwedToMePaise = totalOwedToMe,
            totalReceivedPaise = totalReceived,
            totalOutstandingPaise = totalOutstanding,
            pendingPaymentsCount = pendingCount
        )
    }
}
