package com.splitmate.app.ui.people

import android.Manifest
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.splitmate.app.data.integration.ContactPickResult
import com.splitmate.app.data.integration.ContactPickerHelper
import com.splitmate.app.data.integration.ReminderMessageParams
import com.splitmate.app.data.integration.WhatsAppHelper
import com.splitmate.app.data.integration.WhatsAppLaunchResult
import com.splitmate.app.domain.util.MoneyCalculator
import com.splitmate.app.ui.components.EmptyStateCard
import com.splitmate.app.ui.components.PersonFormDialog
import kotlinx.coroutines.launch

@Composable
fun PeopleScreen(
    onPersonClick: (Long) -> Unit,
    onRequestPayment: (Long) -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: PeopleViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var showAddPersonDialog by remember { mutableStateOf(false) }
    var showPermissionRationale by remember { mutableStateOf(false) }

    val contactPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        when (val picked = ContactPickerHelper.readPickedContact(context, result.data?.data)) {
            is ContactPickResult.Success -> {
                viewModel.upsertPerson(picked.contact.name, picked.contact.phoneNumber, null)
            }
            ContactPickResult.PermissionRequired -> showPermissionRationale = true
            ContactPickResult.NoPhoneNumberFound -> {
                Toast.makeText(context, "Selected contact has no phone number", Toast.LENGTH_SHORT).show()
            }
            ContactPickResult.Cancelled -> Unit
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            contactPickerLauncher.launch(ContactPickerHelper.createPhonePickerIntent())
        } else {
            Toast.makeText(
                context,
                "Contact permission was denied. You can add people manually.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is PeopleEvent.Message -> snackbarHostState.showSnackbar(event.text)
            }
        }
    }

    if (showAddPersonDialog) {
        PersonFormDialog(
            title = "Add Person",
            onPickFromContacts = {
                showAddPersonDialog = false
                contactPickerLauncher.launch(ContactPickerHelper.createPhonePickerIntent())
            },
            onSave = { name, phone, upi ->
                viewModel.upsertPerson(name, phone, upi)
                showAddPersonDialog = false
            },
            onDismiss = { showAddPersonDialog = false }
        )
    }

    if (showPermissionRationale) {
        AlertDialog(
            onDismissRequest = { showPermissionRationale = false },
            title = { Text("Contacts Access Needed") },
            text = {
                Text(
                    "SplitMate needs permission to read the selected phone contact so you can save them for splits and WhatsApp reminders."
                )
            },
            confirmButton = {
                Button(onClick = {
                    showPermissionRationale = false
                    permissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                }) { Text("Allow") }
            },
            dismissButton = {
                TextButton(onClick = { showPermissionRationale = false }) { Text("Cancel") }
            }
        )
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) }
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

        val symbol = state.preferences.currencySymbol

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "People & Balances",
                        style = MaterialTheme.typography.headlineMedium
                    )
                    Text(
                        text = "Total owed across contacts: ${
                            MoneyCalculator.formatRupees(state.totalOutstandingPaise, symbol)
                        }",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            contactPickerLauncher.launch(ContactPickerHelper.createPhonePickerIntent())
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Contacts, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("From Contacts")
                    }
                    OutlinedButton(
                        onClick = { showAddPersonDialog = true },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.PersonAdd, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Add Manually")
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = state.searchQuery,
                    onValueChange = viewModel::onSearchQueryChange,
                    placeholder = { Text("Search people by name or phone") },
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    trailingIcon = {
                        if (state.searchQuery.isNotEmpty()) {
                            IconButton(onClick = { viewModel.onSearchQueryChange("") }) {
                                Icon(Icons.Default.Clear, contentDescription = "Clear")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (state.people.isEmpty()) {
                item {
                    EmptyStateCard(
                        icon = Icons.Default.Contacts,
                        title = "No contacts saved yet",
                        subtitle = "Pick friends from your phone contacts or add them manually to split expenses and send reminders.",
                        actionLabel = "Pick from Contacts",
                        onAction = {
                            contactPickerLauncher.launch(ContactPickerHelper.createPhonePickerIntent())
                        }
                    )
                }
            } else {
                items(state.people, key = { it.person.id }) { item ->
                    val person = item.person
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPersonClick(person.id) },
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
                                        text = person.name,
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    if (person.phoneNumber.isNotBlank()) {
                                        Text(
                                            text = person.phoneNumber,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (!person.upiId.isNullOrBlank()) {
                                        Text(
                                            text = "UPI: ${person.upiId}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    if (item.outstandingPaise > 0L) {
                                        Text(
                                            text = MoneyCalculator.formatRupees(item.outstandingPaise, symbol),
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = "${item.pendingExpenseCount} pending",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    } else {
                                        Surface(
                                            color = MaterialTheme.colorScheme.primaryContainer,
                                            shape = RoundedCornerShape(999.dp)
                                        ) {
                                            Text(
                                                text = "Settled",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            if (item.outstandingPaise > 0L) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            val message = WhatsAppHelper.formatReminderMessage(
                                                template = state.preferences.whatsappTemplate,
                                                params = ReminderMessageParams(
                                                    amountPaise = item.outstandingPaise,
                                                    remainingPaise = item.outstandingPaise,
                                                    label = "pending SplitMate expenses"
                                                )
                                            )
                                            when (
                                                WhatsAppHelper.launchWhatsAppReminder(
                                                    context = context,
                                                    phoneNumber = person.phoneNumber,
                                                    message = message
                                                )
                                            ) {
                                                WhatsAppLaunchResult.Launched -> {
                                                    viewModel.recordReminderAttempt(person.id, item.outstandingPaise)
                                                    scope.launch {
                                                        snackbarHostState.showSnackbar(
                                                            "WhatsApp opened. Review and tap Send."
                                                        )
                                                    }
                                                }
                                                WhatsAppLaunchResult.InvalidPhoneNumber -> scope.launch {
                                                    snackbarHostState.showSnackbar(
                                                        "Add a valid phone number for ${person.name}"
                                                    )
                                                }
                                                WhatsAppLaunchResult.WhatsAppNotAvailable -> scope.launch {
                                                    snackbarHostState.showSnackbar("WhatsApp is not installed")
                                                }
                                            }
                                        },
                                        modifier = Modifier.weight(1f),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.Send, null, Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Send Reminder", maxLines = 1)
                                    }

                                    OutlinedButton(
                                        onClick = { onRequestPayment(person.id) },
                                        modifier = Modifier.weight(1f),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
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
        }
    }
}
