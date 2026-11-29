package com.splitmate.app.data.integration

import android.net.Uri
import com.splitmate.app.domain.util.MoneyCalculator

sealed interface UpiLinkResult {
    data class Success(val uri: Uri, val linkString: String) : UpiLinkResult
    data object MissingPayeeUpiId : UpiLinkResult
    data object InvalidUpiId : UpiLinkResult
    data object InvalidAmount : UpiLinkResult
    data object RequestsDisabled : UpiLinkResult
}

object UpiHelper {

    private val upiIdRegex = Regex("^[a-zA-Z0-9._-]+@[a-zA-Z0-9._-]+$")

    fun isValidUpiId(upiId: String): Boolean {
        return upiIdRegex.matches(upiId.trim())
    }

    /**
     * Generates a UPI payment deep link using the creditor's UPI ID for a debtor to pay on their own device.
     * Example: upi://pay?pa=adithya@okaxis&pn=Adithya&am=500&cu=INR&tn=Dinner
     */
    fun buildUpiPaymentUri(
        payeeUpiId: String,
        payeeName: String,
        amountPaise: Long,
        transactionNote: String
    ): Uri {
        return Uri.Builder()
            .scheme("upi")
            .authority("pay")
            .appendQueryParameter("pa", payeeUpiId.trim())
            .appendQueryParameter("pn", payeeName.trim().ifEmpty { "SplitMate" })
            .appendQueryParameter("am", MoneyCalculator.formatPlainAmount(amountPaise))
            .appendQueryParameter("cu", "INR")
            .appendQueryParameter("tn", transactionNote.trim().ifEmpty { "SplitMate settlement" })
            .build()
    }

    fun generatePaymentLink(
        payeeUpiId: String,
        payeeName: String,
        amountPaise: Long,
        transactionDescription: String,
        upiRequestsEnabled: Boolean = true
    ): UpiLinkResult {
        if (!upiRequestsEnabled) return UpiLinkResult.RequestsDisabled
        val trimmedId = payeeUpiId.trim()
        if (trimmedId.isEmpty()) return UpiLinkResult.MissingPayeeUpiId
        if (!isValidUpiId(trimmedId)) return UpiLinkResult.InvalidUpiId
        if (amountPaise <= 0L) return UpiLinkResult.InvalidAmount

        val uri = buildUpiPaymentUri(
            payeeUpiId = trimmedId,
            payeeName = payeeName,
            amountPaise = amountPaise,
            transactionNote = transactionDescription
        )
        return UpiLinkResult.Success(uri = uri, linkString = uri.toString())
    }
}
