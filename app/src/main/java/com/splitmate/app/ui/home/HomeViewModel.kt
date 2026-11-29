package com.splitmate.app.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.splitmate.app.data.local.entity.ExpenseWithDetails
import com.splitmate.app.data.preferences.UserPreferences
import com.splitmate.app.data.preferences.UserPreferencesRepository
import com.splitmate.app.data.repository.PersonWithBalance
import com.splitmate.app.data.repository.SplitMateRepository
import com.splitmate.app.domain.util.DashboardSummary
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class HomeUiState(
    val isLoading: Boolean = true,
    val summary: DashboardSummary = DashboardSummary(),
    val recentExpenses: List<ExpenseWithDetails> = emptyList(),
    val pendingPeople: List<PersonWithBalance> = emptyList(),
    val preferences: UserPreferences = UserPreferences()
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    repository: SplitMateRepository,
    preferencesRepository: UserPreferencesRepository
) : ViewModel() {

    val uiState: StateFlow<HomeUiState> = combine(
        repository.observeDashboardSummary(),
        repository.observeAllExpenses(),
        repository.observeAllPeopleWithBalances(),
        preferencesRepository.userPreferences
    ) { summary, expenses, people, prefs ->
        HomeUiState(
            isLoading = false,
            summary = summary,
            recentExpenses = expenses.take(8),
            pendingPeople = people.filter { it.outstandingPaise > 0L },
            preferences = prefs
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HomeUiState()
    )
}
