package com.splitmate.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.splitmate.app.data.local.entity.ExpenseEntity
import com.splitmate.app.data.local.entity.ExpenseParticipantEntity
import com.splitmate.app.data.local.entity.ExpenseReminderStateEntity
import com.splitmate.app.data.local.entity.ExpenseWithDetails
import com.splitmate.app.data.local.entity.PaymentEntity
import com.splitmate.app.data.local.entity.PaymentWithDetails
import com.splitmate.app.data.local.entity.PersonEntity
import com.splitmate.app.data.local.entity.ReminderEntity
import com.splitmate.app.data.local.entity.ReminderWithPerson
import com.splitmate.app.data.local.entity.UserProfileEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SplitMateDao {

    @Transaction
    @Query("SELECT * FROM expenses ORDER BY date DESC, createdAt DESC, id DESC")
    fun observeAllExpensesWithDetails(): Flow<List<ExpenseWithDetails>>

    @Transaction
    @Query("SELECT * FROM expenses ORDER BY date DESC, createdAt DESC, id DESC")
    suspend fun getAllExpensesWithDetailsOnce(): List<ExpenseWithDetails>

    @Transaction
    @Query("SELECT * FROM expenses WHERE id = :expenseId")
    fun observeExpenseWithDetails(expenseId: Long): Flow<ExpenseWithDetails?>

    @Transaction
    @Query("SELECT * FROM expenses WHERE id = :expenseId")
    suspend fun getExpenseWithDetailsOnce(expenseId: Long): ExpenseWithDetails?

    @Query("SELECT * FROM people ORDER BY name COLLATE NOCASE ASC")
    fun observeAllPeople(): Flow<List<PersonEntity>>

    @Query("SELECT * FROM people ORDER BY name COLLATE NOCASE ASC")
    suspend fun getAllPeopleOnce(): List<PersonEntity>

    @Query("SELECT * FROM people WHERE id = :personId")
    fun observePersonById(personId: Long): Flow<PersonEntity?>

    @Query("SELECT * FROM people WHERE id = :personId")
    suspend fun getPersonById(personId: Long): PersonEntity?

    @Query("SELECT * FROM people WHERE phoneNumber = :phoneNumber LIMIT 1")
    suspend fun getPersonByPhone(phoneNumber: String): PersonEntity?

    @Query("SELECT * FROM expense_participants WHERE personId = :personId")
    fun observeParticipationsForPerson(personId: Long): Flow<List<ExpenseParticipantEntity>>

    @Query("SELECT * FROM expense_participants")
    fun observeAllParticipants(): Flow<List<ExpenseParticipantEntity>>

    @Query("SELECT * FROM expense_participants WHERE expenseId = :expenseId")
    suspend fun getParticipantsForExpense(expenseId: Long): List<ExpenseParticipantEntity>

    @Query("SELECT * FROM expense_participants WHERE expenseId = :expenseId AND personId = :personId LIMIT 1")
    suspend fun getParticipant(expenseId: Long, personId: Long): ExpenseParticipantEntity?

    @Transaction
    @Query("SELECT * FROM payments WHERE personId = :personId ORDER BY paymentDate DESC, createdAt DESC")
    fun observePaymentsForPerson(personId: Long): Flow<List<PaymentWithDetails>>

    @Query("SELECT * FROM payments WHERE expenseId = :expenseId AND personId = :personId")
    suspend fun getPaymentsForExpenseAndPerson(expenseId: Long, personId: Long): List<PaymentEntity>

    @Query("SELECT * FROM payments ORDER BY paymentDate DESC, createdAt DESC")
    suspend fun getAllPaymentsOnce(): List<PaymentEntity>

    @Transaction
    @Query("SELECT * FROM payments ORDER BY paymentDate DESC, createdAt DESC")
    fun observeAllPaymentsWithDetails(): Flow<List<PaymentWithDetails>>

    @Query("SELECT * FROM user_profile WHERE id = 1")
    fun observeUserProfile(): Flow<UserProfileEntity?>

    @Query("SELECT * FROM user_profile WHERE id = 1")
    suspend fun getUserProfileOnce(): UserProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertUserProfile(profile: UserProfileEntity)

    @Transaction
    @Query("SELECT * FROM reminders WHERE personId = :personId ORDER BY reminderDate DESC")
    fun observeRemindersForPerson(personId: Long): Flow<List<ReminderWithPerson>>

    @Query(
        """
        SELECT (
            (SELECT COUNT(*) FROM expense_participants WHERE personId = :personId) +
            (SELECT COUNT(*) FROM expenses WHERE paidByPersonId = :personId)
        )
        """
    )
    suspend fun countExpenseLinksForPerson(personId: Long): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertExpense(expense: ExpenseEntity): Long

    @Update
    suspend fun updateExpense(expense: ExpenseEntity)

    @Query("DELETE FROM expenses WHERE id = :expenseId")
    suspend fun deleteExpenseById(expenseId: Long)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPerson(person: PersonEntity): Long

    @Update
    suspend fun updatePerson(person: PersonEntity)

    @Query("DELETE FROM people WHERE id = :personId")
    suspend fun deletePersonById(personId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertParticipants(participants: List<ExpenseParticipantEntity>)

    @Update
    suspend fun updateParticipant(participant: ExpenseParticipantEntity)

    @Query("DELETE FROM expense_participants WHERE expenseId = :expenseId")
    suspend fun deleteParticipantsByExpenseId(expenseId: Long)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPayment(payment: PaymentEntity): Long

    @Query("DELETE FROM payments WHERE expenseId = :expenseId AND personId = :personId")
    suspend fun deletePaymentsForExpenseAndPerson(expenseId: Long, personId: Long)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertReminder(reminder: ReminderEntity): Long

    @Query("SELECT * FROM expense_reminder_state")
    suspend fun getAllExpenseReminderStatesOnce(): List<ExpenseReminderStateEntity>

    @Query("SELECT * FROM expense_reminder_state")
    fun observeAllExpenseReminderStates(): Flow<List<ExpenseReminderStateEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertExpenseReminderStates(states: List<ExpenseReminderStateEntity>)

    @Query("DELETE FROM expense_reminder_state")
    suspend fun deleteAllExpenseReminderStates()

    @Query("DELETE FROM reminders")
    suspend fun deleteAllReminders()

    @Query("DELETE FROM payments")
    suspend fun deleteAllPayments()

    @Query("DELETE FROM expense_participants")
    suspend fun deleteAllParticipants()

    @Query("DELETE FROM expenses")
    suspend fun deleteAllExpenses()

    @Query("DELETE FROM people")
    suspend fun deleteAllPeople()
}
