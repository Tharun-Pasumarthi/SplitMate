package com.splitmate.app.ui.paymenthistory

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.splitmate.app.data.preferences.UserPreferencesRepository
import com.splitmate.app.data.repository.PaymentHistoryItem
import com.splitmate.app.data.repository.SplitMateRepository
import com.splitmate.app.domain.model.PaymentStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class PaymentHistoryUiState(
    val isLoading: Boolean = true,
    val searchQuery: String = "",
    val statusFilter: PaymentStatus? = null,
    val items: List<PaymentHistoryItem> = emptyList(),
    val totalReceivedPaise: Long = 0L,
    val currencySymbol: String = "₹"
)

@HiltViewModel
class PaymentHistoryViewModel @Inject constructor(
    repository: SplitMateRepository,
    preferencesRepository: UserPreferencesRepository
) : ViewModel() {

    private val _searchQuery = MutableStateFlow("")
    private val _statusFilter = MutableStateFlow<PaymentStatus?>(null)

    val uiState: StateFlow<PaymentHistoryUiState> = combine(
        repository.observeAllPaymentHistory(),
        _searchQuery,
        _statusFilter,
        preferencesRepository.userPreferences
    ) { allItems, query, statusFilter, prefs ->
        val q = query.trim().lowercase()
        val filtered = allItems.filter { item ->
            val matchesQuery = q.isEmpty() ||
                item.debtorName.lowercase().contains(q) ||
                item.expenseLabel.lowercase().contains(q) ||
                item.expenseDescription?.lowercase()?.contains(q) == true ||
                item.payment.notes?.lowercase()?.contains(q) == true
            val matchesStatus = statusFilter == null || item.currentPaymentStatus == statusFilter
            matchesQuery && matchesStatus
        }

        PaymentHistoryUiState(
            isLoading = false,
            searchQuery = query,
            statusFilter = statusFilter,
            items = filtered,
            totalReceivedPaise = filtered.sumOf { it.payment.amountPaise },
            currencySymbol = prefs.currencySymbol
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = PaymentHistoryUiState()
    )

    fun onSearchQueryChange(query: String) {
        _searchQuery.value = query
    }

    fun onStatusFilterSelected(status: PaymentStatus?) {
        _statusFilter.value = status
    }
}
