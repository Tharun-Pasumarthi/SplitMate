package com.splitmate.app.ui.home

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PendingActions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.splitmate.app.data.notification.PendingExpenseNotificationHelper
import com.splitmate.app.domain.model.ExpenseType
import com.splitmate.app.domain.util.MoneyCalculator
import com.splitmate.app.ui.components.DonutSlice
import com.splitmate.app.ui.components.EmptyStateCard
import com.splitmate.app.ui.components.ExpenseBreakdownDonutChart
import com.splitmate.app.ui.components.ExpenseSummaryRowCard
import com.splitmate.app.ui.components.PersonAvatar
import com.splitmate.app.ui.theme.ChartPaidForSomeoneColor
import com.splitmate.app.ui.theme.ChartPersonalColor
import com.splitmate.app.ui.theme.ChartSettledColor
import com.splitmate.app.ui.theme.ChartSplitColor
import com.splitmate.app.ui.theme.StitchPrimaryBright

@Composable
fun HomeScreen(
    onAddExpense: () -> Unit,
    onViewHistory: () -> Unit,
    onViewPendingPayments: () -> Unit,
    onOpenPeopleReminders: () -> Unit,
    onOpenPeopleTab: () -> Unit,
    onExpenseClick: (Long) -> Unit,
    onPersonClick: (Long) -> Unit,
    viewModel: HomeViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val symbol = state.preferences.currencySymbol
    var showChartByType by remember { mutableStateOf(true) }
    val context = LocalContext.current
    var hasNotificationPermission by remember {
        mutableStateOf(PendingExpenseNotificationHelper.hasNotificationPermission(context))
    }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotificationPermission = granted || PendingExpenseNotificationHelper.hasNotificationPermission(context)
    }

    if (state.isLoading) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    val personalTypeTotal = state.recentExpenses
        .filter { it.expense.expenseType == ExpenseType.PERSONAL }
        .sumOf { it.expense.totalAmountPaise }
    val splitTypeTotal = state.recentExpenses
        .filter { it.expense.expenseType == ExpenseType.SPLIT }
        .sumOf { it.expense.totalAmountPaise }
    val paidForTypeTotal = state.recentExpenses
        .filter { it.expense.expenseType == ExpenseType.PAID_FOR_SOMEONE }
        .sumOf { it.expense.totalAmountPaise }

    val donutSlices = if (showChartByType) {
        listOf(
            DonutSlice("Personal", state.summary.personalExpensesPaise, ChartPersonalColor),
            DonutSlice("Pending Owed", state.summary.totalOutstandingPaise, ChartPaidForSomeoneColor),
            DonutSlice("Received Back", state.summary.totalReceivedPaise, ChartSettledColor)
        )
    } else {
        listOf(
            DonutSlice("Personal", personalTypeTotal, ChartPersonalColor),
            DonutSlice("Split Bills", splitTypeTotal, ChartSplitColor),
            DonutSlice("Paid for Someone", paidForTypeTotal, ChartPaidForSomeoneColor)
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Stitch User Greeting Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    PersonAvatar(
                        name = state.preferences.userDisplayName,
                        size = 46.dp,
                        backgroundColor = Color(0xFFFFE3CA)
                    )
                    Column {
                        Text(
                            text = "Welcome Back!",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = state.preferences.userDisplayName,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(onClick = onViewPendingPayments),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Notifications,
                        contentDescription = "Pending Payments",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                    if (state.summary.pendingPaymentsCount > 0) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 8.dp, end = 8.dp)
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFEA384D))
                        )
                    }
                }
            }
        }

        val hasPendingNotificationExpense = state.summary.pendingPaymentsCount > 0 ||
            state.recentExpenses.any {
                it.expense.expenseType == ExpenseType.PERSONAL &&
                    it.expense.personalPaidByOther &&
                    it.expense.remainingRepaymentPaise > 0L
            }
        if (hasPendingNotificationExpense &&
            state.preferences.pendingRemindersEnabled &&
            !hasNotificationPermission &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        ) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "5-Day Pending Expense Alerts",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Allow notifications so SplitMate reminds you every ${state.preferences.pendingReminderIntervalDays} days.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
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

        // Stitch Total Expense Overview Card with Donut Chart + Real DB Totals
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Total Expenses",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.clickable { showChartByType = !showChartByType }
                        ) {
                            Text(
                                text = if (showChartByType) "Balance View" else "Recent View",
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = MoneyCalculator.formatRupees(state.summary.totalExpensesPaise, symbol),
                            style = MaterialTheme.typography.headlineLarge,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "Outstanding ${
                                MoneyCalculator.formatRupees(state.summary.totalOutstandingPaise, symbol)
                            }",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(bottom = 3.dp)
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        ExpenseBreakdownDonutChart(slices = donutSlices)

                        Spacer(modifier = Modifier.width(16.dp))

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            donutSlices.forEach { slice ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(11.dp)
                                            .clip(CircleShape)
                                            .border(2.5.dp, slice.color, CircleShape)
                                    )
                                    Text(
                                        text = MoneyCalculator.formatRupees(slice.amountPaise, symbol),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = slice.label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // All 6 Required Dashboard Metrics Cards (Real DB calculations)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    DashboardMetricCard(
                        title = "Personal Expenses",
                        value = MoneyCalculator.formatRupees(state.summary.personalExpensesPaise, symbol),
                        subtitle = "Yours + split shares",
                        modifier = Modifier.weight(1f)
                    )
                    DashboardMetricCard(
                        title = "Owed to Me",
                        value = MoneyCalculator.formatRupees(state.summary.totalOwedToMePaise, symbol),
                        subtitle = "Total shared & lent",
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    DashboardMetricCard(
                        title = "Paid Back / Received",
                        value = MoneyCalculator.formatRupees(state.summary.totalReceivedPaise, symbol),
                        subtitle = "Recorded settlements",
                        modifier = Modifier.weight(1f)
                    )
                    DashboardMetricCard(
                        title = "Pending Payments",
                        value = "${state.summary.pendingPaymentsCount}",
                        subtitle = "Tap to review",
                        onClick = onViewPendingPayments,
                        highlight = state.summary.pendingPaymentsCount > 0,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Stitch Friends Quick Row ("Add Friends")
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Friends & Balances",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFFCE3C8))
                            .clickable(onClick = onOpenPeopleTab),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "Add Friends",
                            tint = Color(0xFF8C521F)
                        )
                    }

                    state.pendingPeople.forEach { personWithBalance ->
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.clickable {
                                onPersonClick(personWithBalance.person.id)
                            }
                        ) {
                            PersonAvatar(name = personWithBalance.person.name, size = 44.dp)
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = MoneyCalculator.formatRupees(
                                    personWithBalance.outstandingPaise,
                                    symbol
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }

        // Stitch Primary CTA Banner Card ("Split Bills & Track Expenses")
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Split Bills & Track Who Owes You",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Button(
                        onClick = onAddExpense,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = StitchPrimaryBright,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(0.75f)
                    ) {
                        Text("+ Add Expense", fontWeight = FontWeight.SemiBold)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        QuickActionTile(
                            icon = Icons.Default.History,
                            label = "History",
                            onClick = onViewHistory,
                            modifier = Modifier.weight(1f)
                        )
                        QuickActionTile(
                            icon = Icons.Default.PendingActions,
                            label = "Pending",
                            onClick = onViewPendingPayments,
                            modifier = Modifier.weight(1f)
                        )
                        QuickActionTile(
                            icon = Icons.Default.NotificationsActive,
                            label = "Remind",
                            onClick = onOpenPeopleReminders,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // Recent Expenses Section
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Recent Expenses",
                    style = MaterialTheme.typography.titleLarge
                )
                if (state.recentExpenses.isNotEmpty()) {
                    TextButton(onClick = onViewHistory) {
                        Text("See All")
                    }
                }
            }
        }

        if (state.recentExpenses.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "No expenses yet",
                    subtitle = "Tap + Add Expense to record personal spending, split a bill, or track money paid for someone.",
                    actionLabel = "Add First Expense",
                    onAction = onAddExpense
                )
            }
        } else {
            items(state.recentExpenses, key = { it.expense.id }) { item ->
                ExpenseSummaryRowCard(
                    item = item,
                    currencySymbol = symbol,
                    onClick = { onExpenseClick(item.expense.id) }
                )
            }
        }
    }
}

@Composable
private fun DashboardMetricCard(
    title: String,
    value: String,
    subtitle: String,
    highlight: Boolean = false,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.then(
            if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
        ),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (highlight) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun QuickActionTile(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
    ) {
        Row(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}
