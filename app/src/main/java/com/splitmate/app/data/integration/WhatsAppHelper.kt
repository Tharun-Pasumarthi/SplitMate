package com.splitmate.app.data.integration

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import com.splitmate.app.data.preferences.UserPreferences
import com.splitmate.app.domain.util.DateUtils
import com.splitmate.app.domain.util.MoneyCalculator

sealed interface WhatsAppLaunchResult {
    data object Launched : WhatsAppLaunchResult
    data object InvalidPhoneNumber : WhatsAppLaunchResult
    data object WhatsAppNotAvailable : WhatsAppLaunchResult
}

interface WhatsAppLauncher {
    fun launch(context: Context, phoneNumber: String, message: String): WhatsAppLaunchResult
    fun launchWithQr(
        context: Context,
        phoneNumber: String,
        message: String,
        qrBitmap: Bitmap
    ): WhatsAppLaunchResult = launch(context, phoneNumber, message)
}

class DefaultWhatsAppLauncher : WhatsAppLauncher {
    override fun launch(context: Context, phoneNumber: String, message: String): WhatsAppLaunchResult {
        return WhatsAppHelper.launchWhatsAppReminder(context, phoneNumber, message)
    }

    override fun launchWithQr(
        context: Context,
        phoneNumber: String,
        message: String,
        qrBitmap: Bitmap
    ): WhatsAppLaunchResult {
        return UpiQrCodeHelper.shareQrToWhatsApp(
            context = context,
            qrBitmap = qrBitmap,
            captionText = message,
            phoneNumber = phoneNumber
        )
    }
}

data class ReminderMessageParams(
    val amountPaise: Long,
    val remainingPaise: Long,
    val label: String,
    val description: String? = null,
    val dateMillis: Long? = null,
    val debtorName: String? = null,
    val upiLink: String? = null
)

object WhatsAppHelper {

    fun buildPaymentRequestMessage(
        debtorName: String,
        amountPaise: Long,
        expenseDescription: String,
        upiLink: String,
        payeeUpiId: String = ""
    ): String {
        val amountText = MoneyCalculator.formatPlainAmount(amountPaise)
        val cleanName = debtorName.trim().ifEmpty { "there" }
        val cleanDesc = expenseDescription.trim().ifEmpty { "shared expense" }
        val cleanUpi = payeeUpiId.trim()
        return buildString {
            appendLine("Hi $cleanName!")
            appendLine()
            appendLine("Your pending split amount is ₹$amountText for $cleanDesc.")
            if (cleanUpi.isNotEmpty()) {
                appendLine()
                appendLine("UPI ID: $cleanUpi")
                appendLine("Amount: ₹$amountText")
                appendLine()
                appendLine("If the payment link is declined by PhonePe/GPay, pay directly via To UPI ID using the UPI ID above.")
            }
            appendLine()
            appendLine("Payment link:")
            appendLine(upiLink)
            appendLine()
            append("Thank you!")
        }
    }

    fun formatReminderMessage(
        template: String,
        params: ReminderMessageParams
    ): String {
        val amountText = MoneyCalculator.formatPlainAmount(params.amountPaise)
        val remainingText = MoneyCalculator.formatPlainAmount(params.remainingPaise)
        val dateText = params.dateMillis?.let { DateUtils.formatDate(it) } ?: ""
        val descText = params.description?.trim().orEmpty()

        return template
            .replace("{amount}", amountText)
            .replace("{remaining}", remainingText)
            .replace("{label}", params.label.trim())
            .replace("{description}", descText)
            .replace("{date}", dateText)
            .replace("{name}", params.debtorName?.trim().orEmpty())
            .replace("{upi_link}", params.upiLink.orEmpty())
            .replace(Regex("\\s{2,}"), " ")
            .trim()
    }

    /**
     * Normalizes a raw phone string to international digits without '+' for wa.me deep links.
     * Assumes Indian (+91) for bare 10-digit numbers.
     */
    fun normalizePhoneForWhatsApp(rawPhone: String): String? {
        val stripped = rawPhone.trim()
        if (stripped.isEmpty()) return null

        val hasPlus = stripped.startsWith("+")
        val digitsOnly = stripped.filter { it.isDigit() }
        if (digitsOnly.length < 7) return null

        return when {
            hasPlus -> digitsOnly
            digitsOnly.length == 10 -> "91$digitsOnly"
            digitsOnly.length == 11 && digitsOnly.startsWith("0") -> "91${digitsOnly.drop(1)}"
            else -> digitsOnly
        }
    }

    fun buildWhatsAppUri(normalizedDigits: String, message: String): Uri {
        return Uri.parse("https://wa.me/$normalizedDigits?text=${Uri.encode(message)}")
    }

    /**
     * Sends a payment reminder with the scannable UPI QR card automatically attached whenever
     * a valid creditor UPI ID is configured and enabled; otherwise falls back to text template.
     */
    fun sendReminderWithAutoQr(
        context: Context,
        launcher: WhatsAppLauncher,
        debtorName: String,
        phoneNumber: String,
        amountPaise: Long,
        expenseLabel: String,
        expenseDescription: String? = null,
        expenseDateMillis: Long? = null,
        preferences: UserPreferences
    ): WhatsAppLaunchResult {
        val linkResult = UpiHelper.generatePaymentLink(
            payeeUpiId = preferences.userUpiId,
            payeeName = preferences.userDisplayName,
            amountPaise = amountPaise,
            transactionDescription = expenseLabel,
            upiRequestsEnabled = preferences.upiRequestsEnabled
        )
        return if (linkResult is UpiLinkResult.Success) {
            val message = buildPaymentRequestMessage(
                debtorName = debtorName,
                amountPaise = amountPaise,
                expenseDescription = expenseLabel,
                upiLink = linkResult.linkString,
                payeeUpiId = preferences.userUpiId
            )
            val fullLabel = buildString {
                append(expenseLabel.trim().ifEmpty { "Shared Expense" })
                if (!expenseDescription.isNullOrBlank()) {
                    append(" - ")
                    append(expenseDescription.trim())
                }
            }
            val qrBitmap = UpiQrCodeHelper.generateShareableQrCardBitmap(
                upiLink = linkResult.linkString,
                payeeName = preferences.userDisplayName,
                payeeUpiId = preferences.userUpiId,
                amountFormatted = MoneyCalculator.formatRupees(amountPaise, preferences.currencySymbol),
                expenseLabel = fullLabel
            )
            launcher.launchWithQr(
                context = context,
                phoneNumber = phoneNumber,
                message = message,
                qrBitmap = qrBitmap
            )
        } else {
            val fallbackMessage = formatReminderMessage(
                template = preferences.whatsappTemplate,
                params = ReminderMessageParams(
                    amountPaise = amountPaise,
                    remainingPaise = amountPaise,
                    label = expenseLabel,
                    description = expenseDescription,
                    dateMillis = expenseDateMillis,
                    debtorName = debtorName
                )
            )
            launcher.launch(
                context = context,
                phoneNumber = phoneNumber,
                message = fallbackMessage
            )
        }
    }

    fun launchWhatsAppReminder(
        context: Context,
        phoneNumber: String,
        message: String
    ): WhatsAppLaunchResult {
        val normalized = normalizePhoneForWhatsApp(phoneNumber)
            ?: return WhatsAppLaunchResult.InvalidPhoneNumber

        val uri = buildWhatsAppUri(normalized, message)
        val pm = context.packageManager

        val whatsappPackage = listOf("com.whatsapp", "com.whatsapp.w4b").firstOrNull { pkg ->
            isPackageInstalled(pm, pkg)
        }

        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            if (whatsappPackage != null) {
                setPackage(whatsappPackage)
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        return try {
            if (whatsappPackage != null || intent.resolveActivity(pm) != null) {
                context.startActivity(intent)
                WhatsAppLaunchResult.Launched
            } else {
                WhatsAppLaunchResult.WhatsAppNotAvailable
            }
        } catch (_: ActivityNotFoundException) {
            WhatsAppLaunchResult.WhatsAppNotAvailable
        }
    }

    private fun isPackageInstalled(pm: PackageManager, packageName: String): Boolean {
        return try {
            pm.getPackageInfo(packageName, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }
}
