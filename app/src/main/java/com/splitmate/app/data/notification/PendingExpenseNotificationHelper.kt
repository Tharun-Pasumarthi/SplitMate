package com.splitmate.app.data.notification

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.splitmate.app.MainActivity
import com.splitmate.app.R
import com.splitmate.app.domain.util.MoneyCalculator
import com.splitmate.app.domain.util.PendingExpenseDueItem
import com.splitmate.app.domain.util.ReminderDirection

object PendingExpenseNotificationHelper {

    const val CHANNEL_ID = "pending_expense_reminders"
    private const val CHANNEL_NAME = "Pending Expense Reminders"
    private const val CHANNEL_DESC = "Periodic 5-day reminder notifications for unpaid and partially paid expenses"
    private const val GROUP_KEY = "com.splitmate.app.PENDING_EXPENSE_REMINDERS"
    private const val SUMMARY_NOTIFICATION_ID = 9_999
    private const val NOTIFICATION_ID_BASE = 10_000

    const val EXTRA_EXPENSE_ID = "extra_reminder_expense_id"
    const val EXTRA_OPEN_PENDING = "extra_reminder_open_pending"

    fun ensureNotificationChannel(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return
        val existing = manager.getNotificationChannel(CHANNEL_ID)
        if (existing == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = CHANNEL_DESC
                enableVibration(true)
            }
            manager.createNotificationChannel(channel)
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }
    }

    @SuppressLint("MissingPermission")
    fun showPendingExpenseNotifications(
        context: Context,
        items: List<PendingExpenseDueItem>,
        currencySymbol: String
    ): Int {
        if (items.isEmpty() || !hasNotificationPermission(context)) return 0
        ensureNotificationChannel(context)

        val manager = NotificationManagerCompat.from(context)
        items.forEach { item ->
            val notificationId = NOTIFICATION_ID_BASE + item.expenseId.toInt()
            val amountText = MoneyCalculator.formatRupees(item.outstandingPaise, currencySymbol)
            val debtorText = formatDebtors(item.debtorNames)
            val daysText = when (item.daysPending) {
                0L -> "Added today"
                1L -> "1 day pending"
                else -> "${item.daysPending} days pending"
            }

            val contentIntent = PendingIntent.getActivity(
                context,
                notificationId,
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    putExtra(EXTRA_EXPENSE_ID, item.expenseId)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val (title, shortText, expandedText) = when (item.direction) {
                ReminderDirection.I_SHOULD_REPAY -> Triple(
                    "Repayment Reminder: ${item.label}",
                    "Repay $amountText to $debtorText · $daysText",
                    "You need to repay $amountText to $debtorText for \"${item.label}\" ($daysText). Tap to pay back or mark as Paid."
                )
                ReminderDirection.COLLECT_FROM_OTHERS -> Triple(
                    "Pending Expense: ${item.label}",
                    "$amountText owed by $debtorText · $daysText",
                    "$amountText is still pending for \"${item.label}\" ($debtorText · $daysText). Tap to open SplitMate and request payment via WhatsApp."
                )
            }

            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification_reminder)
                .setContentTitle(title)
                .setContentText(shortText)
                .setStyle(NotificationCompat.BigTextStyle().bigText(expandedText))
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setAutoCancel(true)
                .setGroup(GROUP_KEY)
                .setContentIntent(contentIntent)
                .build()

            manager.notify(notificationId, notification)
        }

        if (items.size >= 2) {
            val totalOutstanding = items.sumOf { it.outstandingPaise }
            val totalText = MoneyCalculator.formatRupees(totalOutstanding, currencySymbol)
            val summaryIntent = PendingIntent.getActivity(
                context,
                SUMMARY_NOTIFICATION_ID,
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    putExtra(EXTRA_OPEN_PENDING, true)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val inboxStyle = NotificationCompat.InboxStyle()
                .setBigContentTitle("${items.size} Pending Expenses ($totalText)")
                .setSummaryText("Every 5 days reminder")
            items.take(5).forEach { item ->
                val prefix = if (item.direction == ReminderDirection.I_SHOULD_REPAY) "Repay " else ""
                inboxStyle.addLine(
                    "$prefix${item.label}: ${MoneyCalculator.formatRupees(item.outstandingPaise, currencySymbol)} (${formatDebtors(item.debtorNames)})"
                )
            }

            val summaryNotification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification_reminder)
                .setContentTitle("${items.size} Pending Expenses")
                .setContentText("Total $totalText awaiting settlement")
                .setStyle(inboxStyle)
                .setGroup(GROUP_KEY)
                .setGroupSummary(true)
                .setAutoCancel(true)
                .setContentIntent(summaryIntent)
                .build()

            manager.notify(SUMMARY_NOTIFICATION_ID, summaryNotification)
        }

        return items.size
    }

    private fun formatDebtors(names: List<String>): String {
        if (names.isEmpty()) return "Contact"
        val head = names.take(2).joinToString(", ")
        return if (names.size > 2) "$head +${names.size - 2} more" else head
    }
}
