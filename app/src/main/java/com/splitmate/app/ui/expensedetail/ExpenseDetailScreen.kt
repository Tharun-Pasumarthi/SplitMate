package com.splitmate.app.ui.expensedetail

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.splitmate.app.data.integration.ReminderMessageParams
import com.splitmate.app.data.integration.UpiHelper
import com.splitmate.app.data.integration.UpiLinkResult
import com.splitmate.app.data.integration.WhatsAppHelper
import com.splitmate.app.data.integration.WhatsAppLaunchResult
import com.splitmate.app.data.local.entity.ParticipantWithPerson
import com.splitmate.app.domain.model.ExpenseType
import com.splitmate.app.domain.util.DateUtils
import com.splitmate.app.domain.util.MoneyCalculator
import com.splitmate.app.ui.components.ConfirmActionDialog
import com.splitmate.app.ui.components.ExpenseTypeBadge
import com.splitmate.app.ui.components.PaymentStatusBadge
import com.splitmate.app.ui.components.RecordPaymentDialog
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpenseDetailScreen(
    onBack: () -> Unit,
    onEditExpense: (Long) -> Unit,
    onRequestPayment: (expenseId: Long, personId: Long) -> Unit,
    onOpenPaymentHistory: () -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: ExpenseDetailViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var showDeleteConfirm by remember { mutableStateOf(false) }
    var recordingPaymentFor by remember { mutableStateOf<ParticipantWithPerson?>(null) }
    var showRecordPersonalRepayment by remember { mutableStateOf(false) }
    var remainingAutoReminders by remember { mutableStateOf<List<ParticipantWithPerson>>(emptyList()) }
    var autoUpiContext by remember { mutableStateOf<Triple<String, String, Boolean>?>(null) }

    fun triggerWhatsAppForParticipant(
        participantWithPerson: ParticipantWithPerson,
        expenseLabel: String,
        expenseDescription: String?,
        expenseDate: Long,
        templateOverride: String? = null,
        creditorNameOverride: String? = null,
        creditorUpiIdOverride: String? = null,
        upiRequestsEnabledOverride: Boolean? = null
    ): Boolean {
        val person = participantWithPerson.person ?: return false
        val part = participantWithPerson.participant
        val creditorName = creditorNameOverride ?: state.preferences.userDisplayName
        val creditorUpiId = creditorUpiIdOverride ?: state.preferences.userUpiId
        val upiEnabled = upiRequestsEnabledOverride ?: state.preferences.upiRequestsEnabled

        val upiLinkResult = UpiHelper.generatePaymentLink(
            payeeUpiId = creditorUpiId,
            payeeName = creditorName,
            amountPaise = part.remainingPaise,
            transactionDescription = expenseLabel,
            upiRequestsEnabled = upiEnabled
        )
        val message = if (upiLinkResult is UpiLinkResult.Success) {
            WhatsAppHelper.buildPaymentRequestMessage(
                debtorName = person.name,
                amountPaise = part.remainingPaise,
                expenseDescription = expenseLabel,
                upiLink = upiLinkResult.linkString,
                payeeUpiId = creditorUpiId
            )
        } else {
            WhatsAppHelper.formatReminderMessage(
                template = templateOverride ?: state.preferences.whatsappTemplate,
                params = ReminderMessageParams(
                    amountPaise = part.remainingPaise,
                    remainingPaise = part.remainingPaise,
                    label = expenseLabel,
                    description = expenseDescription,
                    dateMillis = expenseDate,
                    debtorName = person.name
                )
            )
        }
        return when (
            viewModel.whatsAppLauncher.launch(
                context = context,
                phoneNumber = person.phoneNumber,
                message = message
            )
        ) {
            WhatsAppLaunchResult.Launched -> {
                viewModel.recordReminderAttempt(person.id, part.remainingPaise)
                scope.launch {
                    snackbarHostState.showSnackbar(
                        "WhatsApp opened for ${person.name}. Review and tap Send to complete."
                    )
                }
                true
            }
            WhatsAppLaunchResult.InvalidPhoneNumber -> {
                scope.launch {
                    snackbarHostState.showSnackbar(
                        "Add a valid phone number for ${person.name} to send a reminder"
                    )
                }
                false
            }
            WhatsAppLaunchResult.WhatsAppNotAvailable -> {
                scope.launch {
                    snackbarHostState.showSnackbar("WhatsApp is not installed on this device")
                }
                false
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                ExpenseDetailEvent.Deleted -> onBack()
                is ExpenseDetailEvent.Message -> snackbarHostState.showSnackbar(event.text)
                is ExpenseDetailEvent.AutoWhatsAppReminder -> {
                    val withValidPhone = event.targets.filter { target ->
                        target.person?.phoneNumber?.let {
                            WhatsAppHelper.normalizePhoneForWhatsApp(it) != null
                        } == true
                    }
                    if (withValidPhone.isEmpty()) {
                        snackbarHostState.showSnackbar(
                            "Expense saved. Add a valid phone number to send a WhatsApp reminder."
                        )
                    } else {
                        autoUpiContext = Triple(
                            event.creditorName,
                            event.creditorUpiId,
                            event.upiRequestsEnabled
                        )
                        val first = withValidPhone.first()
                        val exp = event.details.expense
                        val launched = triggerWhatsAppForParticipant(
                            participantWithPerson = first,
                            expenseLabel = exp.label,
                            expenseDescription = exp.description,
                            expenseDate = exp.date,
                            templateOverride = event.whatsappTemplate,
                            creditorNameOverride = event.creditorName,
                            creditorUpiIdOverride = event.creditorUpiId,
                            upiRequestsEnabledOverride = event.upiRequestsEnabled
                        )
                        if (launched && withValidPhone.size > 1) {
                            remainingAutoReminders = withValidPhone.drop(1)
                        }
                    }
                }
            }
        }
    }

    if (remainingAutoReminders.isNotEmpty() && state.expenseDetails != null) {
        val nextPerson = remainingAutoReminders.first()
        val exp = state.expenseDetails!!.expense
        ConfirmActionDialog(
            title = "Send Next Split Reminder?",
            message = "Send WhatsApp reminder to ${nextPerson.person?.name ?: "next friend"} (${
                MoneyCalculator.formatRupees(
                    nextPerson.participant.remainingPaise,
                    state.preferences.currencySymbol
                )
            })?",
            confirmLabel = "Open WhatsApp",
            onConfirm = {
                triggerWhatsAppForParticipant(
                    participantWithPerson = nextPerson,
                    expenseLabel = exp.label,
                    expenseDescription = exp.description,
                    expenseDate = exp.date,
                    creditorNameOverride = autoUpiContext?.first,
                    creditorUpiIdOverride = autoUpiContext?.second,
                    upiRequestsEnabledOverride = autoUpiContext?.third
                )
                remainingAutoReminders = remainingAutoReminders.drop(1)
            },
            onDismiss = { remainingAutoReminders = emptyList() }
        )
    }

    if (showDeleteConfirm) {
        ConfirmActionDialog(
            title = "Delete Expense?",
            message = "This permanently removes this expense and its payment records, and updates all balances.",
            confirmLabel = "Delete",
            isDestructive = true,
            onConfirm = {
                showDeleteConfirm = false
                viewModel.deleteExpense()
            },
            onDismiss = { showDeleteConfirm = false }
        )
    }

    recordingPaymentFor?.let { participantWithPerson ->
        val person = participantWithPerson.person
        if (person != null) {
            RecordPaymentDialog(
                personName = person.name,
                remainingPaise = participantWithPerson.participant.remainingPaise,
                currencySymbol = state.preferences.currencySymbol,
                onConfirm = { amount, date, method, notes ->
                    viewModel.recordPayment(person.id, amount, date, method, notes)
                    recordingPaymentFor = null
                },
                onDismiss = { recordingPaymentFor = null }
            )
        }
    }

    if (showRecordPersonalRepayment) {
        val details = state.expenseDetails
        val exp = details?.expense
        if (exp != null && exp.expenseType == ExpenseType.PERSONAL && exp.personalPaidByOther) {
            RecordPaymentDialog(
                personName = "Repay ${details.paidByPerson?.name ?: "Friend"}",
                remainingPaise = exp.remainingRepaymentPaise,
                currencySymbol = state.preferences.currencySymbol,
                onConfirm = { amount, _, _, _ ->
                    viewModel.recordPersonalRepayment(amount)
                    showRecordPersonalRepayment = false
                },
                onDismiss = { showRecordPersonalRepayment = false }
            )
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Expense Details") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    state.expenseDetails?.let { details ->
                        IconButton(onClick = { onEditExpense(details.expense.id) }) {
                            Icon(Icons.Default.Edit, contentDescription = "Edit Expense")
                        }
                        IconButton(onClick = { showDeleteConfirm = true }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete Expense")
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        if (state.isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }

        val details = state.expenseDetails
        if (details == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                Text("Expense not found")
            }
            return@Scaffold
        }

        val expense = details.expense
        val symbol = state.preferences.currencySymbol

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header Summary Card
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ExpenseTypeBadge(expenseType = expense.expenseType)
                            details.overallPaymentStatus?.let { PaymentStatusBadge(status = it) }
                        }

                        Text(
                            text = expense.label,
                            style = MaterialTheme.typography.headlineMedium
                        )

                        Text(
                            text = MoneyCalculator.formatRupees(expense.totalAmountPaise, symbol),
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )

                        Text(
                            text = "Date: ${DateUtils.formatDate(expense.date)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        if (!expense.description.isNullOrBlank()) {
                            Text(
                                text = expense.description,
                                style = MaterialTheme.typography.bodyLarge
                            )
                        }

                        if (expense.expenseType != ExpenseType.PERSONAL) {
                            HorizontalDivider()
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                SummaryLabelValue("Amount Owed", MoneyCalculator.formatRupees(details.totalOwedPaise, symbol))
                                SummaryLabelValue("Amount Received", MoneyCalculator.formatRupees(details.totalPaidPaise, symbol))
                                SummaryLabelValue("Remaining", MoneyCalculator.formatRupees(details.totalRemainingPaise, symbol))
                            }
                        } else if (expense.personalPaidByOther) {
                            HorizontalDivider()
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                SummaryLabelValue("To Repay", MoneyCalculator.formatRupees(expense.totalAmountPaise, symbol))
                                SummaryLabelValue("Repaid", MoneyCalculator.formatRupees(expense.repaidAmountPaise, symbol))
                                SummaryLabelValue("Remaining", MoneyCalculator.formatRupees(expense.remainingRepaymentPaise, symbol))
                            }
                        }
                    }
                }
            }

            // Personal Expense Paid by Someone Else (I should repay)
            if (expense.expenseType == ExpenseType.PERSONAL && expense.personalPaidByOther) {
                item {
                    val lender = details.paidByPerson
                    val lenderName = lender?.name ?: "Friend"
                    val remainingRepay = expense.remainingRepaymentPaise
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Paid by $lenderName",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    if (!lender?.upiId.isNullOrBlank()) {
                                        Text(
                                            text = "UPI: ${lender!!.upiId}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                details.overallPaymentStatus?.let { PaymentStatusBadge(status = it) }
                            }

                            if (remainingRepay > 0L) {
                                Text(
                                    text = "SplitMate sends a reminder notification every 5 days until this expense is marked Paid.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                Button(
                                    onClick = { showRecordPersonalRepayment = true },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Default.Payments, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Mark / Record Repayment")
                                }

                                val friendUpiId = lender?.upiId?.trim().orEmpty()
                                if (friendUpiId.isNotEmpty() && UpiHelper.isValidUpiId(friendUpiId)) {
                                    OutlinedButton(
                                        onClick = {
                                            val uri = UpiHelper.buildUpiPaymentUri(
                                                payeeUpiId = friendUpiId,
                                                payeeName = lenderName,
                                                amountPaise = remainingRepay,
                                                transactionNote = expense.label
                                            )
                                            runCatching {
                                                context.startActivity(Intent(Intent.ACTION_VIEW, uri))
                                            }.onFailure {
                                                scope.launch {
                                                    snackbarHostState.showSnackbar("No UPI app installed on this device")
                                                }
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(Icons.Default.AccountBalanceWallet, null, Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text("Pay $lenderName via UPI")
                                    }
                                } else {
                                    Text(
                                        text = "Tip: Add $lenderName's UPI ID in People to enable 1-tap UPI repayment.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Participants & Shares
            if (details.participants.isNotEmpty()) {
                item {
                    Text(
                        text = "Participants & Shares",
                        style = MaterialTheme.typography.titleLarge
                    )
                }

                items(details.participants, key = { "part_${it.participant.id}" }) { p ->
                    val part = p.participant
                    val person = p.person
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (part.isUser) {
                                            "${state.preferences.userDisplayName} (You)"
                                        } else {
                                            person?.name ?: "Contact"
                                        },
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    if (!part.isUser && !person?.phoneNumber.isNullOrBlank()) {
                                        Text(
                                            text = person!!.phoneNumber,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                PaymentStatusBadge(status = part.paymentStatus)
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                SummaryLabelValue(
                                    label = if (part.isUser) "Your Share" else "Amount Owed",
                                    value = MoneyCalculator.formatRupees(part.shareAmountPaise, symbol)
                                )
                                SummaryLabelValue(
                                    label = "Paid",
                                    value = MoneyCalculator.formatRupees(part.paidAmountPaise, symbol)
                                )
                                SummaryLabelValue(
                                    label = "Remaining",
                                    value = MoneyCalculator.formatRupees(part.remainingPaise, symbol)
                                )
                            }

                            if (!part.isUser && person != null) {
                                val lastPaymentDate = details.payments
                                    .filter { it.payment.personId == person.id }
                                    .maxOfOrNull { it.payment.paymentDate }
                                if (lastPaymentDate != null) {
                                    Text(
                                        text = "Last payment: ${DateUtils.formatDate(lastPaymentDate)}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            if (!part.isUser && person != null && part.remainingPaise > 0L) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Button(
                                        onClick = { recordingPaymentFor = p },
                                        modifier = Modifier.weight(1f),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                                    ) {
                                        Icon(Icons.Default.Payments, null, Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Record Payment", maxLines = 1)
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            triggerWhatsAppForParticipant(
                                                participantWithPerson = p,
                                                expenseLabel = expense.label,
                                                expenseDescription = expense.description,
                                                expenseDate = expense.date
                                            )
                                        },
                                        modifier = Modifier.weight(1f),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.Send, null, Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Send Reminder", maxLines = 1)
                                    }

                                    OutlinedButton(
                                        onClick = { onRequestPayment(expense.id, person.id) },
                                        modifier = Modifier.weight(1f),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                                    ) {
                                        Icon(Icons.Default.AccountBalanceWallet, null, Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Request Payment", maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Payment History
            if (details.payments.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Payment History",
                            style = MaterialTheme.typography.titleLarge
                        )
                        TextButton(onClick = onOpenPaymentHistory) {
                            Text("View All")
                        }
                    }
                }

                items(details.payments.sortedByDescending { it.payment.paymentDate }, key = { "pay_${it.payment.id}" }) { pay ->
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${pay.person?.name ?: "Contact"} · ${pay.payment.paymentMethod.label}",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = DateUtils.formatDate(pay.payment.paymentDate),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (!pay.payment.notes.isNullOrBlank()) {
                                    Text(
                                        text = pay.payment.notes,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Text(
                                text = MoneyCalculator.formatRupees(pay.payment.amountPaise, symbol),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            // Reminder History
            if (details.reminders.isNotEmpty()) {
                item {
                    Text(
                        text = "Reminder Log",
                        style = MaterialTheme.typography.titleLarge
                    )
                }
                items(details.reminders.sortedByDescending { it.reminder.reminderDate }, key = { "rem_${it.reminder.id}" }) { rem ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Opened ${rem.reminder.reminderType.label} for ${rem.person?.name ?: "Contact"}",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                text = DateUtils.formatTimestamp(rem.reminder.reminderDate),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryLabelValue(label: String, value: String) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
    }
}
