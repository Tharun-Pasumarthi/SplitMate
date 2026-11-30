package com.splitmate.app.ui.expensedetail

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.splitmate.app.data.integration.WhatsAppLauncher
import com.splitmate.app.data.local.entity.ExpenseWithDetails
import com.splitmate.app.data.local.entity.ParticipantWithPerson
import com.splitmate.app.data.preferences.UserPreferences
import com.splitmate.app.data.preferences.UserPreferencesRepository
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
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ExpenseDetailUiState(
    val isLoading: Boolean = true,
    val expenseDetails: ExpenseWithDetails? = null,
    val preferences: UserPreferences = UserPreferences()
)

sealed interface ExpenseDetailEvent {
    data object Deleted : ExpenseDetailEvent
    data class Message(val text: String) : ExpenseDetailEvent
    data class AutoWhatsAppReminder(
        val details: ExpenseWithDetails,
        val targets: List<ParticipantWithPerson>,
        val whatsappTemplate: String,
        val creditorName: String,
        val creditorUpiId: String,
        val upiRequestsEnabled: Boolean
    ) : ExpenseDetailEvent
}

@HiltViewModel
class ExpenseDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: SplitMateRepository,
    private val preferencesRepository: UserPreferencesRepository,
    val whatsAppLauncher: WhatsAppLauncher
) : ViewModel() {

    private val expenseId: Long = checkNotNull(savedStateHandle.get<Long>("expenseId"))
    private val autoRemindRequested: Boolean = savedStateHandle.get<Boolean>("autoRemind") ?: false
    private var autoRemindConsumed: Boolean = false

    val uiState: StateFlow<ExpenseDetailUiState> = combine(
        repository.observeExpense(expenseId),
        repository.observeUserProfile(),
        preferencesRepository.userPreferences
    ) { details, profile, prefs ->
        val effectivePrefs = prefs.copy(
            userDisplayName = profile.displayName.takeIf { profile.upiId.isNotBlank() || it != "You" }
                ?: prefs.userDisplayName,
            userUpiId = profile.upiId.ifBlank { prefs.userUpiId },
            upiRequestsEnabled = if (profile.upiId.isNotBlank()) profile.upiRequestsEnabled else prefs.upiRequestsEnabled
        )
        ExpenseDetailUiState(
            isLoading = false,
            expenseDetails = details,
            preferences = effectivePrefs
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ExpenseDetailUiState()
    )

    private val _events = MutableSharedFlow<ExpenseDetailEvent>()
    val events: SharedFlow<ExpenseDetailEvent> = _events.asSharedFlow()

    init {
        if (autoRemindRequested) {
            viewModelScope.launch {
                val details = repository.observeExpense(expenseId).filterNotNull().first()
                val prefs = preferencesRepository.userPreferences.first()
                val profile = repository.observeUserProfile().first()
                if (!autoRemindConsumed) {
                    autoRemindConsumed = true
                    val targets = details.nonUserParticipants.filter {
                        it.person != null && it.participant.remainingPaise > 0L
                    }
                    if (targets.isNotEmpty()) {
                        _events.emit(
                            ExpenseDetailEvent.AutoWhatsAppReminder(
                                details = details,
                                targets = targets,
                                whatsappTemplate = prefs.whatsappTemplate,
                                creditorName = profile.displayName.takeIf { profile.upiId.isNotBlank() }
                                    ?: prefs.userDisplayName,
                                creditorUpiId = profile.upiId.ifBlank { prefs.userUpiId },
                                upiRequestsEnabled = if (profile.upiId.isNotBlank()) {
                                    profile.upiRequestsEnabled
                                } else {
                                    prefs.upiRequestsEnabled
                                }
                            )
                        )
                    }
                }
            }
        }
    }

    fun recordPayment(
        personId: Long,
        amountPaise: Long,
        paymentDate: Long,
        method: PaymentMethod,
        notes: String?
    ) {
        viewModelScope.launch {
            runCatching {
                repository.recordPayment(
                    expenseId = expenseId,
                    personId = personId,
                    amountPaise = amountPaise,
                    paymentDate = paymentDate,
                    method = method,
                    notes = notes
                )
            }.onSuccess {
                _events.emit(ExpenseDetailEvent.Message("Payment recorded"))
            }.onFailure { err ->
                _events.emit(ExpenseDetailEvent.Message(err.message ?: "Failed to record payment"))
            }
        }
    }

    fun recordReminderAttempt(personId: Long, amountPaise: Long) {
        viewModelScope.launch {
            repository.recordReminderAttempt(
                expenseId = expenseId,
                personId = personId,
                amountPaise = amountPaise,
                type = ReminderType.WHATSAPP
            )
        }
    }

    fun deleteExpense() {
        viewModelScope.launch {
            runCatching {
                repository.deleteExpense(expenseId)
            }.onSuccess {
                _events.emit(ExpenseDetailEvent.Deleted)
            }.onFailure { err ->
                _events.emit(ExpenseDetailEvent.Message(err.message ?: "Failed to delete expense"))
            }
        }
    }

    fun recordPersonalRepayment(amountPaise: Long) {
        viewModelScope.launch {
            runCatching {
                repository.recordPersonalRepayment(expenseId = expenseId, amountPaise = amountPaise)
            }.onSuccess {
                _events.emit(ExpenseDetailEvent.Message("Repayment recorded"))
            }.onFailure { err ->
                _events.emit(ExpenseDetailEvent.Message(err.message ?: "Failed to record repayment"))
            }
        }
    }
}
