package com.splitmate.app.ui.addexpense

import android.Manifest
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.splitmate.app.data.integration.ContactPickResult
import com.splitmate.app.data.integration.ContactPickerHelper
import com.splitmate.app.data.notification.PendingExpenseNotificationHelper
import com.splitmate.app.domain.model.ExpenseType
import com.splitmate.app.domain.util.DateUtils
import com.splitmate.app.domain.util.MoneyCalculator
import com.splitmate.app.ui.components.PersonAvatar
import com.splitmate.app.ui.components.PersonFormDialog
import com.splitmate.app.ui.theme.StitchPrimaryBright
import com.splitmate.app.ui.theme.StitchSecondaryContainer
import com.splitmate.app.ui.theme.StitchSurfaceLowLight
import java.util.Locale

private val quickCategoryPills = listOf(
    "🍒" to "Groceries",
    "🍽️" to "Dinner",
    "🎬" to "Movie ticket",
    "🛒" to "Shopping",
    "🚕" to "Travel",
    "🧾" to "Bills"
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddEditExpenseScreen(
    onBack: () -> Unit,
    onSaved: (expenseId: Long, autoRemind: Boolean) -> Unit,
    viewModel: AddEditExpenseViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var showDatePicker by remember { mutableStateOf(false) }
    var showAddPersonDialog by remember { mutableStateOf(false) }
    var showPermissionRationale by remember { mutableStateOf(false) }
    var hasNotificationPermission by remember {
        mutableStateOf(PendingExpenseNotificationHelper.hasNotificationPermission(context))
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotificationPermission = granted || PendingExpenseNotificationHelper.hasNotificationPermission(context)
    }

    val contactPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        when (val picked = ContactPickerHelper.readPickedContact(context, result.data?.data)) {
            is ContactPickResult.Success -> {
                viewModel.addOrSelectContact(picked.contact.name, picked.contact.phoneNumber, null)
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
                "Contact permission was denied. You can still add contacts manually.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is AddEditExpenseEvent.Saved -> onSaved(event.expenseId, event.autoRemind)
            }
        }
    }

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = state.dateMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    datePickerState.selectedDateMillis?.let { viewModel.onDateSelected(it) }
                    showDatePicker = false
                }) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("Cancel") }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    if (showAddPersonDialog) {
        PersonFormDialog(
            title = "Add Contact",
            onPickFromContacts = {
                showAddPersonDialog = false
                contactPickerLauncher.launch(ContactPickerHelper.createPhonePickerIntent())
            },
            onSave = { name, phone, upi ->
                viewModel.addOrSelectContact(name, phone, upi)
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
                    "SplitMate needs temporary access to read the contact phone number you selected so you can split expenses or send WhatsApp reminders."
                )
            },
            confirmButton = {
                Button(onClick = {
                    showPermissionRationale = false
                    permissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                }) {
                    Text("Allow")
                }
            },
            dismissButton = {
                TextButton(onClick = { showPermissionRationale = false }) {
                    Text("Add Manually")
                }
            }
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                title = {
                    Text(
                        text = if (state.isEditMode) "Edit Expense" else "Add Expense",
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { showDatePicker = true }) {
                        Icon(Icons.Default.CalendarToday, contentDescription = "Select Date")
                    }
                }
            )
        },
        bottomBar = {
            if (!state.isLoading) {
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    shadowElevation = 6.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (state.expenseType != ExpenseType.PERSONAL || state.personalPaidByOther) {
                            OutlinedButton(
                                onClick = { showAddPersonDialog = true },
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.5.dp, StitchPrimaryBright),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp)
                            ) {
                                Text(
                                    text = "Add Friends",
                                    color = StitchPrimaryBright,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                        Button(
                            onClick = viewModel::saveExpense,
                            enabled = !state.isSaving,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = StitchPrimaryBright,
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .weight(1.3f)
                                .height(50.dp)
                        ) {
                            if (state.isSaving) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = Color.White
                                )
                            } else {
                                Text(
                                    text = if (state.isEditMode) "Update Expense" else "Save Expense",
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }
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

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Stitch Category Quick-Pick Pills
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Quick Label",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        quickCategoryPills.forEach { (emoji, title) ->
                            val selected = state.label.equals(title, ignoreCase = true)
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surface
                                },
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier.clickable { viewModel.onLabelChange(title) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(emoji)
                                    Text(
                                        text = title,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Core Inputs Card (Label, Total Amount, Date, Description)
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedTextField(
                            value = state.label,
                            onValueChange = viewModel::onLabelChange,
                            label = { Text("Expense Label *") },
                            placeholder = { Text("e.g., Dinner, Movie ticket, Shopping") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )

                        OutlinedTextField(
                            value = state.amountInput,
                            onValueChange = viewModel::onAmountChange,
                            label = { Text("Total Amount (${state.currencySymbol}) *") },
                            placeholder = { Text("0.00") },
                            prefix = {
                                Text(
                                    "${state.currencySymbol} ",
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = { showDatePicker = true },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    Icons.Default.CalendarToday,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Date: ${DateUtils.formatDate(state.dateMillis)}")
                            }
                        }

                        OutlinedTextField(
                            value = state.description,
                            onValueChange = viewModel::onDescriptionChange,
                            label = { Text("Description (optional)") },
                            placeholder = { Text("Type expense description...") },
                            minLines = 2,
                            maxLines = 3,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            // Expense Type Selector (Personal, Split Expense, I paid for someone)
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Expense Type *",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ExpenseTypeOptionCard(
                            title = "Personal",
                            subtitle = "Only yours",
                            icon = Icons.Default.Person,
                            selected = state.expenseType == ExpenseType.PERSONAL,
                            onClick = { viewModel.onExpenseTypeSelected(ExpenseType.PERSONAL) },
                            modifier = Modifier.weight(1f)
                        )
                        ExpenseTypeOptionCard(
                            title = "Split Expense",
                            subtitle = "Group split",
                            icon = Icons.Default.Group,
                            selected = state.expenseType == ExpenseType.SPLIT,
                            onClick = { viewModel.onExpenseTypeSelected(ExpenseType.SPLIT) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    ExpenseTypeOptionCard(
                        title = "I paid for someone",
                        subtitle = "Full amount is owed by 1 person (no split)",
                        icon = Icons.Default.SwapHoriz,
                        selected = state.expenseType == ExpenseType.PAID_FOR_SOMEONE,
                        onClick = { viewModel.onExpenseTypeSelected(ExpenseType.PAID_FOR_SOMEONE) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // Conditional Section: Personal Expense Payer (My own money vs Someone spent - I should repay)
            if (state.expenseType == ExpenseType.PERSONAL) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(22.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "Who spent this money?",
                                style = MaterialTheme.typography.titleMedium
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilterChip(
                                    selected = !state.personalPaidByOther,
                                    onClick = { viewModel.onPersonalPaidByOtherChange(false) },
                                    label = { Text("My own money") },
                                    leadingIcon = if (!state.personalPaidByOther) {
                                        { Icon(Icons.Default.Check, null, Modifier.size(16.dp)) }
                                    } else null,
                                    modifier = Modifier.weight(1f)
                                )
                                FilterChip(
                                    selected = state.personalPaidByOther,
                                    onClick = { viewModel.onPersonalPaidByOtherChange(true) },
                                    label = { Text("Someone spent (I repay)") },
                                    leadingIcon = if (state.personalPaidByOther) {
                                        { Icon(Icons.Default.Check, null, Modifier.size(16.dp)) }
                                    } else null,
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            if (!state.personalPaidByOther) {
                                Text(
                                    text = "Added directly to your personal expenses. No repayment or reminder needed.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Who spent for you? *",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Row {
                                        IconButton(onClick = {
                                            contactPickerLauncher.launch(ContactPickerHelper.createPhonePickerIntent())
                                        }) {
                                            Icon(Icons.Default.Contacts, contentDescription = "Pick from Contacts")
                                        }
                                        IconButton(onClick = { showAddPersonDialog = true }) {
                                            Icon(Icons.Default.PersonAdd, contentDescription = "Add Contact")
                                        }
                                    }
                                }

                                if (state.availablePeople.isEmpty()) {
                                    OutlinedButton(
                                        onClick = { showAddPersonDialog = true },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(Icons.Default.PersonAdd, contentDescription = null)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Add or Pick Who Paid")
                                    }
                                } else {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        state.availablePeople.forEach { person ->
                                            val selected = state.personalPaidByPerson?.id == person.id
                                            FilterChip(
                                                selected = selected,
                                                onClick = { viewModel.selectPersonalPaidByPerson(person) },
                                                label = { Text(person.name) },
                                                leadingIcon = if (selected) {
                                                    { Icon(Icons.Default.Check, null, Modifier.size(16.dp)) }
                                                } else null
                                            )
                                        }
                                    }
                                }

                                val lender = state.personalPaidByPerson
                                val amountPaise = state.parsedTotalPaise ?: 0L
                                if (lender != null && amountPaise > 0L) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.secondaryContainer,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = "Counted in Personal Expenses. You need to repay ${
                                                MoneyCalculator.formatRupees(amountPaise, state.currencySymbol)
                                            } to ${lender.name} — SplitMate will remind you every 5 days until Paid.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.padding(12.dp)
                                        )
                                    }
                                }

                                if (!hasNotificationPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 8.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "Allow notifications to receive 5-day repayment alerts",
                                                style = MaterialTheme.typography.bodySmall,
                                                modifier = Modifier.weight(1f)
                                            )
                                            TextButton(
                                                onClick = {
                                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                                }
                                            ) {
                                                Text("Allow")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Conditional Section: Split Expense (Stitch Unequal & Percentage Split Designs!)
            if (state.expenseType == ExpenseType.SPLIT) {
                item {
                    val totalPaise = state.parsedTotalPaise ?: 0L
                    val allocatedPaise = state.allocatedPaise
                    val remainingPaise = (totalPaise - allocatedPaise).coerceAtLeast(0L)
                    val progress = if (totalPaise <= 0L) 0f else (allocatedPaise.toFloat() / totalPaise.toFloat()).coerceIn(0f, 1f)
                    val isBalanced = totalPaise > 0L && allocatedPaise == totalPaise

                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        // Stitch Allocation Health Card
                        if (state.selectedParticipants.isNotEmpty() && totalPaise > 0L) {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(22.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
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
                                        Column {
                                            Text(
                                                text = "Total Expense",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Text(
                                                text = MoneyCalculator.formatRupees(totalPaise, state.currencySymbol),
                                                style = MaterialTheme.typography.headlineMedium,
                                                fontWeight = FontWeight.ExtraBold
                                            )
                                        }
                                        Column(horizontalAlignment = Alignment.End) {
                                            Surface(
                                                shape = RoundedCornerShape(999.dp),
                                                color = if (isBalanced) {
                                                    MaterialTheme.colorScheme.primaryContainer
                                                } else {
                                                    StitchSecondaryContainer.copy(alpha = 0.25f)
                                                }
                                            ) {
                                                Text(
                                                    text = if (isBalanced) {
                                                        "Balanced!"
                                                    } else if (allocatedPaise > totalPaise) {
                                                        "Over by ${MoneyCalculator.formatRupees(allocatedPaise - totalPaise, state.currencySymbol)}"
                                                    } else {
                                                        "${MoneyCalculator.formatRupees(remainingPaise, state.currencySymbol)} Left"
                                                    },
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (isBalanced) {
                                                        MaterialTheme.colorScheme.onPrimaryContainer
                                                    } else {
                                                        MaterialTheme.colorScheme.secondary
                                                    },
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                                )
                                            }
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                text = "${String.format(Locale.getDefault(), "%.1f", state.allocatedPercent)}% Allocated",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }

                                    LinearProgressIndicator(
                                        progress = { progress },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(8.dp)
                                            .clip(RoundedCornerShape(999.dp)),
                                        color = StitchPrimaryBright,
                                        trackColor = MaterialTheme.colorScheme.surfaceVariant
                                    )

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "Assigned: ${MoneyCalculator.formatRupees(allocatedPaise, state.currencySymbol)}",
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                        Text(
                                            text = "Owed to you: ${
                                                MoneyCalculator.formatRupees(state.amountOwedToUserPreviewPaise, state.currencySymbol)
                                            }",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }

                        // Stitch Split Mode Selector Tabs (Equally | Exact (₹) | Percent (%))
                        Surface(
                            color = StitchSurfaceLowLight,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(4.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                SplitUiMode.entries.forEach { mode ->
                                    val selected = state.splitUiMode == mode
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (selected) MaterialTheme.colorScheme.surface else Color.Transparent,
                                        shadowElevation = if (selected) 2.dp else 0.dp,
                                        modifier = Modifier
                                            .weight(1f)
                                            .clickable { viewModel.onSplitUiModeSelected(mode) }
                                    ) {
                                        Box(
                                            modifier = Modifier.padding(vertical = 10.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = mode.label,
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                color = if (selected) {
                                                    MaterialTheme.colorScheme.primary
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Participant Selection Card
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(22.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Split With (${state.selectedParticipants.size + 1} people)",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Row {
                                        IconButton(onClick = {
                                            contactPickerLauncher.launch(ContactPickerHelper.createPhonePickerIntent())
                                        }) {
                                            Icon(Icons.Default.Contacts, contentDescription = "Pick from Contacts")
                                        }
                                        IconButton(onClick = { showAddPersonDialog = true }) {
                                            Icon(Icons.Default.PersonAdd, contentDescription = "Add Contact")
                                        }
                                    }
                                }

                                if (state.availablePeople.isEmpty()) {
                                    Text(
                                        text = "No saved contacts yet. Tap Add Friends below or the contact icon above.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        state.availablePeople.forEach { person ->
                                            val isSelected = state.selectedParticipants.any { it.person.id == person.id }
                                            FilterChip(
                                                selected = isSelected,
                                                onClick = { viewModel.toggleSplitParticipant(person) },
                                                label = { Text(person.name) },
                                                leadingIcon = if (isSelected) {
                                                    { Icon(Icons.Default.Check, null, Modifier.size(16.dp)) }
                                                } else null
                                            )
                                        }
                                    }
                                }

                                if (state.selectedParticipants.isNotEmpty()) {
                                    HorizontalDivider()

                                    if (state.splitUiMode != SplitUiMode.EQUALLY) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.End
                                        ) {
                                            TextButton(onClick = viewModel::distributeRemainderEvenly) {
                                                Icon(Icons.Default.AutoFixHigh, null, Modifier.size(16.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text(
                                                    if (state.splitUiMode == SplitUiMode.PERCENT) {
                                                        "Distribute Remaining %"
                                                    } else {
                                                        "Split Remainder Evenly"
                                                    }
                                                )
                                            }
                                        }
                                    }

                                    when (state.splitUiMode) {
                                        SplitUiMode.EQUALLY -> {
                                            state.equalSplitShares.forEachIndexed { idx, (name, share) ->
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                                    ) {
                                                        PersonAvatar(name = name, size = 34.dp)
                                                        Text(
                                                            text = if (idx == 0) "$name (You)" else name,
                                                            style = MaterialTheme.typography.bodyMedium,
                                                            fontWeight = FontWeight.SemiBold
                                                        )
                                                    }
                                                    Text(
                                                        text = MoneyCalculator.formatRupees(share, state.currencySymbol),
                                                        style = MaterialTheme.typography.titleMedium,
                                                        fontWeight = FontWeight.Bold,
                                                        color = MaterialTheme.colorScheme.primary
                                                    )
                                                }
                                            }
                                        }

                                        SplitUiMode.EXACT -> {
                                            ParticipantSplitInputRow(
                                                name = state.userDisplayName,
                                                badge = "You",
                                                subtitle = "Paid full bill",
                                                inputValue = state.userCustomAmountInput,
                                                prefix = state.currencySymbol,
                                                suffix = null,
                                                onValueChange = viewModel::onUserCustomAmountChange,
                                                quickIncrements = listOf(
                                                    "+₹50" to { viewModel.incrementParticipantAmount(null, 5000L) },
                                                    "+₹100" to { viewModel.incrementParticipantAmount(null, 10000L) },
                                                    "+₹200" to { viewModel.incrementParticipantAmount(null, 20000L) }
                                                )
                                            )
                                            state.selectedParticipants.forEach { sel ->
                                                ParticipantSplitInputRow(
                                                    name = sel.person.name,
                                                    badge = null,
                                                    subtitle = "Owes you",
                                                    inputValue = sel.customAmountInput,
                                                    prefix = state.currencySymbol,
                                                    suffix = null,
                                                    onValueChange = {
                                                        viewModel.onParticipantCustomAmountChange(sel.person.id, it)
                                                    },
                                                    quickIncrements = listOf(
                                                        "+₹50" to { viewModel.incrementParticipantAmount(sel.person.id, 5000L) },
                                                        "+₹100" to { viewModel.incrementParticipantAmount(sel.person.id, 10000L) },
                                                        "+₹200" to { viewModel.incrementParticipantAmount(sel.person.id, 20000L) }
                                                    )
                                                )
                                            }
                                        }

                                        SplitUiMode.PERCENT -> {
                                            val computed = if (totalPaise > 0L) {
                                                state.computePercentPaiseShares(totalPaise)
                                            } else null
                                            ParticipantSplitInputRow(
                                                name = state.userDisplayName,
                                                badge = "You",
                                                subtitle = computed?.firstOrNull()?.let {
                                                    MoneyCalculator.formatRupees(it, state.currencySymbol)
                                                } ?: "Your share",
                                                inputValue = state.userPercentInput,
                                                prefix = null,
                                                suffix = "%",
                                                onValueChange = viewModel::onUserPercentChange,
                                                quickIncrements = listOf(
                                                    "+5%" to { viewModel.incrementParticipantPercent(null, 500L) },
                                                    "+10%" to { viewModel.incrementParticipantPercent(null, 1000L) },
                                                    "+15%" to { viewModel.incrementParticipantPercent(null, 1500L) }
                                                )
                                            )
                                            state.selectedParticipants.forEachIndexed { idx, sel ->
                                                ParticipantSplitInputRow(
                                                    name = sel.person.name,
                                                    badge = null,
                                                    subtitle = computed?.getOrNull(idx + 1)?.let {
                                                        MoneyCalculator.formatRupees(it, state.currencySymbol)
                                                    } ?: "Owes you",
                                                    inputValue = sel.percentInput,
                                                    prefix = null,
                                                    suffix = "%",
                                                    onValueChange = {
                                                        viewModel.onParticipantPercentChange(sel.person.id, it)
                                                    },
                                                    quickIncrements = listOf(
                                                        "+5%" to { viewModel.incrementParticipantPercent(sel.person.id, 500L) },
                                                        "+10%" to { viewModel.incrementParticipantPercent(sel.person.id, 1000L) },
                                                        "+15%" to { viewModel.incrementParticipantPercent(sel.person.id, 1500L) }
                                                    )
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Conditional Section: I Paid for Someone
            if (state.expenseType == ExpenseType.PAID_FOR_SOMEONE) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(22.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Who did you pay for? *",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Row {
                                    IconButton(onClick = {
                                        contactPickerLauncher.launch(ContactPickerHelper.createPhonePickerIntent())
                                    }) {
                                        Icon(Icons.Default.Contacts, contentDescription = "Pick from Contacts")
                                    }
                                    IconButton(onClick = { showAddPersonDialog = true }) {
                                        Icon(Icons.Default.PersonAdd, contentDescription = "Add Contact")
                                    }
                                }
                            }

                            if (state.availablePeople.isEmpty()) {
                                OutlinedButton(
                                    onClick = { showAddPersonDialog = true },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Default.PersonAdd, contentDescription = null)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Add or Pick a Person")
                                }
                            } else {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    state.availablePeople.forEach { person ->
                                        val selected = state.paidForPerson?.id == person.id
                                        FilterChip(
                                            selected = selected,
                                            onClick = { viewModel.selectPaidForPerson(person) },
                                            label = { Text(person.name) },
                                            leadingIcon = if (selected) {
                                                { Icon(Icons.Default.Check, null, Modifier.size(16.dp)) }
                                            } else null
                                        )
                                    }
                                }
                            }

                            val target = state.paidForPerson
                            val amountPaise = state.parsedTotalPaise ?: 0L
                            if (target != null && amountPaise > 0L) {
                                Surface(
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "${target.name} will owe you ${
                                            MoneyCalculator.formatRupees(amountPaise, state.currencySymbol)
                                        } (full amount).",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(12.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Auto-open WhatsApp switch for new shared expenses
            if (!state.isEditMode && state.expenseType != ExpenseType.PERSONAL) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Open WhatsApp reminder on save",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = "Automatically opens WhatsApp once with the split amount",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            androidx.compose.material3.Switch(
                                checked = state.autoOpenWhatsApp,
                                onCheckedChange = viewModel::onAutoOpenWhatsAppChange
                            )
                        }
                    }
                }
            }

            // Validation Error Banner
            if (state.validationError != null) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = state.validationError!!,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ParticipantSplitInputRow(
    name: String,
    badge: String?,
    subtitle: String,
    inputValue: String,
    prefix: String?,
    suffix: String?,
    onValueChange: (String) -> Unit,
    quickIncrements: List<Pair<String, () -> Unit>>
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                PersonAvatar(name = name, size = 38.dp)
                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(name, style = MaterialTheme.typography.titleMedium)
                        if (badge != null) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = badge,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            OutlinedTextField(
                value = inputValue,
                onValueChange = onValueChange,
                prefix = prefix?.let { { Text(it) } },
                suffix = suffix?.let { { Text(it) } },
                placeholder = { Text("0") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.width(120.dp)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            quickIncrements.forEach { (chipLabel, onClick) ->
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .padding(start = 6.dp)
                        .clickable(onClick = onClick)
                ) {
                    Text(
                        text = chipLabel,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ExpenseTypeOptionCard(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        )
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (selected) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (selected) {
                        MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
        }
    }
}
