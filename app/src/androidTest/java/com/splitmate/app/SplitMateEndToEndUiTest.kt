package com.splitmate.app

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.room.Room
import com.splitmate.app.data.integration.WhatsAppLaunchResult
import com.splitmate.app.data.integration.WhatsAppLauncher
import com.splitmate.app.data.local.SplitMateDao
import com.splitmate.app.data.local.SplitMateDatabase
import com.splitmate.app.di.AppModule
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@HiltAndroidTest
@UninstallModules(AppModule::class)
class SplitMateEndToEndUiTest {

    class RecordingWhatsAppLauncher : WhatsAppLauncher {
        val launched = mutableListOf<Pair<String, String>>()
        var qrLaunchedCount = 0
        override fun launch(context: Context, phoneNumber: String, message: String): WhatsAppLaunchResult {
            launched.add(phoneNumber to message)
            return WhatsAppLaunchResult.Launched
        }

        override fun launchWithQr(
            context: Context,
            phoneNumber: String,
            message: String,
            qrBitmap: android.graphics.Bitmap
        ): WhatsAppLaunchResult {
            qrLaunchedCount++
            launched.add(phoneNumber to message)
            return WhatsAppLaunchResult.Launched
        }
    }

    @Module
    @InstallIn(SingletonComponent::class)
    object TestAppModule {
        @Provides
        @Singleton
        fun provideTestDatabase(@ApplicationContext context: Context): SplitMateDatabase {
            return Room.inMemoryDatabaseBuilder(context, SplitMateDatabase::class.java)
                .allowMainThreadQueries()
                .build()
        }

        @Provides
        fun provideDao(db: SplitMateDatabase): SplitMateDao = db.splitMateDao()

        @Provides
        @Singleton
        fun provideTestDataStore(@ApplicationContext context: Context): DataStore<Preferences> {
            return PreferenceDataStoreFactory.create(
                scope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
                produceFile = {
                    File(context.cacheDir, "test_prefs_${UUID.randomUUID()}.preferences_pb")
                }
            )
        }

        @Provides
        @Singleton
        fun provideRecordingWhatsAppLauncher(): RecordingWhatsAppLauncher = RecordingWhatsAppLauncher()

        @Provides
        @Singleton
        fun provideWhatsAppLauncher(impl: RecordingWhatsAppLauncher): WhatsAppLauncher = impl
    }

    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var whatsAppLauncher: RecordingWhatsAppLauncher

    @Before
    fun init() {
        hiltRule.inject()
    }

    @Test
    fun coreFlows_addPersonalSplitPaidForSomeoneHistoryAndPayments() {
        // 1. Add a contact first via People tab
        composeRule.onNodeWithText("People").performClick()
        composeRule.onNodeWithText("Add Manually").performClick()
        composeRule.onNodeWithText("Name *").performTextInput("Rahul")
        composeRule.onNodeWithText("Phone Number").performTextInput("9876543210")
        composeRule.onNodeWithText("Save").performClick()
        composeRule.onNodeWithText("Rahul").assertIsDisplayed()

        // 2. Add a Personal Expense (Shopping ₹1,500)
        composeRule.onNodeWithText("+ Add Expense", useUnmergedTree = true).performClick()
        composeRule.onNodeWithText("Expense Label *").performTextInput("Shopping")
        composeRule.onNodeWithText("Total Amount (₹) *").performTextInput("1500")
        composeRule.onNodeWithText("Save Expense", useUnmergedTree = true).performClick()

        composeRule.onNodeWithText("Shopping").assertIsDisplayed()
        composeRule.onNodeWithText("₹1,500").assertIsDisplayed()
        assertEquals(0, whatsAppLauncher.launched.size)

        // Navigate back to Home and verify Personal expense appears in History
        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.onNodeWithText("History").performClick()
        composeRule.onNodeWithText("Shopping").assertIsDisplayed()

        // 3. Add a Paid-for-someone expense (Movie ticket ₹250 for Rahul)
        composeRule.onNodeWithText("+ Add Expense", useUnmergedTree = true).performClick()
        composeRule.onNodeWithText("I paid for someone").performScrollTo().performClick()
        composeRule.onNodeWithText("Expense Label *").performScrollTo().performTextInput("Movie ticket")
        composeRule.onNodeWithText("Total Amount (₹) *").performScrollTo().performTextInput("250")
        composeRule.onAllNodesWithText("Rahul").onFirst().performScrollTo().performClick()
        composeRule.onNodeWithText("Save Expense", useUnmergedTree = true).performClick()

        composeRule.onNodeWithText("Movie ticket").assertIsDisplayed()
        composeRule.waitUntil(5_000) { whatsAppLauncher.launched.size == 1 }
        assertEquals(1, whatsAppLauncher.launched.size)
        assertEquals("9876543210", whatsAppLauncher.launched[0].first)
        assertTrue(whatsAppLauncher.launched[0].second.contains("250"))
        assertTrue(whatsAppLauncher.launched[0].second.contains("Movie ticket"))

        // 3b. Open Request Payment without UPI ID configured -> shows configuration warning
        composeRule.onNodeWithText("Request Payment").performScrollTo().performClick()
        composeRule.onNodeWithText("Please configure your UPI ID in Settings before requesting payment.")
            .assertIsDisplayed()
        composeRule.onNodeWithText("Configure UPI in Settings").performClick()

        // Configure creditor name and UPI ID in Settings
        composeRule.onNodeWithText("Account Holder Name").performScrollTo().performTextReplacement("Adithya")
        composeRule.onNodeWithText("Your UPI ID").performScrollTo().performTextReplacement("adithya@okaxis")
        composeRule.onNodeWithText("Save Name").performScrollTo().performClick()
        composeRule.onNodeWithText("Save UPI ID").performScrollTo().performClick()

        // Navigate back to Payment Request screen -> generated UPI link and WhatsApp CTA appear
        androidx.test.espresso.Espresso.closeSoftKeyboard()
        androidx.test.espresso.Espresso.pressBack()
        composeRule.onNodeWithText("adithya@okaxis").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Scan & Pay UPI QR Code").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Copy UPI ID").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Share QR").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Request Payment via WhatsApp").performClick()
        assertEquals(2, whatsAppLauncher.launched.size)
        assertEquals(1, whatsAppLauncher.qrLaunchedCount)
        assertTrue(whatsAppLauncher.launched[1].second.contains("UPI ID: adithya@okaxis"))
        assertTrue(whatsAppLauncher.launched[1].second.contains("upi://pay?pa=adithya%40okaxis"))

        // Return to Expense Detail and record partial + full payment
        composeRule.onNodeWithContentDescription("Back").performClick()

        // 4. Record partial payment of ₹100 -> Remaining ₹150
        composeRule.onNodeWithText("Record Payment").performScrollTo().performClick()
        composeRule.onNodeWithText("Amount Received (₹) *").performTextReplacement("100")
        composeRule.onNodeWithText("Save Payment").performClick()

        composeRule.onAllNodesWithText("Partially Paid").onFirst().assertIsDisplayed()
        composeRule.onAllNodesWithText("₹150").onFirst().assertIsDisplayed()

        // 5. Record remaining full payment of ₹150 -> Paid
        composeRule.onNodeWithText("Record Payment").performScrollTo().performClick()
        composeRule.onNodeWithText("Save Payment").performClick()

        composeRule.onAllNodesWithText("Paid").onFirst().assertIsDisplayed()

        // 6. Add an Equal Split expense (Dinner ₹1,200 with Rahul -> ₹600 each)
        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.onNodeWithText("+ Add Expense", useUnmergedTree = true).performClick()
        composeRule.onNodeWithText("Split Expense").performScrollTo().performClick()
        composeRule.onNodeWithText("Expense Label *").performScrollTo().performTextInput("Dinner")
        composeRule.onNodeWithText("Total Amount (₹) *").performScrollTo().performTextInput("1200")
        composeRule.onAllNodesWithText("Rahul").onFirst().performScrollTo().performClick()
        composeRule.onNodeWithText("Save Expense", useUnmergedTree = true).performClick()

        composeRule.onNodeWithText("Dinner").assertIsDisplayed()
        composeRule.onAllNodesWithText("₹600").onFirst().assertIsDisplayed()
        composeRule.waitUntil(5_000) { whatsAppLauncher.launched.size == 3 }
        assertEquals(3, whatsAppLauncher.launched.size)
        assertEquals(2, whatsAppLauncher.qrLaunchedCount)
        assertTrue(whatsAppLauncher.launched[2].second.contains("600"))
        assertTrue(whatsAppLauncher.launched[2].second.contains("Dinner"))
        assertTrue(whatsAppLauncher.launched[2].second.contains("upi://pay?pa=adithya%40okaxis"))

        // 7. Add a Personal expense where someone else spent (I should repay) -> Coffee ₹180 paid by Rahul
        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.onNodeWithText("+ Add Expense", useUnmergedTree = true).performClick()
        composeRule.onNodeWithText("Personal").performScrollTo().performClick()
        composeRule.onNodeWithText("Someone spent (I repay)").performScrollTo().performClick()
        composeRule.onNodeWithText("Expense Label *").performScrollTo().performTextInput("Coffee")
        composeRule.onNodeWithText("Total Amount (₹) *").performScrollTo().performTextInput("180")
        composeRule.onAllNodesWithText("Rahul").onFirst().performScrollTo().performClick()
        composeRule.onNodeWithText("Save Expense", useUnmergedTree = true).performClick()

        // Does NOT auto-launch WhatsApp when user owes someone else
        assertEquals(3, whatsAppLauncher.launched.size)
        composeRule.onNodeWithText("Paid by Rahul").performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithText("Pending").onFirst().assertIsDisplayed()

        // Mark / Record Repayment -> Paid
        composeRule.onNodeWithText("Mark / Record Repayment").performScrollTo().performClick()
        composeRule.onNodeWithText("Save Payment").performClick()
        composeRule.onAllNodesWithText("Paid").onFirst().assertIsDisplayed()
    }
}
