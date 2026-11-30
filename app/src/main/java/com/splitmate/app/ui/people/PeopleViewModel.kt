package com.splitmate.app.ui.people

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.splitmate.app.data.integration.WhatsAppLauncher
import com.splitmate.app.data.local.entity.PersonEntity
import com.splitmate.app.data.preferences.UserPreferences
import com.splitmate.app.data.preferences.UserPreferencesRepository
import com.splitmate.app.data.repository.PersonWithBalance
import com.splitmate.app.data.repository.SplitMateRepository
import com.splitmate.app.domain.model.ReminderType
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class PeopleUiState(
    val isLoading: Boolean = true,
    val searchQuery: String = "",
    val people: List<PersonWithBalance> = emptyList(),
    val totalOutstandingPaise: Long = 0L,
    val preferences: UserPreferences = UserPreferences()
)

sealed interface PeopleEvent {
    data class Message(val text: String) : PeopleEvent
}

@HiltViewModel
class PeopleViewModel @Inject constructor(
    private val repository: SplitMateRepository,
    preferencesRepository: UserPreferencesRepository,
    val whatsAppLauncher: WhatsAppLauncher
) : ViewModel() {

    private val _searchQuery = MutableStateFlow("")

    val uiState: StateFlow<PeopleUiState> = combine(
        repository.observeAllPeopleWithBalances(),
        _searchQuery,
        preferencesRepository.userPreferences,
        repository.observeUserProfile()
    ) { people, query, prefs, profile ->
        val effectivePrefs = prefs.copy(
            userDisplayName = profile.displayName.takeIf { profile.upiId.isNotBlank() || it != "You" }
                ?: prefs.userDisplayName,
            userUpiId = profile.upiId.ifBlank { prefs.userUpiId },
            upiRequestsEnabled = if (profile.upiId.isNotBlank()) profile.upiRequestsEnabled else prefs.upiRequestsEnabled
        )
        val q = query.trim().lowercase()
        val filtered = if (q.isEmpty()) {
            people
        } else {
            people.filter {
                it.person.name.lowercase().contains(q) ||
                    it.person.phoneNumber.lowercase().contains(q)
            }
        }
        PeopleUiState(
            isLoading = false,
            searchQuery = query,
            people = filtered,
            totalOutstandingPaise = people.sumOf { it.outstandingPaise },
            preferences = effectivePrefs
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = PeopleUiState()
    )

    private val _events = MutableSharedFlow<PeopleEvent>()
    val events: SharedFlow<PeopleEvent> = _events.asSharedFlow()

    fun onSearchQueryChange(query: String) {
        _searchQuery.value = query
    }

    fun upsertPerson(name: String, phone: String, upiId: String?) {
        viewModelScope.launch {
            runCatching {
                repository.upsertPerson(name, phone, upiId)
            }.onSuccess {
                _events.emit(PeopleEvent.Message("Saved ${it.name}"))
            }.onFailure { err ->
                _events.emit(PeopleEvent.Message(err.message ?: "Failed to save contact"))
            }
        }
    }

    fun updatePerson(person: PersonEntity) {
        viewModelScope.launch {
            runCatching {
                repository.updatePerson(person)
            }.onSuccess {
                _events.emit(PeopleEvent.Message("Updated ${person.name}"))
            }.onFailure { err ->
                _events.emit(PeopleEvent.Message(err.message ?: "Failed to update contact"))
            }
        }
    }

    fun recordReminderAttempt(personId: Long, amountPaise: Long) {
        viewModelScope.launch {
            repository.recordReminderAttempt(
                expenseId = null,
                personId = personId,
                amountPaise = amountPaise,
                type = ReminderType.WHATSAPP
            )
        }
    }
}
