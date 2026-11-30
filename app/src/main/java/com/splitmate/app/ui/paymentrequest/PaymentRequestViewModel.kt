package com.splitmate.app.ui.paymentrequest

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.splitmate.app.data.integration.UpiHelper
import com.splitmate.app.data.integration.UpiLinkResult
import com.splitmate.app.data.integration.WhatsAppHelper
import com.splitmate.app.data.integration.WhatsAppLauncher
import com.splitmate.app.data.local.entity.PersonEntity
import com.splitmate.app.data.preferences.UserPreferencesRepository
import com.splitmate.app.data.repository.SplitMateRepository
import com.splitmate.app.domain.model.PaymentStatus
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

data class PaymentRequestUiState(
    val isLoading: Boolean = true,
    val person: PersonEntity? = null,
    val expenseId: Long? = null,
    val expenseDescription: String = "",
    val totalOwedPaise: Long = 0L,
    val alreadyPaidPaise: Long = 0L,
    val amountToBePaidPaise: Long = 0L,
    val paymentStatus: PaymentStatus = PaymentStatus.PENDING,
    val creditorName: String = "You",
    val creditorUpiId: String = "",
    val upiRequestsEnabled: Boolean = true,
    val currencySymbol: String = "₹",
    val upiLinkResult: UpiLinkResult = UpiLinkResult.MissingPayeeUpiId,
    val whatsappMessage: String = ""
)

sealed interface PaymentRequestEvent {
    data class Message(val text: String) : PaymentRequestEvent
}

@HiltViewModel
class PaymentRequestViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: SplitMateRepository,
    preferencesRepository: UserPreferencesRepository,
    val whatsAppLauncher: WhatsAppLauncher
) : ViewModel() {

    private val expenseIdArg: Long? = savedStateHandle.get<Long>("expenseId")?.takeIf { it > 0L }
    private val personIdArg: Long = checkNotNull(savedStateHandle.get<Long>("personId"))

    private val _events = MutableSharedFlow<PaymentRequestEvent>()
    val events: SharedFlow<PaymentRequestEvent> = _events.asSharedFlow()

    val uiState: StateFlow<PaymentRequestUiState> = if (expenseIdArg != null) {
        combine(
            repository.observeExpense(expenseIdArg),
            repository.observeUserProfile(),
            preferencesRepository.userPreferences
        ) { expenseDetails, profile, prefs ->
            val participantWithPerson = expenseDetails?.participants?.firstOrNull {
                !it.participant.isUser && it.person?.id == personIdArg
            }
            val person = participantWithPerson?.person
            val participant = participantWithPerson?.participant
            val expenseDesc = expenseDetails?.expense?.label ?: "Shared Expense"
            val txDesc = buildString {
                append(expenseDesc)
                if (!expenseDetails?.expense?.description.isNullOrBlank()) {
                    append(" - ")
                    append(expenseDetails!!.expense.description)
                }
            }
            val amountToPay = participant?.remainingPaise ?: 0L
            val creditorName = profile.displayName.takeIf { profile.upiId.isNotBlank() } ?: prefs.userDisplayName
            val creditorUpiId = profile.upiId.ifBlank { prefs.userUpiId }
            val requestsEnabled = if (profile.upiId.isNotBlank()) profile.upiRequestsEnabled else prefs.upiRequestsEnabled

            val linkResult = UpiHelper.generatePaymentLink(
                payeeUpiId = creditorUpiId,
                payeeName = creditorName,
                amountPaise = amountToPay,
                transactionDescription = expenseDesc,
                upiRequestsEnabled = requestsEnabled
            )
            val generatedLink = (linkResult as? UpiLinkResult.Success)?.linkString.orEmpty()
            val message = if (person != null && generatedLink.isNotEmpty()) {
                WhatsAppHelper.buildPaymentRequestMessage(
                    debtorName = person.name,
                    amountPaise = amountToPay,
                    expenseDescription = expenseDesc,
                    upiLink = generatedLink,
                    payeeUpiId = creditorUpiId
                )
            } else {
                ""
            }

            PaymentRequestUiState(
                isLoading = false,
                person = person,
                expenseId = expenseIdArg,
                expenseDescription = txDesc,
                totalOwedPaise = participant?.shareAmountPaise ?: 0L,
                alreadyPaidPaise = participant?.paidAmountPaise ?: 0L,
                amountToBePaidPaise = amountToPay,
                paymentStatus = participant?.paymentStatus ?: PaymentStatus.PENDING,
                creditorName = creditorName,
                creditorUpiId = creditorUpiId,
                upiRequestsEnabled = requestsEnabled,
                currencySymbol = prefs.currencySymbol,
                upiLinkResult = linkResult,
                whatsappMessage = message
            )
        }
    } else {
        combine(
            repository.observePersonDetail(personIdArg),
            repository.observeUserProfile(),
            preferencesRepository.userPreferences
        ) { personDetail, profile, prefs ->
            val person = personDetail?.person
            val amountToPay = personDetail?.outstandingPaise ?: 0L
            val creditorName = profile.displayName.takeIf { profile.upiId.isNotBlank() } ?: prefs.userDisplayName
            val creditorUpiId = profile.upiId.ifBlank { prefs.userUpiId }
            val requestsEnabled = if (profile.upiId.isNotBlank()) profile.upiRequestsEnabled else prefs.upiRequestsEnabled
            val expenseDesc = "Pending SplitMate Expenses"

            val linkResult = UpiHelper.generatePaymentLink(
                payeeUpiId = creditorUpiId,
                payeeName = creditorName,
                amountPaise = amountToPay,
                transactionDescription = expenseDesc,
                upiRequestsEnabled = requestsEnabled
            )
            val generatedLink = (linkResult as? UpiLinkResult.Success)?.linkString.orEmpty()
            val message = if (person != null && generatedLink.isNotEmpty()) {
                WhatsAppHelper.buildPaymentRequestMessage(
                    debtorName = person.name,
                    amountPaise = amountToPay,
                    expenseDescription = expenseDesc,
                    upiLink = generatedLink,
                    payeeUpiId = creditorUpiId
                )
            } else {
                ""
            }
            val status = when {
                amountToPay <= 0L -> PaymentStatus.PAID
                (personDetail?.totalPaidPaise ?: 0L) > 0L -> PaymentStatus.PARTIALLY_PAID
                else -> PaymentStatus.PENDING
            }

            PaymentRequestUiState(
                isLoading = false,
                person = person,
                expenseId = null,
                expenseDescription = expenseDesc,
                totalOwedPaise = personDetail?.totalOwedPaise ?: 0L,
                alreadyPaidPaise = personDetail?.totalPaidPaise ?: 0L,
                amountToBePaidPaise = amountToPay,
                paymentStatus = status,
                creditorName = creditorName,
                creditorUpiId = creditorUpiId,
                upiRequestsEnabled = requestsEnabled,
                currencySymbol = prefs.currencySymbol,
                upiLinkResult = linkResult,
                whatsappMessage = message
            )
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = PaymentRequestUiState()
    )

    fun recordReminderAttempt(personId: Long, amountPaise: Long) {
        viewModelScope.launch {
            repository.recordReminderAttempt(
                expenseId = expenseIdArg,
                personId = personId,
                amountPaise = amountPaise,
                type = ReminderType.WHATSAPP
            )
        }
    }

    fun emitMessage(text: String) {
        viewModelScope.launch {
            _events.emit(PaymentRequestEvent.Message(text))
        }
    }
}
