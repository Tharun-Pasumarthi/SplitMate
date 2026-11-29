package com.splitmate.app.ui.history

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.splitmate.app.data.local.entity.ExpenseWithDetails
import com.splitmate.app.data.preferences.UserPreferencesRepository
import com.splitmate.app.data.repository.SplitMateRepository
import com.splitmate.app.domain.model.ExpenseType
import com.splitmate.app.domain.model.PaymentStatus
import com.splitmate.app.domain.util.DateUtils
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import javax.inject.Inject

enum class DateRangeFilter(val label: String) {
    ALL("All Time"),
    LAST_7_DAYS("Last 7 Days"),
    THIS_MONTH("This Month"),
    CUSTOM("Custom Range")
}

enum class StatusFilter(val label: String) {
    ALL("All"),
    PENDING_OR_PARTIAL("Unpaid"),
    PENDING("Pending"),
    PARTIALLY_PAID("Partial"),
    PAID("Paid")
}

data class HistoryFilters(
    val searchQuery: String = "",
    val expenseType: ExpenseType? = null,
    val statusFilter: StatusFilter = StatusFilter.ALL,
    val dateRangeFilter: DateRangeFilter = DateRangeFilter.ALL,
    val customStartMillis: Long? = null,
    val customEndMillis: Long? = null
)

data class HistoryDateGroup(
    val dateMillis: Long,
    val headerLabel: String,
    val items: List<ExpenseWithDetails>
)

data class HistoryUiState(
    val isLoading: Boolean = true,
    val filters: HistoryFilters = HistoryFilters(),
    val groupedExpenses: List<HistoryDateGroup> = emptyList(),
    val totalFilteredPaise: Long = 0L,
    val filteredCount: Int = 0,
    val currencySymbol: String = "₹"
)

@HiltViewModel
class HistoryViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    repository: SplitMateRepository,
    preferencesRepository: UserPreferencesRepository
) : ViewModel() {

    private val initialStatusArg = savedStateHandle.get<String>("status")
        ?.let { runCatching { StatusFilter.valueOf(it) }.getOrNull() }
        ?: StatusFilter.ALL

    private val _filters = MutableStateFlow(HistoryFilters(statusFilter = initialStatusArg))

    val uiState: StateFlow<HistoryUiState> = combine(
        repository.observeAllExpenses(),
        _filters,
        preferencesRepository.userPreferences
    ) { expenses, filters, prefs ->
        val filtered = expenses.filter { item ->
            matchesSearch(item, filters.searchQuery) &&
                matchesType(item, filters.expenseType) &&
                matchesStatus(item, filters.statusFilter) &&
                matchesDateRange(item, filters)
        }

        val groups = filtered
            .groupBy { it.expense.date }
            .toSortedMap(compareByDescending { it })
            .map { (date, list) ->
                HistoryDateGroup(
                    dateMillis = date,
                    headerLabel = DateUtils.formatDateHeader(date),
                    items = list
                )
            }

        HistoryUiState(
            isLoading = false,
            filters = filters,
            groupedExpenses = groups,
            totalFilteredPaise = filtered.sumOf { it.expense.totalAmountPaise },
            filteredCount = filtered.size,
            currencySymbol = prefs.currencySymbol
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HistoryUiState()
    )

    fun onSearchQueryChange(query: String) {
        _filters.update { it.copy(searchQuery = query) }
    }

    fun onExpenseTypeSelected(type: ExpenseType?) {
        _filters.update { it.copy(expenseType = type) }
    }

    fun onStatusFilterSelected(status: StatusFilter) {
        _filters.update { it.copy(statusFilter = status) }
    }

    fun onDateRangeSelected(range: DateRangeFilter) {
        _filters.update { it.copy(dateRangeFilter = range) }
    }

    fun onCustomDateRangeSelected(startMillis: Long, endMillis: Long) {
        val start = minOf(startMillis, endMillis)
        val end = maxOf(startMillis, endMillis)
        _filters.update {
            it.copy(
                dateRangeFilter = DateRangeFilter.CUSTOM,
                customStartMillis = start,
                customEndMillis = end
            )
        }
    }

    fun clearFilters() {
        _filters.value = HistoryFilters()
    }

    private fun matchesSearch(item: ExpenseWithDetails, query: String): Boolean {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return true
        val labelMatch = item.expense.label.lowercase().contains(q)
        val descMatch = item.expense.description?.lowercase()?.contains(q) == true
        val personMatch = item.participants.any {
            it.person?.name?.lowercase()?.contains(q) == true
        } || item.paidByPerson?.name?.lowercase()?.contains(q) == true
        return labelMatch || descMatch || personMatch
    }

    private fun matchesType(item: ExpenseWithDetails, type: ExpenseType?): Boolean {
        return type == null || item.expense.expenseType == type
    }

    private fun matchesStatus(item: ExpenseWithDetails, statusFilter: StatusFilter): Boolean {
        if (statusFilter == StatusFilter.ALL) return true
        val status = item.overallPaymentStatus ?: return false
        return when (statusFilter) {
            StatusFilter.ALL -> true
            StatusFilter.PENDING_OR_PARTIAL ->
                status == PaymentStatus.PENDING || status == PaymentStatus.PARTIALLY_PAID
            StatusFilter.PENDING -> status == PaymentStatus.PENDING
            StatusFilter.PARTIALLY_PAID -> status == PaymentStatus.PARTIALLY_PAID
            StatusFilter.PAID -> status == PaymentStatus.PAID
        }
    }

    private fun matchesDateRange(item: ExpenseWithDetails, filters: HistoryFilters): Boolean {
        val date = item.expense.date
        return when (filters.dateRangeFilter) {
            DateRangeFilter.ALL -> true
            DateRangeFilter.LAST_7_DAYS -> date >= DateUtils.daysAgoUtcMillis(6)
            DateRangeFilter.THIS_MONTH -> date >= DateUtils.startOfCurrentMonthUtcMillis()
            DateRangeFilter.CUSTOM -> {
                val start = filters.customStartMillis
                val end = filters.customEndMillis
                if (start != null && end != null) {
                    date in start..end
                } else {
                    true
                }
            }
        }
    }
}
