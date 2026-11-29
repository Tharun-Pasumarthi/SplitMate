package com.splitmate.app.data.repository

import androidx.room.withTransaction
import com.splitmate.app.data.local.SplitMateDao
import com.splitmate.app.data.local.SplitMateDatabase
import com.splitmate.app.data.local.entity.ExpenseEntity
import com.splitmate.app.data.local.entity.ExpenseParticipantEntity
import com.splitmate.app.data.local.entity.ExpenseWithDetails
import com.splitmate.app.data.local.entity.PaymentEntity
import com.splitmate.app.data.local.entity.PaymentWithDetails
import com.splitmate.app.data.local.entity.PersonEntity
import com.splitmate.app.data.local.entity.ReminderEntity
import com.splitmate.app.data.local.entity.ReminderWithPerson
import com.splitmate.app.data.local.entity.UserProfileEntity
import com.splitmate.app.data.integration.UpiHelper
import com.splitmate.app.domain.model.ExpenseType
import com.splitmate.app.domain.model.PaymentMethod
import com.splitmate.app.domain.model.PaymentStatus
import com.splitmate.app.domain.model.ReminderType
import com.splitmate.app.domain.model.SplitMethod
import com.splitmate.app.domain.util.DashboardSummary
import com.splitmate.app.domain.util.ExpenseSummaryInput
import com.splitmate.app.domain.util.MoneyCalculator
import com.splitmate.app.domain.util.ParticipantSummaryInput
import com.splitmate.app.domain.util.SplitValidationResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

data class SaveExpenseRequest(
    val label: String,
    val description: String?,
    val date: Long,
    val totalAmountPaise: Long,
    val expenseType: ExpenseType,
    val splitMethod: SplitMethod? = null,
    val includeUserInSplit: Boolean = true,
    val userCustomSharePaise: Long = 0L,
    val participantShares: List<ParticipantShareInput> = emptyList(),
    val personalPaidByOther: Boolean = false,
    val paidByPersonId: Long? = null
)

data class ParticipantShareInput(
    val personId: Long,
    val customSharePaise: Long = 0L
)

data class PersonWithBalance(
    val person: PersonEntity,
    val totalOwedPaise: Long,
    val totalPaidPaise: Long,
    val outstandingPaise: Long,
    val pendingExpenseCount: Int
)

data class PersonDetail(
    val person: PersonEntity,
    val totalOwedPaise: Long,
    val totalPaidPaise: Long,
    val outstandingPaise: Long,
    val relatedExpenses: List<PersonExpenseItem>,
    val payments: List<PaymentWithDetails>,
    val reminders: List<ReminderWithPerson>,
    val repayExpenses: List<ExpenseWithDetails> = emptyList(),
    val totalToRepayPaise: Long = 0L
)

data class PersonExpenseItem(
    val expense: ExpenseEntity,
    val participant: ExpenseParticipantEntity
)

data class PaymentHistoryItem(
    val payment: PaymentEntity,
    val debtorName: String,
    val expenseLabel: String,
    val expenseDescription: String?,
    val currentPaymentStatus: PaymentStatus
)

@Singleton
class SplitMateRepository @Inject constructor(
    private val database: SplitMateDatabase,
    private val dao: SplitMateDao
) {

    fun observeDashboardSummary(): Flow<DashboardSummary> {
        return dao.observeAllExpensesWithDetails().map { list ->
            val inputs = list.map { item ->
                ExpenseSummaryInput(
                    expenseType = item.expense.expenseType,
                    totalAmountPaise = item.expense.totalAmountPaise,
                    participants = item.participants.map { p ->
                        ParticipantSummaryInput(
                            isUser = p.participant.isUser,
                            shareAmountPaise = p.participant.shareAmountPaise,
                            paidAmountPaise = p.participant.paidAmountPaise,
                            paymentStatus = p.participant.paymentStatus
                        )
                    }
                )
            }
            MoneyCalculator.computeDashboardSummary(inputs)
        }
    }

    fun observeAllExpenses(): Flow<List<ExpenseWithDetails>> {
        return dao.observeAllExpensesWithDetails()
    }

    fun observeExpense(expenseId: Long): Flow<ExpenseWithDetails?> {
        return dao.observeExpenseWithDetails(expenseId)
    }

    fun observeAllPaymentHistory(): Flow<List<PaymentHistoryItem>> {
        return combine(
            dao.observeAllPaymentsWithDetails(),
            dao.observeAllParticipants()
        ) { payments, participants ->
            val participantLookup = participants
                .filter { !it.isUser && it.personId != null }
                .associateBy { it.expenseId to it.personId!! }

            payments.map { item ->
                val participant = participantLookup[item.payment.expenseId to item.payment.personId]
                PaymentHistoryItem(
                    payment = item.payment,
                    debtorName = item.person?.name ?: "Contact",
                    expenseLabel = item.expense?.label ?: "Expense",
                    expenseDescription = item.expense?.description,
                    currentPaymentStatus = participant?.paymentStatus ?: PaymentStatus.PAID
                )
            }
        }
    }

    fun observeUserProfile(): Flow<UserProfileEntity> {
        return dao.observeUserProfile().map { it ?: UserProfileEntity() }
    }

    suspend fun saveUserProfile(
        displayName: String,
        upiId: String,
        upiRequestsEnabled: Boolean
    ) {
        val cleanUpi = upiId.trim()
        if (cleanUpi.isNotEmpty()) {
            require(UpiHelper.isValidUpiId(cleanUpi)) {
                "Invalid UPI ID format. Use username@bank"
            }
        }
        val cleanName = displayName.trim().ifEmpty { "You" }
        dao.upsertUserProfile(
            UserProfileEntity(
                id = 1L,
                displayName = cleanName,
                upiId = cleanUpi,
                upiRequestsEnabled = upiRequestsEnabled,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun getExpenseOnce(expenseId: Long): ExpenseWithDetails? {
        return dao.getExpenseWithDetailsOnce(expenseId)
    }

    fun observeAllPeople(): Flow<List<PersonEntity>> {
        return dao.observeAllPeople()
    }

    fun observeAllPeopleWithBalances(): Flow<List<PersonWithBalance>> {
        return combine(
            dao.observeAllPeople(),
            dao.observeAllParticipants()
        ) { people, allParticipants ->
            val grouped = allParticipants
                .filter { !it.isUser && it.personId != null }
                .groupBy { it.personId!! }

            people.map { person ->
                val records = grouped[person.id].orEmpty()
                val owed = records.sumOf { it.shareAmountPaise }
                val paid = records.sumOf { it.paidAmountPaise }
                val outstanding = records.sumOf { it.remainingPaise }
                val pendingCount = records.count { it.remainingPaise > 0L && it.paymentStatus != PaymentStatus.PAID }
                PersonWithBalance(
                    person = person,
                    totalOwedPaise = owed,
                    totalPaidPaise = paid,
                    outstandingPaise = outstanding,
                    pendingExpenseCount = pendingCount
                )
            }
        }
    }

    fun observePersonDetail(personId: Long): Flow<PersonDetail?> {
        return combine(
            dao.observePersonById(personId),
            dao.observeAllExpensesWithDetails(),
            dao.observePaymentsForPerson(personId),
            dao.observeRemindersForPerson(personId)
        ) { person, allExpenses, payments, reminders ->
            person ?: return@combine null

            val relatedItems = allExpenses.mapNotNull { expenseWithDetails ->
                val match = expenseWithDetails.participants.firstOrNull {
                    !it.participant.isUser && it.participant.personId == personId
                } ?: return@mapNotNull null

                PersonExpenseItem(
                    expense = expenseWithDetails.expense,
                    participant = match.participant
                )
            }

            val totalOwed = relatedItems.sumOf { it.participant.shareAmountPaise }
            val totalPaid = relatedItems.sumOf { it.participant.paidAmountPaise }
            val outstanding = relatedItems.sumOf { it.participant.remainingPaise }
            val repayExpenses = allExpenses.filter {
                it.expense.expenseType == ExpenseType.PERSONAL &&
                    it.expense.personalPaidByOther &&
                    it.expense.paidByPersonId == personId
            }
            val totalToRepay = repayExpenses.sumOf { it.expense.remainingRepaymentPaise }

            PersonDetail(
                person = person,
                totalOwedPaise = totalOwed,
                totalPaidPaise = totalPaid,
                outstandingPaise = outstanding,
                relatedExpenses = relatedItems,
                payments = payments,
                reminders = reminders,
                repayExpenses = repayExpenses,
                totalToRepayPaise = totalToRepay
            )
        }
    }

    suspend fun addExpense(request: SaveExpenseRequest): Long {
        val participantsToSave = buildAndValidateParticipants(request)
        val isPersonalRepay = request.expenseType == ExpenseType.PERSONAL && request.personalPaidByOther
        if (isPersonalRepay) {
            require(request.paidByPersonId != null && request.paidByPersonId > 0L) {
                "Select who paid for this personal expense"
            }
        }
        return database.withTransaction {
            val now = System.currentTimeMillis()
            val expenseId = dao.insertExpense(
                ExpenseEntity(
                    label = request.label.trim(),
                    description = request.description?.trim()?.ifBlank { null },
                    date = request.date,
                    totalAmountPaise = request.totalAmountPaise,
                    expenseType = request.expenseType,
                    splitMethod = if (request.expenseType == ExpenseType.SPLIT) request.splitMethod else null,
                    personalPaidByOther = isPersonalRepay,
                    paidByPersonId = if (isPersonalRepay) request.paidByPersonId else null,
                    repaidAmountPaise = 0L,
                    repaymentStatus = if (isPersonalRepay) PaymentStatus.PENDING else null,
                    createdAt = now,
                    updatedAt = now
                )
            )
            if (participantsToSave.isNotEmpty()) {
                dao.insertParticipants(
                    participantsToSave.map { it.copy(expenseId = expenseId) }
                )
            }
            expenseId
        }
    }

    suspend fun updateExpense(expenseId: Long, request: SaveExpenseRequest) {
        val newParticipants = buildAndValidateParticipants(request)
        val isPersonalRepay = request.expenseType == ExpenseType.PERSONAL && request.personalPaidByOther
        if (isPersonalRepay) {
            require(request.paidByPersonId != null && request.paidByPersonId > 0L) {
                "Select who paid for this personal expense"
            }
        }
        database.withTransaction {
            val existing = dao.getExpenseWithDetailsOnce(expenseId)
                ?: throw IllegalArgumentException("Expense not found")

            val existingRepaid = if (isPersonalRepay && existing.expense.personalPaidByOther) {
                existing.expense.repaidAmountPaise.also { repaid ->
                    if (repaid > request.totalAmountPaise) {
                        throw IllegalArgumentException(
                            "Amount cannot be less than already repaid (${MoneyCalculator.formatRupees(repaid)})"
                        )
                    }
                }
            } else {
                0L
            }

            val existingNonUserByPerson = existing.participants
                .map { it.participant }
                .filter { !it.isUser && it.personId != null }
                .associateBy { it.personId!! }

            val newPersonIds = newParticipants.mapNotNull { it.personId }.toSet()

            // Remove payments belonging to participants removed from the expense
            for ((personId, _) in existingNonUserByPerson) {
                if (personId !in newPersonIds) {
                    dao.deletePaymentsForExpenseAndPerson(expenseId, personId)
                }
            }

            // Reconcile paid amounts cleanly for participants still in the expense
            val reconciledParticipants = newParticipants.map { candidate ->
                if (candidate.isUser || candidate.personId == null) {
                    candidate.copy(expenseId = expenseId)
                } else {
                    val prev = existingNonUserByPerson[candidate.personId]
                    val existingPaid = prev?.paidAmountPaise ?: 0L
                    if (existingPaid > candidate.shareAmountPaise) {
                        throw IllegalArgumentException(
                            "New share cannot be less than already recorded payments (${
                                MoneyCalculator.formatRupees(existingPaid)
                            })"
                        )
                    }
                    candidate.copy(
                        expenseId = expenseId,
                        paidAmountPaise = existingPaid,
                        paymentStatus = MoneyCalculator.determinePaymentStatus(
                            owedPaise = candidate.shareAmountPaise,
                            paidPaise = existingPaid
                        )
                    )
                }
            }

            dao.updateExpense(
                existing.expense.copy(
                    label = request.label.trim(),
                    description = request.description?.trim()?.ifBlank { null },
                    date = request.date,
                    totalAmountPaise = request.totalAmountPaise,
                    expenseType = request.expenseType,
                    splitMethod = if (request.expenseType == ExpenseType.SPLIT) request.splitMethod else null,
                    personalPaidByOther = isPersonalRepay,
                    paidByPersonId = if (isPersonalRepay) request.paidByPersonId else null,
                    repaidAmountPaise = existingRepaid,
                    repaymentStatus = if (isPersonalRepay) {
                        MoneyCalculator.determinePaymentStatus(request.totalAmountPaise, existingRepaid)
                    } else {
                        null
                    },
                    updatedAt = System.currentTimeMillis()
                )
            )
            dao.deleteParticipantsByExpenseId(expenseId)
            if (reconciledParticipants.isNotEmpty()) {
                dao.insertParticipants(reconciledParticipants)
            }
        }
    }

    suspend fun deleteExpense(expenseId: Long) {
        database.withTransaction {
            dao.deleteExpenseById(expenseId)
        }
    }

    suspend fun recordPersonalRepayment(expenseId: Long, amountPaise: Long) {
        require(amountPaise > 0L) { "Repayment amount must be greater than zero" }
        database.withTransaction {
            val details = dao.getExpenseWithDetailsOnce(expenseId)
                ?: throw IllegalArgumentException("Expense not found")
            val expense = details.expense
            require(expense.expenseType == ExpenseType.PERSONAL && expense.personalPaidByOther) {
                "Expense does not have a pending personal repayment"
            }
            val remaining = expense.remainingRepaymentPaise
            require(amountPaise <= remaining) {
                "Repayment cannot exceed remaining balance of ${MoneyCalculator.formatRupees(remaining)}"
            }
            val newRepaid = expense.repaidAmountPaise + amountPaise
            val newStatus = MoneyCalculator.determinePaymentStatus(
                owedPaise = expense.totalAmountPaise,
                paidPaise = newRepaid
            )
            dao.updateExpense(
                expense.copy(
                    repaidAmountPaise = newRepaid,
                    repaymentStatus = newStatus,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
    }

    suspend fun recordPayment(
        expenseId: Long,
        personId: Long,
        amountPaise: Long,
        paymentDate: Long,
        method: PaymentMethod,
        notes: String?
    ) {
        require(amountPaise > 0L) { "Payment amount must be greater than zero" }

        database.withTransaction {
            val participant = dao.getParticipant(expenseId, personId)
                ?: throw IllegalArgumentException("Participant record not found")

            val remaining = participant.remainingPaise
            require(amountPaise <= remaining) {
                "Payment cannot exceed remaining balance of ${MoneyCalculator.formatRupees(remaining)}"
            }

            dao.insertPayment(
                PaymentEntity(
                    expenseId = expenseId,
                    personId = personId,
                    amountPaise = amountPaise,
                    paymentDate = paymentDate,
                    paymentMethod = method,
                    notes = notes?.trim()?.ifBlank { null }
                )
            )

            val newPaid = participant.paidAmountPaise + amountPaise
            val newStatus = MoneyCalculator.determinePaymentStatus(
                owedPaise = participant.shareAmountPaise,
                paidPaise = newPaid
            )
            dao.updateParticipant(
                participant.copy(
                    paidAmountPaise = newPaid,
                    paymentStatus = newStatus
                )
            )
        }
    }

    /**
     * Records a payment against a person's overall balance by allocating across their
     * oldest unpaid expenses first, inside a single atomic transaction.
     */
    suspend fun recordPersonPayment(
        personId: Long,
        amountPaise: Long,
        paymentDate: Long,
        method: PaymentMethod,
        notes: String?
    ) {
        require(amountPaise > 0L) { "Payment amount must be greater than zero" }

        database.withTransaction {
            val allExpenses = dao.getAllExpensesWithDetailsOnce()
                .sortedBy { it.expense.date }

            val openParticipations = allExpenses.mapNotNull { details ->
                details.participants
                    .map { it.participant }
                    .firstOrNull { !it.isUser && it.personId == personId && it.remainingPaise > 0L }
            }

            val totalRemaining = openParticipations.sumOf { it.remainingPaise }
            require(amountPaise <= totalRemaining) {
                "Payment cannot exceed total outstanding balance of ${MoneyCalculator.formatRupees(totalRemaining)}"
            }

            var leftToAllocate = amountPaise
            for (participant in openParticipations) {
                if (leftToAllocate <= 0L) break
                val allocation = minOf(leftToAllocate, participant.remainingPaise)
                dao.insertPayment(
                    PaymentEntity(
                        expenseId = participant.expenseId,
                        personId = personId,
                        amountPaise = allocation,
                        paymentDate = paymentDate,
                        paymentMethod = method,
                        notes = notes?.trim()?.ifBlank { null }
                    )
                )
                val newPaid = participant.paidAmountPaise + allocation
                dao.updateParticipant(
                    participant.copy(
                        paidAmountPaise = newPaid,
                        paymentStatus = MoneyCalculator.determinePaymentStatus(
                            owedPaise = participant.shareAmountPaise,
                            paidPaise = newPaid
                        )
                    )
                )
                leftToAllocate -= allocation
            }
        }
    }

    suspend fun recordReminderAttempt(
        expenseId: Long?,
        personId: Long,
        amountPaise: Long,
        type: ReminderType = ReminderType.WHATSAPP
    ) {
        dao.insertReminder(
            ReminderEntity(
                expenseId = expenseId,
                personId = personId,
                reminderDate = System.currentTimeMillis(),
                reminderType = type,
                amountPaise = amountPaise
            )
        )
    }

    suspend fun upsertPerson(name: String, phoneNumber: String, upiId: String? = null): PersonEntity {
        val cleanName = name.trim()
        val cleanPhone = phoneNumber.trim()
        val cleanUpi = upiId?.trim()?.ifBlank { null }
        require(cleanName.isNotEmpty()) { "Contact name cannot be empty" }

        return database.withTransaction {
            val existing = if (cleanPhone.isNotEmpty()) dao.getPersonByPhone(cleanPhone) else null
            if (existing != null) {
                val updated = existing.copy(
                    name = cleanName,
                    upiId = cleanUpi ?: existing.upiId
                )
                dao.updatePerson(updated)
                updated
            } else {
                val newPerson = PersonEntity(
                    name = cleanName,
                    phoneNumber = cleanPhone,
                    upiId = cleanUpi
                )
                val id = dao.insertPerson(newPerson)
                newPerson.copy(id = id)
            }
        }
    }

    suspend fun updatePerson(person: PersonEntity) {
        require(person.name.isNotBlank()) { "Name cannot be empty" }
        dao.updatePerson(
            person.copy(
                name = person.name.trim(),
                phoneNumber = person.phoneNumber.trim(),
                upiId = person.upiId?.trim()?.ifBlank { null }
            )
        )
    }

    suspend fun deletePersonIfUnused(personId: Long): Boolean {
        return database.withTransaction {
            val linkedCount = dao.countExpenseLinksForPerson(personId)
            if (linkedCount > 0) {
                false
            } else {
                dao.deletePersonById(personId)
                true
            }
        }
    }

    suspend fun clearAllData() {
        database.withTransaction {
            dao.deleteAllExpenseReminderStates()
            dao.deleteAllReminders()
            dao.deleteAllPayments()
            dao.deleteAllParticipants()
            dao.deleteAllExpenses()
            dao.deleteAllPeople()
        }
    }

    suspend fun getSnapshotForExport(): ExportSnapshot {
        return database.withTransaction {
            ExportSnapshot(
                people = dao.getAllPeopleOnce(),
                expenses = dao.getAllExpensesWithDetailsOnce(),
                payments = dao.getAllPaymentsOnce()
            )
        }
    }

    suspend fun importSnapshot(snapshot: ImportSnapshot) {
        database.withTransaction {
            dao.deleteAllExpenseReminderStates()
            dao.deleteAllReminders()
            dao.deleteAllPayments()
            dao.deleteAllParticipants()
            dao.deleteAllExpenses()
            dao.deleteAllPeople()

            val personIdMap = mutableMapOf<Long, Long>()
            for (person in snapshot.people) {
                val newId = dao.insertPerson(person.copy(id = 0L))
                personIdMap[person.id] = newId
            }

            val expenseIdMap = mutableMapOf<Long, Long>()
            for (expense in snapshot.expenses) {
                val newExpenseId = dao.insertExpense(expense.copy(id = 0L))
                expenseIdMap[expense.id] = newExpenseId
            }

            val mappedParticipants = snapshot.participants.mapNotNull { participant ->
                val newExpenseId = expenseIdMap[participant.expenseId] ?: return@mapNotNull null
                val newPersonId = participant.personId?.let { oldPid ->
                    personIdMap[oldPid] ?: return@mapNotNull null
                }
                participant.copy(
                    id = 0L,
                    expenseId = newExpenseId,
                    personId = newPersonId
                )
            }
            if (mappedParticipants.isNotEmpty()) {
                dao.insertParticipants(mappedParticipants)
            }

            for (payment in snapshot.payments) {
                val newExpenseId = expenseIdMap[payment.expenseId] ?: continue
                val newPersonId = personIdMap[payment.personId] ?: continue
                dao.insertPayment(
                    payment.copy(
                        id = 0L,
                        expenseId = newExpenseId,
                        personId = newPersonId
                    )
                )
            }
        }
    }

    private fun buildAndValidateParticipants(request: SaveExpenseRequest): List<ExpenseParticipantEntity> {
        require(request.label.isNotBlank()) { "Expense label is required" }
        require(request.totalAmountPaise > 0L) { "Total amount must be greater than zero" }

        return when (request.expenseType) {
            ExpenseType.PERSONAL -> emptyList()

            ExpenseType.PAID_FOR_SOMEONE -> {
                require(request.participantShares.size == 1) {
                    "Select exactly one person for 'I paid for someone'"
                }
                val target = request.participantShares.first()
                listOf(
                    ExpenseParticipantEntity(
                        expenseId = 0L,
                        personId = target.personId,
                        shareAmountPaise = request.totalAmountPaise,
                        paidAmountPaise = 0L,
                        isUser = false,
                        paymentStatus = PaymentStatus.PENDING
                    )
                )
            }

            ExpenseType.SPLIT -> {
                val uniquePeople = request.participantShares.distinctBy { it.personId }
                require(uniquePeople.isNotEmpty()) {
                    "Select at least one person to split with"
                }

                val method = request.splitMethod ?: SplitMethod.EQUAL
                when (method) {
                    SplitMethod.EQUAL -> {
                        val totalParticipants = uniquePeople.size + if (request.includeUserInSplit) 1 else 0
                        val shares = MoneyCalculator.calculateEqualSplit(
                            totalPaise = request.totalAmountPaise,
                            participantCount = totalParticipants
                        )
                        val result = mutableListOf<ExpenseParticipantEntity>()
                        var idx = 0
                        if (request.includeUserInSplit) {
                            val userShare = shares[idx++]
                            result.add(
                                ExpenseParticipantEntity(
                                    expenseId = 0L,
                                    personId = null,
                                    shareAmountPaise = userShare,
                                    paidAmountPaise = userShare,
                                    isUser = true,
                                    paymentStatus = PaymentStatus.PAID
                                )
                            )
                        }
                        for (personShare in uniquePeople) {
                            val share = shares[idx++]
                            result.add(
                                ExpenseParticipantEntity(
                                    expenseId = 0L,
                                    personId = personShare.personId,
                                    shareAmountPaise = share,
                                    paidAmountPaise = 0L,
                                    isUser = false,
                                    paymentStatus = PaymentStatus.PENDING
                                )
                            )
                        }
                        result
                    }

                    SplitMethod.CUSTOM -> {
                        val allShares = mutableListOf<Long>()
                        if (request.includeUserInSplit) {
                            allShares.add(request.userCustomSharePaise)
                        }
                        uniquePeople.forEach { allShares.add(it.customSharePaise) }

                        when (val validation = MoneyCalculator.validateCustomSplit(request.totalAmountPaise, allShares)) {
                            is SplitValidationResult.Valid -> Unit
                            is SplitValidationResult.EmptyParticipants ->
                                throw IllegalArgumentException("At least one participant is required")
                            is SplitValidationResult.NegativeAmount ->
                                throw IllegalArgumentException("Split amounts cannot be negative")
                            is SplitValidationResult.ZeroTotal ->
                                throw IllegalArgumentException("Total amount must be greater than zero")
                            is SplitValidationResult.Mismatch ->
                                throw IllegalArgumentException(
                                    "Custom shares (${MoneyCalculator.formatRupees(validation.actualPaise)}) must equal ${
                                        MoneyCalculator.formatRupees(validation.expectedPaise)
                                    }"
                                )
                        }

                        val result = mutableListOf<ExpenseParticipantEntity>()
                        if (request.includeUserInSplit) {
                            result.add(
                                ExpenseParticipantEntity(
                                    expenseId = 0L,
                                    personId = null,
                                    shareAmountPaise = request.userCustomSharePaise,
                                    paidAmountPaise = request.userCustomSharePaise,
                                    isUser = true,
                                    paymentStatus = PaymentStatus.PAID
                                )
                            )
                        }
                        for (personShare in uniquePeople) {
                            val share = personShare.customSharePaise
                            result.add(
                                ExpenseParticipantEntity(
                                    expenseId = 0L,
                                    personId = personShare.personId,
                                    shareAmountPaise = share,
                                    paidAmountPaise = 0L,
                                    isUser = false,
                                    paymentStatus = MoneyCalculator.determinePaymentStatus(share, 0L)
                                )
                            )
                        }
                        result
                    }
                }
            }
        }
    }
}

data class ExportSnapshot(
    val people: List<PersonEntity>,
    val expenses: List<ExpenseWithDetails>,
    val payments: List<PaymentEntity>
)

data class ImportSnapshot(
    val people: List<PersonEntity>,
    val expenses: List<ExpenseEntity>,
    val participants: List<ExpenseParticipantEntity>,
    val payments: List<PaymentEntity>
)
