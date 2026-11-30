package com.splitmate.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.splitmate.app.data.integration.ReminderMessageParams
import com.splitmate.app.data.integration.UpiHelper
import com.splitmate.app.data.integration.UpiLinkResult
import com.splitmate.app.data.integration.UpiQrCodeHelper
import com.splitmate.app.data.integration.WhatsAppHelper
import com.splitmate.app.data.local.SplitMateDatabase
import com.splitmate.app.data.local.entity.ExpenseReminderStateEntity
import com.splitmate.app.data.repository.ParticipantShareInput
import com.splitmate.app.data.repository.SaveExpenseRequest
import com.splitmate.app.data.repository.SplitMateRepository
import com.splitmate.app.domain.model.ExpenseType
import com.splitmate.app.domain.model.PaymentMethod
import com.splitmate.app.domain.model.PaymentStatus
import com.splitmate.app.domain.model.SplitMethod
import com.splitmate.app.domain.util.DateUtils
import com.splitmate.app.domain.util.PendingExpenseReminderEvaluator
import com.splitmate.app.domain.util.ReminderDirection
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class IntegrationAndRepositoryTest {

    private lateinit var db: SplitMateDatabase
    private lateinit var repository: SplitMateRepository

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, SplitMateDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = SplitMateRepository(db, db.splitMateDao())
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun fullLifecycle_personalSplitPaidForSomeoneEditDeleteAndPayments() = runBlocking {
        val today = DateUtils.todayUtcMillis()
        val rahul = repository.upsertPerson("Rahul", "+91 9876543210", "rahul@okaxis")
        val priya = repository.upsertPerson("Priya", "9811112222", null)
        val aman = repository.upsertPerson("Aman", "9822223333", null)

        // 1. Personal expense: ₹1,500
        repository.addExpense(
            SaveExpenseRequest(
                label = "Shopping",
                description = "Clothes",
                date = today,
                totalAmountPaise = 150000L,
                expenseType = ExpenseType.PERSONAL
            )
        )

        // 2. Equal split: ₹1,200 among User + 3 friends
        val dinnerId = repository.addExpense(
            SaveExpenseRequest(
                label = "Dinner",
                description = null,
                date = today,
                totalAmountPaise = 120000L,
                expenseType = ExpenseType.SPLIT,
                splitMethod = SplitMethod.EQUAL,
                includeUserInSplit = true,
                participantShares = listOf(
                    ParticipantShareInput(rahul.id),
                    ParticipantShareInput(priya.id),
                    ParticipantShareInput(aman.id)
                )
            )
        )

        // 3. Paid for someone: ₹250 for Rahul
        val movieId = repository.addExpense(
            SaveExpenseRequest(
                label = "Movie ticket",
                description = "IMAX",
                date = today,
                totalAmountPaise = 25000L,
                expenseType = ExpenseType.PAID_FOR_SOMEONE,
                participantShares = listOf(ParticipantShareInput(rahul.id))
            )
        )

        // Partial payment from Rahul on movie ticket: ₹100 -> ₹150 remaining
        repository.recordPayment(movieId, rahul.id, 10000L, today, PaymentMethod.UPI, "Part 1")
        var movieDetails = repository.getExpenseOnce(movieId)!!
        val rahulPart = movieDetails.nonUserParticipants.first().participant
        assertEquals(15000L, rahulPart.remainingPaise)
        assertEquals(PaymentStatus.PARTIALLY_PAID, rahulPart.paymentStatus)

        // Overpayment rejected
        val overpayResult = runCatching {
            repository.recordPayment(movieId, rahul.id, 20000L, today, PaymentMethod.CASH, null)
        }
        assertTrue(overpayResult.isFailure)

        // Check dashboard summary
        val summary = repository.observeDashboardSummary().first()
        assertEquals(295000L, summary.totalExpensesPaise)
        assertEquals(180000L, summary.personalExpensesPaise)
        assertEquals(115000L, summary.totalOwedToMePaise)
        assertEquals(10000L, summary.totalReceivedPaise)
        assertEquals(105000L, summary.totalOutstandingPaise)
        assertEquals(4, summary.pendingPaymentsCount)

        // Edit dinner total to ₹1,600 (₹400 each)
        repository.updateExpense(
            dinnerId,
            SaveExpenseRequest(
                label = "Dinner Updated",
                description = "With dessert",
                date = today,
                totalAmountPaise = 160000L,
                expenseType = ExpenseType.SPLIT,
                splitMethod = SplitMethod.EQUAL,
                includeUserInSplit = true,
                participantShares = listOf(
                    ParticipantShareInput(rahul.id),
                    ParticipantShareInput(priya.id),
                    ParticipantShareInput(aman.id)
                )
            )
        )
        val updatedDinner = repository.getExpenseOnce(dinnerId)!!
        assertEquals(120000L, updatedDinner.totalOwedPaise)

        // Complete Rahul's movie payment: ₹150 -> Paid
        repository.recordPayment(movieId, rahul.id, 15000L, today, PaymentMethod.CASH, "Settled")
        movieDetails = repository.getExpenseOnce(movieId)!!
        assertEquals(PaymentStatus.PAID, movieDetails.overallPaymentStatus)

        // Delete dinner expense and verify cascade + dashboard update
        repository.deleteExpense(dinnerId)
        assertNull(repository.getExpenseOnce(dinnerId))
        val afterDeleteSummary = repository.observeDashboardSummary().first()
        assertEquals(175000L, afterDeleteSummary.totalExpensesPaise)
        assertEquals(150000L, afterDeleteSummary.personalExpensesPaise)
        assertEquals(0L, afterDeleteSummary.totalOutstandingPaise)
        assertEquals(0, afterDeleteSummary.pendingPaymentsCount)
    }

    @Test
    fun whatsappTemplateAndUri_formatsPlaceholdersAndPhone() {
        val template = "Hi! This is your split amount ₹{amount} for {label} ({description}) on {date}. Remaining ₹{remaining}."
        val message = WhatsAppHelper.formatReminderMessage(
            template = template,
            params = ReminderMessageParams(
                amountPaise = 25000L,
                remainingPaise = 15000L,
                label = "Movie ticket",
                description = "IMAX",
                dateMillis = DateUtils.localDateToUtcMillis(java.time.LocalDate.of(2026, 11, 28))
            )
        )
        assertTrue(message.contains("₹250"))
        assertTrue(message.contains("Movie ticket"))
        assertTrue(message.contains("IMAX"))
        assertTrue(message.contains("Remaining ₹150"))

        assertEquals("919876543210", WhatsAppHelper.normalizePhoneForWhatsApp("9876543210"))
        assertEquals("919876543210", WhatsAppHelper.normalizePhoneForWhatsApp("+91 98765-43210"))
        assertNull(WhatsAppHelper.normalizePhoneForWhatsApp("123"))

        val uri = WhatsAppHelper.buildWhatsAppUri("919876543210", message)
        assertEquals("https", uri.scheme)
        assertEquals("wa.me", uri.host)
        assertEquals("/919876543210", uri.path)
        assertNotNull(uri.getQueryParameter("text"))
    }

    @Test
    fun upiLinkAndWhatsAppRequest_coversAllUpiPaymentRequestScenarios() = runBlocking {
        // 1 & 2. Save valid UPI ID vs invalid UPI ID in Room database
        val invalidSave = runCatching {
            repository.saveUserProfile("Adithya", "not-a-upi", true)
        }
        assertTrue(invalidSave.isFailure)

        repository.saveUserProfile("Adithya", "adithya@okaxis", true)
        val savedProfile = repository.observeUserProfile().first()
        assertEquals("adithya@okaxis", savedProfile.upiId)
        assertEquals("Adithya", savedProfile.displayName)
        assertTrue(savedProfile.upiRequestsEnabled)

        // 3, 4 & 5. Generate ₹500 Dinner UPI link and personalized WhatsApp message
        val linkResult = UpiHelper.generatePaymentLink(
            payeeUpiId = savedProfile.upiId,
            payeeName = savedProfile.displayName,
            amountPaise = 50000L,
            transactionDescription = "Dinner",
            upiRequestsEnabled = savedProfile.upiRequestsEnabled
        )
        assertTrue(linkResult is UpiLinkResult.Success)
        val successLink = linkResult as UpiLinkResult.Success
        assertEquals(
            "upi://pay?pa=adithya%40okaxis&pn=Adithya&am=500&cu=INR&tn=Dinner",
            successLink.linkString
        )
        assertEquals("upi", successLink.uri.scheme)
        assertEquals("pay", successLink.uri.host)
        assertEquals("adithya@okaxis", successLink.uri.getQueryParameter("pa"))
        assertEquals("Adithya", successLink.uri.getQueryParameter("pn"))
        assertEquals("500", successLink.uri.getQueryParameter("am"))
        assertEquals("INR", successLink.uri.getQueryParameter("cu"))
        assertEquals("Dinner", successLink.uri.getQueryParameter("tn"))

        val whatsappMessage = WhatsAppHelper.buildPaymentRequestMessage(
            debtorName = "Rahul",
            amountPaise = 50000L,
            expenseDescription = "Dinner",
            upiLink = successLink.linkString,
            payeeUpiId = savedProfile.upiId
        )
        assertTrue(whatsappMessage.contains("Hi Rahul!"))
        assertTrue(whatsappMessage.contains("₹500 for Dinner"))
        assertTrue(whatsappMessage.contains("UPI ID: adithya@okaxis"))
        assertTrue(whatsappMessage.contains(successLink.linkString))

        val qrBitmap = UpiQrCodeHelper.generateQrBitmap(successLink.linkString, sizePx = 320)
        assertEquals(320, qrBitmap.width)
        assertEquals(320, qrBitmap.height)
        val shareableCard = UpiQrCodeHelper.generateShareableQrCardBitmap(
            upiLink = successLink.linkString,
            payeeName = savedProfile.displayName,
            payeeUpiId = savedProfile.upiId,
            amountFormatted = "₹500",
            expenseLabel = "Dinner"
        )
        assertTrue(shareableCard.width > 0 && shareableCard.height > 0)

        val qrShareIntent = UpiQrCodeHelper.buildWhatsAppShareIntent(
            uri = android.net.Uri.parse("content://com.splitmate.app.fileprovider/qr_codes/test.png"),
            captionText = whatsappMessage,
            normalizedPhoneDigits = WhatsAppHelper.normalizePhoneForWhatsApp("9876543210"),
            whatsappPackage = "com.whatsapp"
        )
        assertEquals(android.content.Intent.ACTION_SEND, qrShareIntent.action)
        assertEquals("919876543210@s.whatsapp.net", qrShareIntent.getStringExtra("jid"))
        assertNotNull(qrShareIntent.clipData)
        assertTrue((qrShareIntent.flags and android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)

        // 6. Two debtors in the same custom split receive distinct UPI links and amounts
        val today = DateUtils.todayUtcMillis()
        val rahul = repository.upsertPerson("Rahul", "9876543210", null)
        val priya = repository.upsertPerson("Priya", "9811112222", null)
        val splitId = repository.addExpense(
            SaveExpenseRequest(
                label = "Weekend Trip",
                description = "Cab and lunch",
                date = today,
                totalAmountPaise = 150000L,
                expenseType = ExpenseType.SPLIT,
                splitMethod = SplitMethod.CUSTOM,
                includeUserInSplit = true,
                userCustomSharePaise = 30000L,
                participantShares = listOf(
                    ParticipantShareInput(rahul.id, 50000L),
                    ParticipantShareInput(priya.id, 70000L)
                )
            )
        )
        val splitDetails = repository.getExpenseOnce(splitId)!!
        val rahulPart = splitDetails.nonUserParticipants.first { it.person?.id == rahul.id }.participant
        val priyaPart = splitDetails.nonUserParticipants.first { it.person?.id == priya.id }.participant

        val rahulLink = (UpiHelper.generatePaymentLink(
            savedProfile.upiId, savedProfile.displayName, rahulPart.remainingPaise, "Weekend Trip"
        ) as UpiLinkResult.Success)
        val priyaLink = (UpiHelper.generatePaymentLink(
            savedProfile.upiId, savedProfile.displayName, priyaPart.remainingPaise, "Weekend Trip"
        ) as UpiLinkResult.Success)
        assertEquals("500", rahulLink.uri.getQueryParameter("am"))
        assertEquals("700", priyaLink.uri.getQueryParameter("am"))
        assertTrue(rahulLink.linkString != priyaLink.linkString)

        // 11. Requesting payment without configuring a UPI ID or when disabled is rejected cleanly
        assertEquals(
            UpiLinkResult.MissingPayeeUpiId,
            UpiHelper.generatePaymentLink("", "Adithya", 50000L, "Dinner", upiRequestsEnabled = true)
        )
        assertEquals(
            UpiLinkResult.RequestsDisabled,
            UpiHelper.generatePaymentLink("adithya@okaxis", "Adithya", 50000L, "Dinner", upiRequestsEnabled = false)
        )
    }

    @Test
    fun pendingExpenseReminderState_tracksEvery5DaysAndClearsOnDelete() = runBlocking {
        val dao = db.splitMateDao()
        val sixDaysAgo = DateUtils.daysAgoUtcMillis(6)
        val friend = repository.upsertPerson("Kiran", "9876501234", null)
        val expenseId = repository.addExpense(
            SaveExpenseRequest(
                label = "Hotel Booking",
                description = "Goa stay",
                date = sixDaysAgo,
                totalAmountPaise = 200000L,
                expenseType = ExpenseType.PAID_FOR_SOMEONE,
                participantShares = listOf(ParticipantShareInput(friend.id))
            )
        )

        val expenses = dao.getAllExpensesWithDetailsOnce()
        val initialStates = dao.getAllExpenseReminderStatesOnce().associateBy { it.expenseId }
        val dueBefore = PendingExpenseReminderEvaluator.findDuePendingExpenses(
            expenses = expenses,
            statesByExpenseId = initialStates,
            intervalDays = 5
        )
        assertEquals(listOf(expenseId), dueBefore.map { it.expenseId })

        val now = System.currentTimeMillis()
        dao.upsertExpenseReminderStates(
            listOf(ExpenseReminderStateEntity(expenseId = expenseId, lastNotifiedAt = now, notifiedCount = 1))
        )
        val afterStates = dao.getAllExpenseReminderStatesOnce().associateBy { it.expenseId }
        val dueAfter = PendingExpenseReminderEvaluator.findDuePendingExpenses(
            expenses = dao.getAllExpensesWithDetailsOnce(),
            statesByExpenseId = afterStates,
            intervalDays = 5
        )
        assertTrue(dueAfter.isEmpty())

        repository.deleteExpense(expenseId)
        assertTrue(dao.getAllExpenseReminderStatesOnce().isEmpty())
    }

    @Test
    fun personalPaidByOther_tracksRepaymentNotificationsAndKeepsOwedToMeUnchanged() = runBlocking {
        val fiveDaysAgo = DateUtils.daysAgoUtcMillis(5)
        val lender = repository.upsertPerson("Suresh", "9898989898", "suresh@okicici")

        val ownId = repository.addExpense(
            SaveExpenseRequest(
                label = "Lunch",
                description = null,
                date = fiveDaysAgo,
                totalAmountPaise = 20000L,
                expenseType = ExpenseType.PERSONAL,
                personalPaidByOther = false
            )
        )
        val repayId = repository.addExpense(
            SaveExpenseRequest(
                label = "Pharmacy Meds",
                description = "Emergency purchase",
                date = fiveDaysAgo,
                totalAmountPaise = 45000L,
                expenseType = ExpenseType.PERSONAL,
                personalPaidByOther = true,
                paidByPersonId = lender.id
            )
        )

        val summary = repository.observeDashboardSummary().first()
        assertEquals(65000L, summary.personalExpensesPaise)
        assertEquals(0L, summary.totalOwedToMePaise)
        assertEquals(0L, summary.totalOutstandingPaise)

        // Only repayId triggers 5-day repayment reminder notification
        val dueBeforeRepay = PendingExpenseReminderEvaluator.findDuePendingExpenses(
            expenses = db.splitMateDao().getAllExpensesWithDetailsOnce(),
            statesByExpenseId = emptyMap(),
            intervalDays = 5
        )
        assertEquals(listOf(repayId), dueBeforeRepay.map { it.expenseId })
        assertEquals(ReminderDirection.I_SHOULD_REPAY, dueBeforeRepay.first().direction)
        assertEquals(45000L, dueBeforeRepay.first().outstandingPaise)
        assertEquals(listOf("Suresh"), dueBeforeRepay.first().debtorNames)

        // Partial repayment -> stays pending with ₹250 remaining
        repository.recordPersonalRepayment(repayId, 20000L)
        val afterPartial = repository.getExpenseOnce(repayId)!!
        assertEquals(PaymentStatus.PARTIALLY_PAID, afterPartial.overallPaymentStatus)
        assertEquals(25000L, afterPartial.expense.remainingRepaymentPaise)

        // Full repayment -> PAID, notifications stop
        repository.recordPersonalRepayment(repayId, 25000L)
        val afterFull = repository.getExpenseOnce(repayId)!!
        assertEquals(PaymentStatus.PAID, afterFull.overallPaymentStatus)
        assertEquals(0L, afterFull.expense.remainingRepaymentPaise)

        val dueAfterRepay = PendingExpenseReminderEvaluator.findDuePendingExpenses(
            expenses = db.splitMateDao().getAllExpensesWithDetailsOnce(),
            statesByExpenseId = emptyMap(),
            intervalDays = 5
        )
        assertTrue(dueAfterRepay.isEmpty())
        assertTrue(ownId > 0L)
    }
}
