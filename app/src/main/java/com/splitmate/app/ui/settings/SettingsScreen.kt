package com.splitmate.app.ui.settings

import android.Manifest
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.splitmate.app.data.integration.ReminderMessageParams
import com.splitmate.app.data.integration.UpiHelper
import com.splitmate.app.data.integration.WhatsAppHelper
import com.splitmate.app.data.notification.PendingExpenseNotificationHelper
import com.splitmate.app.domain.model.DefaultDateOption
import com.splitmate.app.domain.model.ThemePreference
import com.splitmate.app.domain.util.DateUtils
import com.splitmate.app.ui.components.ConfirmActionDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val pendingExpensesCount by viewModel.pendingExpensesCount.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var hasNotificationPermission by remember {
        mutableStateOf(PendingExpenseNotificationHelper.hasNotificationPermission(context))
    }
    var pendingSendAfterPermission by remember { mutableStateOf(false) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotificationPermission = granted || PendingExpenseNotificationHelper.hasNotificationPermission(context)
        if (granted) {
            if (pendingSendAfterPermission) {
                pendingSendAfterPermission = false
                viewModel.sendPendingReminderNotificationsNow()
            } else {
                viewModel.updatePendingRemindersEnabled(true)
            }
        } else {
            pendingSendAfterPermission = false
            Toast.makeText(
                context,
                "Notification permission is required for 5-day reminders",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasNotificationPermission = PendingExpenseNotificationHelper.hasNotificationPermission(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var displayName by remember(prefs.userDisplayName) { mutableStateOf(prefs.userDisplayName) }
    var upiId by remember(prefs.userUpiId) { mutableStateOf(prefs.userUpiId) }
    var template by remember(prefs.whatsappTemplate) { mutableStateOf(prefs.whatsappTemplate) }
    var showClearConfirm by remember { mutableStateOf(false) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    val csv = viewModel.generateCsvExport()
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(csv.toByteArray(Charsets.UTF_8))
                        } ?: error("Could not open output stream")
                    }
                }.onSuccess {
                    snackbarHostState.showSnackbar("Exported SplitMate data to CSV")
                }.onFailure { err ->
                    snackbarHostState.showSnackbar(err.message ?: "Export failed")
                }
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use {
                            it.readText()
                        } ?: error("Could not read selected file")
                    }
                }.onSuccess { content ->
                    viewModel.importCsvData(content)
                }.onFailure { err ->
                    snackbarHostState.showSnackbar(err.message ?: "Could not open file")
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is SettingsEvent.Message -> snackbarHostState.showSnackbar(event.text)
            }
        }
    }

    if (showClearConfirm) {
        ConfirmActionDialog(
            title = "Clear All Data?",
            message = "This will permanently delete all expenses, participants, payment records, contacts, and reminder logs from this device. Export a CSV backup first if needed.",
            confirmLabel = "Delete Everything",
            isDestructive = true,
            onConfirm = {
                showClearConfirm = false
                viewModel.clearAllData()
            },
            onDismiss = { showClearConfirm = false }
        )
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Text(
                    text = "Settings",
                    style = MaterialTheme.typography.headlineMedium
                )
            }

            // Profile & UPI
            item {
                SettingsSectionCard(title = "UPI Payment Settings") {
                    Surface(
                        color = if (prefs.userUpiId.isNotBlank() && prefs.upiRequestsEnabled) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = if (prefs.userUpiId.isNotBlank()) {
                                    "Saved UPI ID: ${prefs.userUpiId}"
                                } else {
                                    "Saved UPI ID: Not configured"
                                },
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = if (prefs.upiRequestsEnabled) {
                                    "UPI payment requests via WhatsApp are enabled"
                                } else {
                                    "UPI payment requests are currently disabled"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    OutlinedTextField(
                        value = displayName,
                        onValueChange = { displayName = it },
                        label = { Text("Account Holder Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = { viewModel.updateDisplayName(displayName) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Save Name")
                    }

                    val isUpiInvalid = upiId.isNotBlank() && !UpiHelper.isValidUpiId(upiId)
                    OutlinedTextField(
                        value = upiId,
                        onValueChange = { upiId = it },
                        label = { Text("Your UPI ID") },
                        placeholder = { Text("username@okaxis") },
                        isError = isUpiInvalid,
                        supportingText = {
                            if (isUpiInvalid) {
                                Text("Invalid UPI ID format. Use username@bank")
                            } else {
                                Text("Included in payment links sent to debtors via WhatsApp")
                            }
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            viewModel.updateUpiSettings(
                                upiId = upiId,
                                displayName = displayName,
                                enabled = prefs.upiRequestsEnabled
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (prefs.userUpiId.isBlank()) "Save UPI ID" else "Update UPI ID")
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Enable UPI Payment Requests",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "Allow generating upi://pay links for WhatsApp requests",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        androidx.compose.material3.Switch(
                            checked = prefs.upiRequestsEnabled,
                            onCheckedChange = viewModel::updateUpiRequestsEnabled
                        )
                    }

                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Default Currency", style = MaterialTheme.typography.bodyMedium)
                            Text("INR (₹)", style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            }

            // 5-Day Pending Expense Reminder Notifications
            item {
                SettingsSectionCard(title = "Pending Expense Notifications") {
                    Surface(
                        color = if (prefs.pendingRemindersEnabled && hasNotificationPermission) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = when {
                                    !prefs.pendingRemindersEnabled -> "Reminder notifications paused"
                                    !hasNotificationPermission -> "Notification permission needed"
                                    else -> "Active · Every ${prefs.pendingReminderIntervalDays} days per pending expense"
                                },
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "$pendingExpensesCount unpaid or partially paid expense(s) currently tracked.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Remind every ${prefs.pendingReminderIntervalDays} days",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "Notify for each pending shared expense every ${prefs.pendingReminderIntervalDays} days until settled",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = prefs.pendingRemindersEnabled,
                            onCheckedChange = { checked ->
                                if (checked && !hasNotificationPermission &&
                                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                                ) {
                                    pendingSendAfterPermission = false
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    viewModel.updatePendingRemindersEnabled(checked)
                                }
                            }
                        )
                    }

                    if (!hasNotificationPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        OutlinedButton(
                            onClick = {
                                pendingSendAfterPermission = false
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.NotificationsActive, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Allow Notification Permission")
                        }
                    }

                    Text("Reminder Frequency", style = MaterialTheme.typography.labelMedium)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(3, 5, 7, 10).forEach { days ->
                            FilterChip(
                                selected = prefs.pendingReminderIntervalDays == days,
                                onClick = { viewModel.updatePendingReminderIntervalDays(days) },
                                label = {
                                    Text(if (days == 5) "Every 5 days (Default)" else "Every $days days")
                                }
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            if (!hasNotificationPermission &&
                                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                            ) {
                                pendingSendAfterPermission = true
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                viewModel.sendPendingReminderNotificationsNow()
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.NotificationsActive, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Send Pending Reminder Now")
                    }
                }
            }

            // WhatsApp Reminder Template
            item {
                SettingsSectionCard(title = "WhatsApp Reminder Template") {
                    OutlinedTextField(
                        value = template,
                        onValueChange = { template = it },
                        label = { Text("Message Template") },
                        minLines = 3,
                        maxLines = 5,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text(
                        text = "Tap to insert placeholder:",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("{amount}", "{label}", "{description}", "{date}", "{remaining}").forEach { tag ->
                            AssistChip(
                                onClick = { template = "$template $tag".trimStart() },
                                label = { Text(tag) }
                            )
                        }
                    }

                    val preview = WhatsAppHelper.formatReminderMessage(
                        template = template,
                        params = ReminderMessageParams(
                            amountPaise = 25000L,
                            remainingPaise = 15000L,
                            label = "Movie ticket",
                            description = "IMAX evening show",
                            dateMillis = DateUtils.todayUtcMillis()
                        )
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text("Preview:", style = MaterialTheme.typography.labelMedium)
                            Text(preview, style = MaterialTheme.typography.bodyMedium)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { viewModel.resetWhatsappTemplate() },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Reset Default")
                        }
                        Button(
                            onClick = { viewModel.updateWhatsappTemplate(template) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Save Template")
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Auto-open WhatsApp on save",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "Opens WhatsApp once after adding a new shared expense",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        androidx.compose.material3.Switch(
                            checked = prefs.autoOpenWhatsAppOnSave,
                            onCheckedChange = viewModel::updateAutoOpenWhatsAppOnSave
                        )
                    }
                }
            }

            // Defaults & Theme
            item {
                SettingsSectionCard(title = "Preferences & Theme") {
                    Text("Default Expense Date", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DefaultDateOption.entries.forEach { option ->
                            FilterChip(
                                selected = prefs.defaultDateOption == option,
                                onClick = { viewModel.updateDefaultDateOption(option) },
                                label = { Text(option.label) }
                            )
                        }
                    }

                    Text("App Theme", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemePreference.entries.forEach { theme ->
                            FilterChip(
                                selected = prefs.themePreference == theme,
                                onClick = { viewModel.updateThemePreference(theme) },
                                label = { Text(theme.label) }
                            )
                        }
                    }
                }
            }

            // Backup & Data Management
            item {
                SettingsSectionCard(title = "Data Backup & Reset") {
                    OutlinedButton(
                        onClick = { exportLauncher.launch("splitmate_backup.csv") },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Download, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Export Data (CSV)")
                    }
                    OutlinedButton(
                        onClick = { importLauncher.launch(arrayOf("text/*", "text/csv", "text/comma-separated-values")) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Upload, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Import Data (CSV)")
                    }
                    Button(
                        onClick = { showClearConfirm = true },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.DeleteForever, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Clear All Data")
                    }
                }
            }

            // Privacy Notice
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "SplitMate stores all expenses, contacts, and payment records locally on your device. No financial data is uploaded to any server.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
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
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium
            )
            content()
        }
    }
}
