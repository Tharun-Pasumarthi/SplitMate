package com.splitmate.app.ui.persondetail

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import com.splitmate.app.data.integration.WhatsAppHelper
import com.splitmate.app.data.integration.WhatsAppLaunchResult
import com.splitmate.app.domain.util.DateUtils
import com.splitmate.app.domain.util.MoneyCalculator
import com.splitmate.app.ui.components.ConfirmActionDialog
import com.splitmate.app.ui.components.PaymentStatusBadge
import com.splitmate.app.ui.components.PersonFormDialog
import com.splitmate.app.ui.components.RecordPaymentDialog
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PersonDetailScreen(
    onBack: () -> Unit,
    onExpenseClick: (Long) -> Unit,
    onRequestPayment: (Long) -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: PersonDetailViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var showEditDialog by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showRecordPayment by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                PersonDetailEvent.Deleted -> onBack()
                is PersonDetailEvent.Message -> snackbarHostState.showSnackbar(event.text)
            }
        }
    }

    val detail = state.detail
    val symbol = state.preferences.currencySymbol

    if (showEditDialog && detail != null) {
        PersonFormDialog(
            title = "Edit Contact",
            initialName = detail.person.name,
            initialPhone = detail.person.phoneNumber,
            initialUpiId = detail.person.upiId.orEmpty(),
            onSave = { name, phone, upi ->
                viewModel.updatePerson(
                    detail.person.copy(
                        name = name,
                        phoneNumber = phone,
                        upiId = upi
                    )
                )
                showEditDialog = false
            },
            onDismiss = { showEditDialog = false }
        )
    }

    if (showDeleteConfirm) {
        ConfirmActionDialog(
            title = "Delete Contact?",
            message = "Remove this contact from SplitMate? Contacts linked to existing expenses cannot be deleted until those expenses are removed.",
            confirmLabel = "Delete",
            isDestructive = true,
            onConfirm = {
                showDeleteConfirm = false
                viewModel.deletePersonIfUnused()
            },
            onDismiss = { showDeleteConfirm = false }
        )
    }

    if (showRecordPayment && detail != null && detail.outstandingPaise > 0L) {
        RecordPaymentDialog(
            personName = detail.person.name,
            remainingPaise = detail.outstandingPaise,
            currencySymbol = symbol,
            onConfirm = { amount, date, method, notes ->
                viewModel.recordPayment(amount, date, method, notes)
                showRecordPayment = false
            },
            onDismiss = { showRecordPayment = false }
        )
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(detail?.person?.name ?: "Person Details") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (detail != null) {
                        IconButton(onClick = { showEditDialog = true }) {
                            Icon(Icons.Default.Edit, contentDescription = "Edit Contact")
                        }
                        IconButton(onClick = { showDeleteConfirm = true }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete Contact")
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

        if (detail == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                Text("Contact not found")
            }
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Balance Summary Card
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = detail.person.name,
                            style = MaterialTheme.typography.headlineMedium
                        )
                        if (detail.person.phoneNumber.isNotBlank()) {
                            Text(
                                text = detail.person.phoneNumber,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (!detail.person.upiId.isNullOrBlank()) {
                            Text(
                                text = "UPI ID: ${detail.person.upiId}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        HorizontalDivider()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text("Total Owed", style = MaterialTheme.typography.labelMedium)
                                Text(
                                    MoneyCalculator.formatRupees(detail.totalOwedPaise, symbol),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Column {
                                Text("Received", style = MaterialTheme.typography.labelMedium)
                                Text(
                                    MoneyCalculator.formatRupees(detail.totalPaidPaise, symbol),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text("Remaining", style = MaterialTheme.typography.labelMedium)
                                Text(
                                    MoneyCalculator.formatRupees(detail.outstandingPaise, symbol),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        val lastPayDate = detail.payments.maxOfOrNull { it.payment.paymentDate }
                        if (lastPayDate != null) {
                            Text(
                                text = "Last payment: ${DateUtils.formatDate(lastPayDate)}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        if (detail.outstandingPaise > 0L) {
                            Button(
                                onClick = { showRecordPayment = true },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Default.Payments, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Record Payment")
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        val msg = WhatsAppHelper.formatReminderMessage(
                                            template = state.preferences.whatsappTemplate,
                                            params = ReminderMessageParams(
                                                amountPaise = detail.outstandingPaise,
                                                remainingPaise = detail.outstandingPaise,
                                                label = "SplitMate expenses"
                                            )
                                        )
                                        when (
                                            WhatsAppHelper.launchWhatsAppReminder(
                                                context = context,
                                                phoneNumber = detail.person.phoneNumber,
                                                message = msg
                                            )
                                        ) {
                                            WhatsAppLaunchResult.Launched -> {
                                                viewModel.recordReminderAttempt(detail.outstandingPaise)
                                                scope.launch {
                                                    snackbarHostState.showSnackbar(
                                                        "WhatsApp opened. Review and tap Send."
                                                    )
                                                }
                                            }
                                            WhatsAppLaunchResult.InvalidPhoneNumber -> scope.launch {
                                                snackbarHostState.showSnackbar("Add a valid phone number first")
                                            }
                                            WhatsAppLaunchResult.WhatsAppNotAvailable -> scope.launch {
                                                snackbarHostState.showSnackbar("WhatsApp is not installed")
                                            }
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.Send, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Send Reminder")
                                }

                                OutlinedButton(
                                    onClick = { onRequestPayment(detail.person.id) },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.AccountBalanceWallet, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Request Payment")
                                }
                            }
                        }
                    }
                }
            }

            // Expense History for this Person
            item {
                Text(
                    text = "Shared Expenses (${detail.relatedExpenses.size})",
                    style = MaterialTheme.typography.titleLarge
                )
            }

            if (detail.relatedExpenses.isEmpty()) {
                item {
                    Text(
                        text = "No expenses recorded with ${detail.person.name} yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                items(detail.relatedExpenses, key = { "exp_${it.expense.id}" }) { item ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onExpenseClick(item.expense.id) },
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.expense.label, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    DateUtils.formatDate(item.expense.date),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    "Share: ${MoneyCalculator.formatRupees(item.participant.shareAmountPaise, symbol)} · Paid: ${
                                        MoneyCalculator.formatRupees(item.participant.paidAmountPaise, symbol)
                                    }",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    MoneyCalculator.formatRupees(item.participant.remainingPaise, symbol),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                PaymentStatusBadge(status = item.participant.paymentStatus)
                            }
                        }
                    }
                }
            }

            // Personal Expenses Paid by this Person (I should repay)
            if (detail.repayExpenses.isNotEmpty()) {
                item {
                    Text(
                        text = "Personal Expenses to Repay (${detail.repayExpenses.size})",
                        style = MaterialTheme.typography.titleLarge
                    )
                }
                items(detail.repayExpenses, key = { "repay_${it.expense.id}" }) { item ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onExpenseClick(item.expense.id) },
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.expense.label, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    DateUtils.formatDate(item.expense.date),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    "Total: ${MoneyCalculator.formatRupees(item.expense.totalAmountPaise, symbol)} · Repaid: ${
                                        MoneyCalculator.formatRupees(item.expense.repaidAmountPaise, symbol)
                                    }",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    MoneyCalculator.formatRupees(item.expense.remainingRepaymentPaise, symbol),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                item.overallPaymentStatus?.let { PaymentStatusBadge(status = it) }
                            }
                        }
                    }
                }
            }

            // Payment History
            if (detail.payments.isNotEmpty()) {
                item {
                    Text(
                        text = "Payment Records (${detail.payments.size})",
                        style = MaterialTheme.typography.titleLarge
                    )
                }
                items(detail.payments, key = { "pay_${it.payment.id}" }) { pay ->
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
                                    text = "${pay.expense?.label ?: "Expense"} · ${pay.payment.paymentMethod.label}",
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
        }
    }
}
