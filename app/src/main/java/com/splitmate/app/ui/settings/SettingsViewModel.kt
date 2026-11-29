package com.splitmate.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.splitmate.app.data.export.CsvDataManager
import com.splitmate.app.data.integration.UpiHelper
import com.splitmate.app.data.notification.PendingExpenseReminderCoordinator
import com.splitmate.app.data.notification.PendingExpenseReminderScheduler
import com.splitmate.app.data.notification.ReminderCheckResult
import com.splitmate.app.data.preferences.UserPreferences
import com.splitmate.app.data.preferences.UserPreferencesRepository
import com.splitmate.app.data.repository.SplitMateRepository
import com.splitmate.app.domain.model.DefaultDateOption
import com.splitmate.app.domain.model.ThemePreference
import com.splitmate.app.domain.util.PendingExpenseReminderEvaluator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface SettingsEvent {
    data class Message(val text: String) : SettingsEvent
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val preferencesRepository: UserPreferencesRepository,
    private val repository: SplitMateRepository,
    private val reminderScheduler: PendingExpenseReminderScheduler,
    private val reminderCoordinator: PendingExpenseReminderCoordinator
) : ViewModel() {

    val pendingExpensesCount: StateFlow<Int> = repository.observeAllExpenses()
        .map { expenses ->
            PendingExpenseReminderEvaluator.findAllPendingExpenses(expenses, emptyMap()).size
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = 0
        )

    val preferences: StateFlow<UserPreferences> = combine(
        preferencesRepository.userPreferences,
        repository.observeUserProfile()
    ) { prefs, profile ->
        prefs.copy(
            userDisplayName = profile.displayName.takeIf { profile.upiId.isNotBlank() || it != "You" }
                ?: prefs.userDisplayName,
            userUpiId = profile.upiId.ifBlank { prefs.userUpiId },
            upiRequestsEnabled = if (profile.upiId.isNotBlank()) profile.upiRequestsEnabled else prefs.upiRequestsEnabled
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = UserPreferences()
    )

    private val _events = MutableSharedFlow<SettingsEvent>()
    val events: SharedFlow<SettingsEvent> = _events.asSharedFlow()

    fun updateDisplayName(name: String) {
        viewModelScope.launch {
            preferencesRepository.updateDisplayName(name)
            val current = preferences.value
            runCatching {
                repository.saveUserProfile(
                    displayName = name,
                    upiId = current.userUpiId,
                    upiRequestsEnabled = current.upiRequestsEnabled
                )
            }
            _events.emit(SettingsEvent.Message("Display name saved"))
        }
    }

    fun updateUpiSettings(upiId: String, displayName: String, enabled: Boolean) {
        viewModelScope.launch {
            val trimmedUpi = upiId.trim()
            if (trimmedUpi.isNotEmpty() && !UpiHelper.isValidUpiId(trimmedUpi)) {
                _events.emit(SettingsEvent.Message("Invalid UPI ID format. Use username@bank"))
                return@launch
            }
            runCatching {
                repository.saveUserProfile(
                    displayName = displayName,
                    upiId = trimmedUpi,
                    upiRequestsEnabled = enabled
                )
                preferencesRepository.updateDisplayName(displayName)
                preferencesRepository.updateUpiId(trimmedUpi)
                preferencesRepository.updateUpiRequestsEnabled(enabled)
            }.onSuccess {
                _events.emit(
                    SettingsEvent.Message(
                        if (trimmedUpi.isEmpty()) "UPI ID cleared" else "UPI ID saved: $trimmedUpi"
                    )
                )
            }.onFailure { err ->
                _events.emit(SettingsEvent.Message(err.message ?: "Failed to save UPI ID"))
            }
        }
    }

    fun updateUpiRequestsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            val current = preferences.value
            preferencesRepository.updateUpiRequestsEnabled(enabled)
            runCatching {
                repository.saveUserProfile(
                    displayName = current.userDisplayName,
                    upiId = current.userUpiId,
                    upiRequestsEnabled = enabled
                )
            }
            _events.emit(
                SettingsEvent.Message(
                    if (enabled) "UPI payment requests enabled" else "UPI payment requests disabled"
                )
            )
        }
    }

    fun updateWhatsappTemplate(template: String) {
        viewModelScope.launch {
            preferencesRepository.updateWhatsappTemplate(template)
            _events.emit(SettingsEvent.Message("WhatsApp template saved"))
        }
    }

    fun resetWhatsappTemplate() {
        viewModelScope.launch {
            preferencesRepository.resetWhatsappTemplate()
            _events.emit(SettingsEvent.Message("Reset to default WhatsApp template"))
        }
    }

    fun updateAutoOpenWhatsAppOnSave(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.updateAutoOpenWhatsAppOnSave(enabled)
        }
    }

    fun updatePendingRemindersEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.updatePendingRemindersEnabled(enabled)
            reminderScheduler.syncSchedule(enabled)
            val days = preferences.value.pendingReminderIntervalDays
            _events.emit(
                SettingsEvent.Message(
                    if (enabled) {
                        "Pending expense reminders enabled (every $days days)"
                    } else {
                        "Pending expense reminders disabled"
                    }
                )
            )
        }
    }

    fun updatePendingReminderIntervalDays(days: Int) {
        viewModelScope.launch {
            preferencesRepository.updatePendingReminderIntervalDays(days)
            reminderScheduler.syncSchedule(preferences.value.pendingRemindersEnabled)
            _events.emit(SettingsEvent.Message("Reminder schedule set to every $days days"))
        }
    }

    fun sendPendingReminderNotificationsNow() {
        viewModelScope.launch {
            val message = when (
                val result = reminderCoordinator.checkAndNotifyDueExpenses(forceNotifyAllPending = true)
            ) {
                is ReminderCheckResult.Notified ->
                    "Sent reminder notification(s) for ${result.count} pending expense(s)"
                is ReminderCheckResult.NoneDue ->
                    "No pending expenses currently need a reminder"
                is ReminderCheckResult.PermissionMissing ->
                    "Notification permission is required to post alerts"
                is ReminderCheckResult.Disabled ->
                    "Pending expense reminders are turned off"
            }
            _events.emit(SettingsEvent.Message(message))
        }
    }

    fun updateDefaultDateOption(option: DefaultDateOption) {
        viewModelScope.launch {
            preferencesRepository.updateDefaultDateOption(option)
        }
    }

    fun updateThemePreference(theme: ThemePreference) {
        viewModelScope.launch {
            preferencesRepository.updateThemePreference(theme)
        }
    }

    suspend fun generateCsvExport(): String {
        val snapshot = repository.getSnapshotForExport()
        return CsvDataManager.exportToCsv(snapshot)
    }

    fun importCsvData(csvContent: String) {
        viewModelScope.launch {
            runCatching {
                val snapshot = CsvDataManager.parseCsv(csvContent)
                repository.importSnapshot(snapshot)
                snapshot
            }.onSuccess { imported ->
                _events.emit(
                    SettingsEvent.Message(
                        "Imported ${imported.expenses.size} expenses, ${imported.people.size} contacts, ${imported.payments.size} payments"
                    )
                )
            }.onFailure { err ->
                _events.emit(
                    SettingsEvent.Message(err.message ?: "Failed to import CSV file")
                )
            }
        }
    }

    fun clearAllData() {
        viewModelScope.launch {
            runCatching {
                repository.clearAllData()
            }.onSuccess {
                _events.emit(SettingsEvent.Message("All local expenses and contacts cleared"))
            }.onFailure { err ->
                _events.emit(SettingsEvent.Message(err.message ?: "Failed to clear data"))
            }
        }
    }
}
