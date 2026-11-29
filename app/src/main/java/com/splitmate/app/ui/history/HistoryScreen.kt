package com.splitmate.app.ui.history

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.splitmate.app.domain.model.ExpenseType
import com.splitmate.app.domain.util.DateUtils
import com.splitmate.app.domain.util.MoneyCalculator
import com.splitmate.app.ui.components.EmptyStateCard
import com.splitmate.app.ui.components.ExpenseSummaryRowCard

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    onExpenseClick: (Long) -> Unit,
    onAddExpense: () -> Unit,
    onOpenPaymentHistory: () -> Unit,
    viewModel: HistoryViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showDateRangeDialog by remember { mutableStateOf(false) }

    if (showDateRangeDialog) {
        val rangeState = rememberDateRangePickerState(
            initialSelectedStartDateMillis = state.filters.customStartMillis,
            initialSelectedEndDateMillis = state.filters.customEndMillis
        )
        DatePickerDialog(
            onDismissRequest = { showDateRangeDialog = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        val start = rangeState.selectedStartDateMillis
                        val end = rangeState.selectedEndDateMillis ?: start
                        if (start != null && end != null) {
                            viewModel.onCustomDateRangeSelected(start, end)
                        }
                        showDateRangeDialog = false
                    }
                ) { Text("Apply") }
            },
            dismissButton = {
                TextButton(onClick = { showDateRangeDialog = false }) { Text("Cancel") }
            }
        ) {
            DateRangePicker(
                state = rangeState,
                modifier = Modifier.weight(1f)
            )
        }
    }

    if (state.isLoading) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Expense History",
                    style = MaterialTheme.typography.headlineMedium
                )
                Row {
                    TextButton(onClick = onOpenPaymentHistory) {
                        Text("Payments")
                    }
                    if (state.filters != HistoryFilters()) {
                        TextButton(onClick = viewModel::clearFilters) {
                            Text("Reset")
                        }
                    }
                }
            }
        }

        // Search bar
        item {
            OutlinedTextField(
                value = state.filters.searchQuery,
                onValueChange = viewModel::onSearchQueryChange,
                placeholder = { Text("Search by label, notes, or person") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (state.filters.searchQuery.isNotEmpty()) {
                        IconButton(onClick = { viewModel.onSearchQueryChange("") }) {
                            Icon(Icons.Default.Clear, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
        }

        // Expense Type Filter
        item {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = state.filters.expenseType == null,
                    onClick = { viewModel.onExpenseTypeSelected(null) },
                    label = { Text("All Types") }
                )
                ExpenseType.entries.forEach { type ->
                    FilterChip(
                        selected = state.filters.expenseType == type,
                        onClick = { viewModel.onExpenseTypeSelected(type) },
                        label = { Text(type.label) }
                    )
                }
            }
        }

        // Payment Status & Date Range Filter
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatusFilter.entries.forEach { status ->
                        FilterChip(
                            selected = state.filters.statusFilter == status,
                            onClick = { viewModel.onStatusFilterSelected(status) },
                            label = { Text(status.label) }
                        )
                    }
                }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DateRangeFilter.entries.forEach { range ->
                        val label = if (range == DateRangeFilter.CUSTOM &&
                            state.filters.customStartMillis != null &&
                            state.filters.customEndMillis != null
                        ) {
                            "${DateUtils.formatShortDate(state.filters.customStartMillis!!)} - ${
                                DateUtils.formatShortDate(state.filters.customEndMillis!!)
                            }"
                        } else {
                            range.label
                        }
                        FilterChip(
                            selected = state.filters.dateRangeFilter == range,
                            onClick = {
                                if (range == DateRangeFilter.CUSTOM) {
                                    showDateRangeDialog = true
                                } else {
                                    viewModel.onDateRangeSelected(range)
                                }
                            },
                            leadingIcon = if (range == DateRangeFilter.CUSTOM) {
                                { Icon(Icons.Default.DateRange, contentDescription = null) }
                            } else null,
                            label = { Text(label) }
                        )
                    }
                }
            }
        }

        // Period Total Banner
        item {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${state.filteredCount} expense(s) in period",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        text = MoneyCalculator.formatRupees(
                            state.totalFilteredPaise,
                            state.currencySymbol
                        ),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }

        if (state.groupedExpenses.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "No matching expenses",
                    subtitle = "Try adjusting your filters or record a new expense.",
                    actionLabel = "Add Expense",
                    onAction = onAddExpense
                )
            }
        } else {
            state.groupedExpenses.forEach { group ->
                item(key = "header_${group.dateMillis}") {
                    Text(
                        text = group.headerLabel,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
                items(group.items, key = { "exp_${it.expense.id}" }) { item ->
                    ExpenseSummaryRowCard(
                        item = item,
                        currencySymbol = state.currencySymbol,
                        onClick = { onExpenseClick(item.expense.id) }
                    )
                }
            }
        }
    }
}
