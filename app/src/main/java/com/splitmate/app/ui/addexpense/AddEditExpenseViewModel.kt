package com.splitmate.app.ui.addexpense

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.splitmate.app.data.local.entity.PersonEntity
import com.splitmate.app.data.preferences.UserPreferencesRepository
import com.splitmate.app.data.repository.ParticipantShareInput
import com.splitmate.app.data.repository.SaveExpenseRequest
import com.splitmate.app.data.repository.SplitMateRepository
import com.splitmate.app.domain.model.DefaultDateOption
import com.splitmate.app.domain.model.ExpenseType
import com.splitmate.app.domain.model.SplitMethod
import com.splitmate.app.domain.util.DateUtils
import com.splitmate.app.domain.util.MoneyCalculator
import com.splitmate.app.domain.util.SplitValidationResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class SplitUiMode(val label: String) {
    EQUALLY("Equally"),
    EXACT("Exact (₹)"),
    PERCENT("Percent (%)")
}

data class SelectedSplitParticipant(
    val person: PersonEntity,
    val customAmountInput: String = "",
    val percentInput: String = ""
)

data class AddEditExpenseUiState(
    val isEditMode: Boolean = false,
    val editingExpenseId: Long? = null,
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val label: String = "",
    val description: String = "",
    val dateMillis: Long = DateUtils.todayUtcMillis(),
    val amountInput: String = "",
    val expenseType: ExpenseType = ExpenseType.PERSONAL,
    val splitUiMode: SplitUiMode = SplitUiMode.EQUALLY,
    val userCustomAmountInput: String = "",
    val userPercentInput: String = "",
    val selectedParticipants: List<SelectedSplitParticipant> = emptyList(),
    val paidForPerson: PersonEntity? = null,
    val personalPaidByOther: Boolean = false,
    val personalPaidByPerson: PersonEntity? = null,
    val availablePeople: List<PersonEntity> = emptyList(),
    val userDisplayName: String = "You",
    val currencySymbol: String = "₹",
    val autoOpenWhatsApp: Boolean = true,
    val validationError: String? = null
) {
    val parsedTotalPaise: Long?
        get() = MoneyCalculator.parseRupeesToPaise(amountInput)

    val equalSplitShares: List<Pair<String, Long>>
        get() {
            val total = parsedTotalPaise ?: return emptyList()
            if (total <= 0L || selectedParticipants.isEmpty()) return emptyList()
            val count = selectedParticipants.size + 1
            val shares = MoneyCalculator.calculateEqualSplit(total, count)
            val result = mutableListOf<Pair<String, Long>>()
            result.add(userDisplayName to shares[0])
            selectedParticipants.forEachIndexed { index, participant ->
                result.add(participant.person.name to shares[index + 1])
            }
            return result
        }

    val allocatedPaise: Long
        get() {
            val total = parsedTotalPaise ?: 0L
            return when (splitUiMode) {
                SplitUiMode.EQUALLY -> if (selectedParticipants.isNotEmpty()) total else 0L
                SplitUiMode.EXACT -> {
                    val u = MoneyCalculator.parseRupeesToPaise(userCustomAmountInput) ?: 0L
                    val others = selectedParticipants.sumOf {
                        MoneyCalculator.parseRupeesToPaise(it.customAmountInput) ?: 0L
                    }
                    u + others
                }
                SplitUiMode.PERCENT -> {
                    if (total <= 0L) return 0L
                    val shares = computePercentPaiseShares(total)
                    shares?.sum() ?: 0L
                }
            }
        }

    val allocatedPercent: Double
        get() = when (splitUiMode) {
            SplitUiMode.PERCENT -> {
                val u = userPercentInput.trim().toDoubleOrNull() ?: 0.0
                val others = selectedParticipants.sumOf { it.percentInput.trim().toDoubleOrNull() ?: 0.0 }
                u + others
            }
            else -> {
                val total = parsedTotalPaise ?: 0L
                if (total <= 0L) 0.0 else (allocatedPaise.toDouble() / total.toDouble()) * 100.0
            }
        }

    fun computePercentPaiseShares(totalPaise: Long): List<Long>? {
        val bpList = mutableListOf<Long>()
        val uPct = parsePercentToBasisPoints(userPercentInput) ?: 0L
        bpList.add(uPct)
        selectedParticipants.forEach { sel ->
            bpList.add(parsePercentToBasisPoints(sel.percentInput) ?: 0L)
        }
        val totalBp = bpList.sum()
        if (totalBp <= 0L) return List(bpList.size) { 0L }

        val rawShares = bpList.map { bp -> (totalPaise * bp) / 10_000L }.toMutableList()
        if (totalBp == 10_000L) {
            var rem = totalPaise - rawShares.sum()
            var idx = 0
            while (rem > 0L && rawShares.isNotEmpty()) {
                if (bpList[idx] > 0L) {
                    rawShares[idx] = rawShares[idx] + 1L
                    rem--
                }
                idx = (idx + 1) % rawShares.size
            }
        }
        return rawShares
    }

    val amountOwedToUserPreviewPaise: Long
        get() = when (expenseType) {
            ExpenseType.PERSONAL -> 0L
            ExpenseType.PAID_FOR_SOMEONE -> parsedTotalPaise ?: 0L
            ExpenseType.SPLIT -> when (splitUiMode) {
                SplitUiMode.EQUALLY -> equalSplitShares.drop(1).sumOf { it.second }
                SplitUiMode.EXACT -> selectedParticipants.sumOf {
                    MoneyCalculator.parseRupeesToPaise(it.customAmountInput) ?: 0L
                }
                SplitUiMode.PERCENT -> {
                    val total = parsedTotalPaise ?: 0L
                    if (total <= 0L) 0L else (computePercentPaiseShares(total)?.drop(1)?.sum() ?: 0L)
                }
            }
        }

    companion object {
        fun parsePercentToBasisPoints(raw: String): Long? {
            val cleaned = raw.trim()
            if (cleaned.isEmpty()) return 0L
            if (cleaned.startsWith("-")) return null
            val parts = cleaned.split(".")
            if (parts.size > 2) return null
            val whole = parts[0].ifEmpty { "0" }.toLongOrNull() ?: return null
            val fracStr = if (parts.size == 2) parts[1] else ""
            if (!fracStr.all { it.isDigit() } || fracStr.length > 2) return null
            val frac = when (fracStr.length) {
                0 -> 0L
                1 -> fracStr.toLong() * 10L
                2 -> fracStr.toLong()
                else -> return null
            }
            return whole * 100L + frac
        }
    }
}

sealed interface AddEditExpenseEvent {
    data class Saved(val expenseId: Long, val autoRemind: Boolean) : AddEditExpenseEvent
}

@HiltViewModel
class AddEditExpenseViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: SplitMateRepository,
    private val preferencesRepository: UserPreferencesRepository
) : ViewModel() {

    private val expenseIdArg: Long? = savedStateHandle.get<Long>("expenseId")?.takeIf { it > 0L }
    private val presetTypeArg: String? = savedStateHandle.get<String>("presetType")
    private val presetPersonIdArg: Long? = savedStateHandle.get<Long>("presetPersonId")?.takeIf { it > 0L }

    private val _uiState = MutableStateFlow(
        AddEditExpenseUiState(
            isEditMode = expenseIdArg != null,
            editingExpenseId = expenseIdArg
        )
    )
    val uiState: StateFlow<AddEditExpenseUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<AddEditExpenseEvent>()
    val events: SharedFlow<AddEditExpenseEvent> = _events.asSharedFlow()

    init {
        viewModelScope.launch {
            repository.observeAllPeople().collect { people ->
                _uiState.update { state ->
                    val updatedSelected = state.selectedParticipants.mapNotNull { sel ->
                        people.find { it.id == sel.person.id }?.let { sel.copy(person = it) }
                    }
                    val updatedPaidFor = state.paidForPerson?.let { p -> people.find { it.id == p.id } }
                    val updatedPersonalPayer = state.personalPaidByPerson?.let { p -> people.find { it.id == p.id } }
                    state.copy(
                        availablePeople = people,
                        selectedParticipants = updatedSelected,
                        paidForPerson = updatedPaidFor,
                        personalPaidByPerson = updatedPersonalPayer
                    )
                }
            }
        }

        viewModelScope.launch {
            val prefs = preferencesRepository.userPreferences.first()
            val defaultDate = when (prefs.defaultDateOption) {
                DefaultDateOption.TODAY -> DateUtils.todayUtcMillis()
                DefaultDateOption.YESTERDAY -> DateUtils.yesterdayUtcMillis()
            }

            if (expenseIdArg != null) {
                val existing = repository.getExpenseOnce(expenseIdArg)
                if (existing != null) {
                    val userPart = existing.participants.firstOrNull { it.participant.isUser }
                    val otherParts = existing.participants.filter { !it.participant.isUser && it.person != null }
                    val mode = when (existing.expense.splitMethod) {
                        SplitMethod.CUSTOM -> SplitUiMode.EXACT
                        else -> SplitUiMode.EQUALLY
                    }
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            label = existing.expense.label,
                            description = existing.expense.description.orEmpty(),
                            dateMillis = existing.expense.date,
                            amountInput = MoneyCalculator.formatPlainAmount(existing.expense.totalAmountPaise),
                            expenseType = existing.expense.expenseType,
                            splitUiMode = mode,
                            userCustomAmountInput = userPart?.let { up ->
                                MoneyCalculator.formatPlainAmount(up.participant.shareAmountPaise)
                            }.orEmpty(),
                            selectedParticipants = if (existing.expense.expenseType == ExpenseType.SPLIT) {
                                otherParts.map { op ->
                                    SelectedSplitParticipant(
                                        person = op.person!!,
                                        customAmountInput = MoneyCalculator.formatPlainAmount(op.participant.shareAmountPaise)
                                    )
                                }
                            } else {
                                emptyList()
                            },
                            paidForPerson = if (existing.expense.expenseType == ExpenseType.PAID_FOR_SOMEONE) {
                                otherParts.firstOrNull()?.person
                            } else {
                                null
                            },
                            personalPaidByOther = existing.expense.personalPaidByOther,
                            personalPaidByPerson = if (existing.expense.expenseType == ExpenseType.PERSONAL) {
                                existing.paidByPerson
                            } else {
                                null
                            },
                            userDisplayName = prefs.userDisplayName,
                            currencySymbol = prefs.currencySymbol,
                            autoOpenWhatsApp = false
                        )
                    }
                    return@launch
                }
            }

            val presetType = presetTypeArg?.let {
                runCatching { ExpenseType.valueOf(it) }.getOrNull()
            } ?: ExpenseType.PERSONAL

            val presetPerson = presetPersonIdArg?.let { pid ->
                repository.observeAllPeople().first().find { it.id == pid }
            }

            _uiState.update {
                it.copy(
                    isLoading = false,
                    dateMillis = defaultDate,
                    expenseType = presetType,
                    paidForPerson = if (presetType == ExpenseType.PAID_FOR_SOMEONE) presetPerson else null,
                    selectedParticipants = if (presetType == ExpenseType.SPLIT && presetPerson != null) {
                        listOf(SelectedSplitParticipant(presetPerson))
                    } else {
                        emptyList()
                    },
                    userDisplayName = prefs.userDisplayName,
                    currencySymbol = prefs.currencySymbol,
                    autoOpenWhatsApp = prefs.autoOpenWhatsAppOnSave
                )
            }
        }
    }

    fun onLabelChange(value: String) {
        _uiState.update { it.copy(label = value, validationError = null) }
    }

    fun onDescriptionChange(value: String) {
        _uiState.update { it.copy(description = value) }
    }

    fun onDateSelected(millis: Long) {
        _uiState.update { it.copy(dateMillis = millis) }
    }

    fun onAmountChange(value: String) {
        _uiState.update { it.copy(amountInput = value, validationError = null) }
    }

    fun onExpenseTypeSelected(type: ExpenseType) {
        _uiState.update { it.copy(expenseType = type, validationError = null) }
    }

    fun onAutoOpenWhatsAppChange(enabled: Boolean) {
        _uiState.update { it.copy(autoOpenWhatsApp = enabled) }
    }

    fun onSplitUiModeSelected(mode: SplitUiMode) {
        _uiState.update { state ->
            when (mode) {
                SplitUiMode.EXACT -> {
                    val total = state.parsedTotalPaise
                    if (total != null && total > 0L && state.selectedParticipants.isNotEmpty() &&
                        state.userCustomAmountInput.isBlank() &&
                        state.selectedParticipants.all { it.customAmountInput.isBlank() }
                    ) {
                        val shares = MoneyCalculator.calculateEqualSplit(total, state.selectedParticipants.size + 1)
                        return@update state.copy(
                            splitUiMode = mode,
                            userCustomAmountInput = MoneyCalculator.formatPlainAmount(shares[0]),
                            selectedParticipants = state.selectedParticipants.mapIndexed { idx, p ->
                                p.copy(customAmountInput = MoneyCalculator.formatPlainAmount(shares[idx + 1]))
                            },
                            validationError = null
                        )
                    }
                }
                SplitUiMode.PERCENT -> {
                    if (state.selectedParticipants.isNotEmpty() &&
                        state.userPercentInput.isBlank() &&
                        state.selectedParticipants.all { it.percentInput.isBlank() }
                    ) {
                        val count = state.selectedParticipants.size + 1
                        val pctList = MoneyCalculator.calculateEqualSplit(10_000L, count)
                        return@update state.copy(
                            splitUiMode = mode,
                            userPercentInput = MoneyCalculator.formatPlainAmount(pctList[0]),
                            selectedParticipants = state.selectedParticipants.mapIndexed { idx, p ->
                                p.copy(percentInput = MoneyCalculator.formatPlainAmount(pctList[idx + 1]))
                            },
                            validationError = null
                        )
                    }
                }
                SplitUiMode.EQUALLY -> Unit
            }
            state.copy(splitUiMode = mode, validationError = null)
        }
    }

    fun onUserCustomAmountChange(value: String) {
        _uiState.update { it.copy(userCustomAmountInput = value, validationError = null) }
    }

    fun onParticipantCustomAmountChange(personId: Long, value: String) {
        _uiState.update { state ->
            state.copy(
                selectedParticipants = state.selectedParticipants.map {
                    if (it.person.id == personId) it.copy(customAmountInput = value) else it
                },
                validationError = null
            )
        }
    }

    fun incrementParticipantAmount(personId: Long?, deltaPaise: Long) {
        _uiState.update { state ->
            if (personId == null) {
                val cur = MoneyCalculator.parseRupeesToPaise(state.userCustomAmountInput) ?: 0L
                state.copy(
                    userCustomAmountInput = MoneyCalculator.formatPlainAmount(cur + deltaPaise),
                    validationError = null
                )
            } else {
                state.copy(
                    selectedParticipants = state.selectedParticipants.map { sel ->
                        if (sel.person.id == personId) {
                            val cur = MoneyCalculator.parseRupeesToPaise(sel.customAmountInput) ?: 0L
                            sel.copy(customAmountInput = MoneyCalculator.formatPlainAmount(cur + deltaPaise))
                        } else sel
                    },
                    validationError = null
                )
            }
        }
    }

    fun onUserPercentChange(value: String) {
        _uiState.update { it.copy(userPercentInput = value, validationError = null) }
    }

    fun onParticipantPercentChange(personId: Long, value: String) {
        _uiState.update { state ->
            state.copy(
                selectedParticipants = state.selectedParticipants.map {
                    if (it.person.id == personId) it.copy(percentInput = value) else it
                },
                validationError = null
            )
        }
    }

    fun incrementParticipantPercent(personId: Long?, deltaBp: Long) {
        _uiState.update { state ->
            if (personId == null) {
                val cur = AddEditExpenseUiState.parsePercentToBasisPoints(state.userPercentInput) ?: 0L
                state.copy(
                    userPercentInput = MoneyCalculator.formatPlainAmount(cur + deltaBp),
                    validationError = null
                )
            } else {
                state.copy(
                    selectedParticipants = state.selectedParticipants.map { sel ->
                        if (sel.person.id == personId) {
                            val cur = AddEditExpenseUiState.parsePercentToBasisPoints(sel.percentInput) ?: 0L
                            sel.copy(percentInput = MoneyCalculator.formatPlainAmount(cur + deltaBp))
                        } else sel
                    },
                    validationError = null
                )
            }
        }
    }

    fun distributeRemainderEvenly() {
        _uiState.update { state ->
            when (state.splitUiMode) {
                SplitUiMode.EQUALLY -> state
                SplitUiMode.EXACT -> {
                    val total = state.parsedTotalPaise ?: return@update state
                    val userCur = MoneyCalculator.parseRupeesToPaise(state.userCustomAmountInput) ?: 0L
                    val othersCur = state.selectedParticipants.map {
                        MoneyCalculator.parseRupeesToPaise(it.customAmountInput) ?: 0L
                    }
                    val remaining = total - userCur - othersCur.sum()
                    if (remaining <= 0L) return@update state

                    val zeroIndices = buildList {
                        if (userCur == 0L) add(-1)
                        othersCur.forEachIndexed { idx, amt -> if (amt == 0L) add(idx) }
                    }
                    val targetCount = if (zeroIndices.isNotEmpty()) zeroIndices.size else (1 + state.selectedParticipants.size)
                    val adds = MoneyCalculator.calculateEqualSplit(remaining, targetCount)

                    var newUser = userCur
                    val newOthers = othersCur.toMutableList()
                    if (zeroIndices.isNotEmpty()) {
                        zeroIndices.forEachIndexed { i, target ->
                            if (target == -1) newUser += adds[i] else newOthers[target] += adds[i]
                        }
                    } else {
                        newUser += adds[0]
                        for (i in newOthers.indices) newOthers[i] += adds[i + 1]
                    }
                    state.copy(
                        userCustomAmountInput = MoneyCalculator.formatPlainAmount(newUser),
                        selectedParticipants = state.selectedParticipants.mapIndexed { idx, sel ->
                            sel.copy(customAmountInput = MoneyCalculator.formatPlainAmount(newOthers[idx]))
                        },
                        validationError = null
                    )
                }
                SplitUiMode.PERCENT -> {
                    val userCur = AddEditExpenseUiState.parsePercentToBasisPoints(state.userPercentInput) ?: 0L
                    val othersCur = state.selectedParticipants.map {
                        AddEditExpenseUiState.parsePercentToBasisPoints(it.percentInput) ?: 0L
                    }
                    val remainingBp = 10_000L - userCur - othersCur.sum()
                    if (remainingBp <= 0L) return@update state

                    val zeroIndices = buildList {
                        if (userCur == 0L) add(-1)
                        othersCur.forEachIndexed { idx, bp -> if (bp == 0L) add(idx) }
                    }
                    val targetCount = if (zeroIndices.isNotEmpty()) zeroIndices.size else (1 + state.selectedParticipants.size)
                    val adds = MoneyCalculator.calculateEqualSplit(remainingBp, targetCount)

                    var newUser = userCur
                    val newOthers = othersCur.toMutableList()
                    if (zeroIndices.isNotEmpty()) {
                        zeroIndices.forEachIndexed { i, target ->
                            if (target == -1) newUser += adds[i] else newOthers[target] += adds[i]
                        }
                    } else {
                        newUser += adds[0]
                        for (i in newOthers.indices) newOthers[i] += adds[i + 1]
                    }
                    state.copy(
                        userPercentInput = MoneyCalculator.formatPlainAmount(newUser),
                        selectedParticipants = state.selectedParticipants.mapIndexed { idx, sel ->
                            sel.copy(percentInput = MoneyCalculator.formatPlainAmount(newOthers[idx]))
                        },
                        validationError = null
                    )
                }
            }
        }
    }

    fun toggleSplitParticipant(person: PersonEntity) {
        _uiState.update { state ->
            val exists = state.selectedParticipants.any { it.person.id == person.id }
            val updated = if (exists) {
                state.selectedParticipants.filterNot { it.person.id == person.id }
            } else {
                state.selectedParticipants + SelectedSplitParticipant(person)
            }
            state.copy(selectedParticipants = updated, validationError = null)
        }
    }

    fun selectPaidForPerson(person: PersonEntity) {
        _uiState.update { it.copy(paidForPerson = person, validationError = null) }
    }

    fun onPersonalPaidByOtherChange(paidByOther: Boolean) {
        _uiState.update {
            it.copy(
                personalPaidByOther = paidByOther,
                validationError = null
            )
        }
    }

    fun selectPersonalPaidByPerson(person: PersonEntity) {
        _uiState.update {
            it.copy(
                personalPaidByOther = true,
                personalPaidByPerson = person,
                validationError = null
            )
        }
    }

    fun addOrSelectContact(name: String, phone: String, upiId: String?) {
        viewModelScope.launch {
            runCatching {
                repository.upsertPerson(name, phone, upiId)
            }.onSuccess { person ->
                _uiState.update { state ->
                    when (state.expenseType) {
                        ExpenseType.PAID_FOR_SOMEONE -> state.copy(
                            paidForPerson = person,
                            validationError = null
                        )
                        ExpenseType.SPLIT -> {
                            val exists = state.selectedParticipants.any { it.person.id == person.id }
                            state.copy(
                                selectedParticipants = if (exists) {
                                    state.selectedParticipants
                                } else {
                                    state.selectedParticipants + SelectedSplitParticipant(person)
                                },
                                validationError = null
                            )
                        }
                        ExpenseType.PERSONAL -> state.copy(
                            personalPaidByOther = true,
                            personalPaidByPerson = person,
                            validationError = null
                        )
                    }
                }
            }.onFailure { err ->
                _uiState.update { it.copy(validationError = err.message ?: "Failed to save contact") }
            }
        }
    }

    fun saveExpense() {
        val state = _uiState.value
        if (state.isSaving) return

        val trimmedLabel = state.label.trim()
        if (trimmedLabel.isEmpty()) {
            _uiState.update { it.copy(validationError = "Expense label is required") }
            return
        }

        val totalPaise = MoneyCalculator.parseRupeesToPaise(state.amountInput)
        if (totalPaise == null || totalPaise <= 0L) {
            _uiState.update { it.copy(validationError = "Enter a valid positive amount") }
            return
        }

        val request = when (state.expenseType) {
            ExpenseType.PERSONAL -> {
                if (state.personalPaidByOther) {
                    val payer = state.personalPaidByPerson
                    if (payer == null) {
                        _uiState.update {
                            it.copy(validationError = "Select who spent for this personal expense")
                        }
                        return
                    }
                    SaveExpenseRequest(
                        label = trimmedLabel,
                        description = state.description,
                        date = state.dateMillis,
                        totalAmountPaise = totalPaise,
                        expenseType = ExpenseType.PERSONAL,
                        personalPaidByOther = true,
                        paidByPersonId = payer.id
                    )
                } else {
                    SaveExpenseRequest(
                        label = trimmedLabel,
                        description = state.description,
                        date = state.dateMillis,
                        totalAmountPaise = totalPaise,
                        expenseType = ExpenseType.PERSONAL
                    )
                }
            }

            ExpenseType.PAID_FOR_SOMEONE -> {
                val target = state.paidForPerson
                if (target == null) {
                    _uiState.update { it.copy(validationError = "Select the person you paid for") }
                    return
                }
                SaveExpenseRequest(
                    label = trimmedLabel,
                    description = state.description,
                    date = state.dateMillis,
                    totalAmountPaise = totalPaise,
                    expenseType = ExpenseType.PAID_FOR_SOMEONE,
                    participantShares = listOf(ParticipantShareInput(personId = target.id))
                )
            }

            ExpenseType.SPLIT -> {
                if (state.selectedParticipants.isEmpty()) {
                    _uiState.update { it.copy(validationError = "Select at least one person to split with") }
                    return
                }

                when (state.splitUiMode) {
                    SplitUiMode.EQUALLY -> SaveExpenseRequest(
                        label = trimmedLabel,
                        description = state.description,
                        date = state.dateMillis,
                        totalAmountPaise = totalPaise,
                        expenseType = ExpenseType.SPLIT,
                        splitMethod = SplitMethod.EQUAL,
                        includeUserInSplit = true,
                        participantShares = state.selectedParticipants.map {
                            ParticipantShareInput(personId = it.person.id)
                        }
                    )

                    SplitUiMode.EXACT -> {
                        val userShare = MoneyCalculator.parseRupeesToPaise(state.userCustomAmountInput)
                        if (userShare == null) {
                            _uiState.update {
                                it.copy(validationError = "Enter a valid custom share for ${state.userDisplayName}")
                            }
                            return
                        }
                        val personShares = mutableListOf<ParticipantShareInput>()
                        val allShares = mutableListOf(userShare)
                        for (sel in state.selectedParticipants) {
                            val parsed = MoneyCalculator.parseRupeesToPaise(sel.customAmountInput)
                            if (parsed == null) {
                                _uiState.update {
                                    it.copy(validationError = "Enter a valid custom share for ${sel.person.name}")
                                }
                                return
                            }
                            allShares.add(parsed)
                            personShares.add(ParticipantShareInput(sel.person.id, parsed))
                        }

                        when (val validation = MoneyCalculator.validateCustomSplit(totalPaise, allShares)) {
                            SplitValidationResult.Valid -> Unit
                            SplitValidationResult.NegativeAmount -> {
                                _uiState.update { it.copy(validationError = "Custom shares cannot be negative") }
                                return
                            }
                            is SplitValidationResult.Mismatch -> {
                                val diff = validation.differencePaise
                                val msg = if (diff > 0) {
                                    "Custom split is short by ${MoneyCalculator.formatRupees(diff, state.currencySymbol)}"
                                } else {
                                    "Custom split exceeds total by ${MoneyCalculator.formatRupees(-diff, state.currencySymbol)}"
                                }
                                _uiState.update { it.copy(validationError = msg) }
                                return
                            }
                            else -> {
                                _uiState.update { it.copy(validationError = "Invalid custom split values") }
                                return
                            }
                        }

                        SaveExpenseRequest(
                            label = trimmedLabel,
                            description = state.description,
                            date = state.dateMillis,
                            totalAmountPaise = totalPaise,
                            expenseType = ExpenseType.SPLIT,
                            splitMethod = SplitMethod.CUSTOM,
                            includeUserInSplit = true,
                            userCustomSharePaise = userShare,
                            participantShares = personShares
                        )
                    }

                    SplitUiMode.PERCENT -> {
                        val userBp = AddEditExpenseUiState.parsePercentToBasisPoints(state.userPercentInput)
                        if (userBp == null) {
                            _uiState.update {
                                it.copy(validationError = "Enter a valid percentage for ${state.userDisplayName}")
                            }
                            return
                        }
                        val otherBps = mutableListOf<Long>()
                        for (sel in state.selectedParticipants) {
                            val bp = AddEditExpenseUiState.parsePercentToBasisPoints(sel.percentInput)
                            if (bp == null) {
                                _uiState.update {
                                    it.copy(validationError = "Enter a valid percentage for ${sel.person.name}")
                                }
                                return
                            }
                            otherBps.add(bp)
                        }
                        val totalBp = userBp + otherBps.sum()
                        if (totalBp != 10_000L) {
                            val diffPct = MoneyCalculator.formatPlainAmount(kotlin.math.abs(10_000L - totalBp))
                            val msg = if (totalBp < 10_000L) {
                                "Percentages must total 100% ($diffPct% left)"
                            } else {
                                "Percentages exceed 100% by $diffPct%"
                            }
                            _uiState.update { it.copy(validationError = msg) }
                            return
                        }

                        val shares = state.computePercentPaiseShares(totalPaise) ?: emptyList()
                        val personShares = state.selectedParticipants.mapIndexed { idx, sel ->
                            ParticipantShareInput(sel.person.id, shares[idx + 1])
                        }

                        SaveExpenseRequest(
                            label = trimmedLabel,
                            description = state.description,
                            date = state.dateMillis,
                            totalAmountPaise = totalPaise,
                            expenseType = ExpenseType.SPLIT,
                            splitMethod = SplitMethod.CUSTOM,
                            includeUserInSplit = true,
                            userCustomSharePaise = shares[0],
                            participantShares = personShares
                        )
                    }
                }
            }
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true, validationError = null) }
            runCatching {
                val editId = state.editingExpenseId
                if (editId != null) {
                    repository.updateExpense(editId, request)
                    editId
                } else {
                    repository.addExpense(request)
                }
            }.onSuccess { savedId ->
                _uiState.update { it.copy(isSaving = false) }
                val shouldAutoRemind = !state.isEditMode &&
                    state.autoOpenWhatsApp &&
                    state.expenseType != ExpenseType.PERSONAL
                _events.emit(AddEditExpenseEvent.Saved(savedId, shouldAutoRemind))
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isSaving = false,
                        validationError = err.message ?: "Could not save expense"
                    )
                }
            }
        }
    }
}
