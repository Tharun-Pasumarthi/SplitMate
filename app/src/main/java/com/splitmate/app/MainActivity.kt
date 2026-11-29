package com.splitmate.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.splitmate.app.data.notification.PendingExpenseNotificationHelper
import com.splitmate.app.data.preferences.UserPreferences
import com.splitmate.app.data.preferences.UserPreferencesRepository
import com.splitmate.app.ui.navigation.SplitMateAppShell
import com.splitmate.app.ui.theme.SplitMateTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var preferencesRepository: UserPreferencesRepository

    private var deepLinkExpenseId = mutableStateOf<Long?>(null)
    private var deepLinkOpenPending = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        consumeIntent(intent)
        setContent {
            val prefs by preferencesRepository.userPreferences.collectAsStateWithLifecycle(
                initialValue = UserPreferences()
            )
            SplitMateTheme(themePreference = prefs.themePreference) {
                SplitMateAppShell(
                    deepLinkExpenseId = deepLinkExpenseId.value,
                    deepLinkOpenPending = deepLinkOpenPending.value,
                    onConsumeDeepLink = {
                        deepLinkExpenseId.value = null
                        deepLinkOpenPending.value = false
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeIntent(intent)
    }

    private fun consumeIntent(intent: Intent?) {
        intent ?: return
        val expenseId = intent.getLongExtra(PendingExpenseNotificationHelper.EXTRA_EXPENSE_ID, -1L)
        if (expenseId > 0L) {
            deepLinkExpenseId.value = expenseId
            deepLinkOpenPending.value = false
            intent.removeExtra(PendingExpenseNotificationHelper.EXTRA_EXPENSE_ID)
            return
        }
        if (intent.getBooleanExtra(PendingExpenseNotificationHelper.EXTRA_OPEN_PENDING, false)) {
            deepLinkOpenPending.value = true
            deepLinkExpenseId.value = null
            intent.removeExtra(PendingExpenseNotificationHelper.EXTRA_OPEN_PENDING)
        }
    }
}
