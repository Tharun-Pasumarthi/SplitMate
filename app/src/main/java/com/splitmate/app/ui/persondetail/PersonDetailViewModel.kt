package com.splitmate.app.ui.persondetail

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.splitmate.app.data.integration.WhatsAppLauncher
import com.splitmate.app.data.local.entity.PersonEntity
import com.splitmate.app.data.preferences.UserPreferences
import com.splitmate.app.data.preferences.UserPreferencesRepository
import com.splitmate.app.data.repository.PersonDetail
import com.splitmate.app.data.repository.SplitMateRepository
import com.splitmate.app.domain.model.PaymentMethod
import com.splitmate.app.domain.model.ReminderType
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class PersonDetailUiState(
    val isLoading: Boolean = true,
    val detail: PersonDetail? = null,
    val preferences: UserPreferences = UserPreferences()
)

sealed interface PersonDetailEvent {
    data object Deleted : PersonDetailEvent
    data class Message(val text: String) : PersonDetailEvent
}

@HiltViewModel
class PersonDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: SplitMateRepository,
    preferencesRepository: UserPreferencesRepository,
    val whatsAppLauncher: WhatsAppLauncher
) : ViewModel() {

    private val personId: Long = checkNotNull(savedStateHandle.get<Long>("personId"))

    val uiState: StateFlow<PersonDetailUiState> = combine(
        repository.observePersonDetail(personId),
        repository.observeUserProfile(),
        preferencesRepository.userPreferences
    ) { detail, profile, prefs ->
        val effectivePrefs = prefs.copy(
            userDisplayName = profile.displayName.takeIf { profile.upiId.isNotBlank() || it != "You" }
                ?: prefs.userDisplayName,
            userUpiId = profile.upiId.ifBlank { prefs.userUpiId },
            upiRequestsEnabled = if (profile.upiId.isNotBlank()) profile.upiRequestsEnabled else prefs.upiRequestsEnabled
        )
        PersonDetailUiState(
            isLoading = false,
            detail = detail,
            preferences = effectivePrefs
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = PersonDetailUiState()
    )

    private val _events = MutableSharedFlow<PersonDetailEvent>()
    val events: SharedFlow<PersonDetailEvent> = _events.asSharedFlow()

    fun updatePerson(person: PersonEntity) {
        viewModelScope.launch {
            runCatching {
                repository.updatePerson(person)
            }.onSuccess {
                _events.emit(PersonDetailEvent.Message("Contact updated"))
            }.onFailure { err ->
                _events.emit(PersonDetailEvent.Message(err.message ?: "Could not update contact"))
            }
        }
    }

    fun deletePersonIfUnused() {
        viewModelScope.launch {
            val deleted = repository.deletePersonIfUnused(personId)
            if (deleted) {
                _events.emit(PersonDetailEvent.Deleted)
            } else {
                _events.emit(
                    PersonDetailEvent.Message(
                        "Cannot delete contact linked to existing expenses. Delete those expenses first."
                    )
                )
            }
        }
    }

    fun recordPayment(
        amountPaise: Long,
        paymentDate: Long,
        method: PaymentMethod,
        notes: String?
    ) {
        viewModelScope.launch {
            runCatching {
                repository.recordPersonPayment(
                    personId = personId,
                    amountPaise = amountPaise,
                    paymentDate = paymentDate,
                    method = method,
                    notes = notes
                )
            }.onSuccess {
                _events.emit(PersonDetailEvent.Message("Payment recorded"))
            }.onFailure { err ->
                _events.emit(PersonDetailEvent.Message(err.message ?: "Failed to record payment"))
            }
        }
    }

    fun recordReminderAttempt(amountPaise: Long) {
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
