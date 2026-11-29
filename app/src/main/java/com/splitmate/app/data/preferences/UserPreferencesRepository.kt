package com.splitmate.app.data.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.splitmate.app.domain.model.DefaultDateOption
import com.splitmate.app.domain.model.ThemePreference
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

data class UserPreferences(
    val currencyCode: String = "INR",
    val currencySymbol: String = "₹",
    val userDisplayName: String = "You",
    val userUpiId: String = "",
    val upiRequestsEnabled: Boolean = true,
    val whatsappTemplate: String = DEFAULT_WHATSAPP_TEMPLATE,
    val autoOpenWhatsAppOnSave: Boolean = true,
    val pendingRemindersEnabled: Boolean = true,
    val pendingReminderIntervalDays: Int = DEFAULT_REMINDER_INTERVAL_DAYS,
    val defaultDateOption: DefaultDateOption = DefaultDateOption.TODAY,
    val themePreference: ThemePreference = ThemePreference.SYSTEM
) {
    companion object {
        const val DEFAULT_REMINDER_INTERVAL_DAYS = 5
        const val DEFAULT_WHATSAPP_TEMPLATE =
            "Hi! This is your split amount ₹{amount} for {label}. Please pay me."
    }
}

@Singleton
class UserPreferencesRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>
) {
    private object Keys {
        val USER_DISPLAY_NAME = stringPreferencesKey("user_display_name")
        val USER_UPI_ID = stringPreferencesKey("user_upi_id")
        val UPI_REQUESTS_ENABLED = booleanPreferencesKey("upi_requests_enabled")
        val WHATSAPP_TEMPLATE = stringPreferencesKey("whatsapp_template")
        val AUTO_OPEN_WHATSAPP_ON_SAVE = booleanPreferencesKey("auto_open_whatsapp_on_save")
        val PENDING_REMINDERS_ENABLED = booleanPreferencesKey("pending_reminders_enabled")
        val PENDING_REMINDER_INTERVAL_DAYS = intPreferencesKey("pending_reminder_interval_days")
        val DEFAULT_DATE_OPTION = stringPreferencesKey("default_date_option")
        val THEME_PREFERENCE = stringPreferencesKey("theme_preference")
    }

    val userPreferences: Flow<UserPreferences> = dataStore.data.map { prefs ->
        val dateOption = prefs[Keys.DEFAULT_DATE_OPTION]
            ?.let { runCatching { DefaultDateOption.valueOf(it) }.getOrNull() }
            ?: DefaultDateOption.TODAY
        val theme = prefs[Keys.THEME_PREFERENCE]
            ?.let { runCatching { ThemePreference.valueOf(it) }.getOrNull() }
            ?: ThemePreference.SYSTEM

        UserPreferences(
            currencyCode = "INR",
            currencySymbol = "₹",
            userDisplayName = prefs[Keys.USER_DISPLAY_NAME]?.ifBlank { "You" } ?: "You",
            userUpiId = prefs[Keys.USER_UPI_ID].orEmpty(),
            upiRequestsEnabled = prefs[Keys.UPI_REQUESTS_ENABLED] ?: true,
            whatsappTemplate = prefs[Keys.WHATSAPP_TEMPLATE]?.ifBlank {
                UserPreferences.DEFAULT_WHATSAPP_TEMPLATE
            } ?: UserPreferences.DEFAULT_WHATSAPP_TEMPLATE,
            autoOpenWhatsAppOnSave = prefs[Keys.AUTO_OPEN_WHATSAPP_ON_SAVE] ?: true,
            pendingRemindersEnabled = prefs[Keys.PENDING_REMINDERS_ENABLED] ?: true,
            pendingReminderIntervalDays = (prefs[Keys.PENDING_REMINDER_INTERVAL_DAYS]
                ?: UserPreferences.DEFAULT_REMINDER_INTERVAL_DAYS).coerceAtLeast(1),
            defaultDateOption = dateOption,
            themePreference = theme
        )
    }

    suspend fun updateDisplayName(name: String) {
        dataStore.edit { prefs ->
            prefs[Keys.USER_DISPLAY_NAME] = name.trim().ifEmpty { "You" }
        }
    }

    suspend fun updateUpiId(upiId: String) {
        dataStore.edit { prefs ->
            prefs[Keys.USER_UPI_ID] = upiId.trim()
        }
    }

    suspend fun updateUpiRequestsEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.UPI_REQUESTS_ENABLED] = enabled
        }
    }

    suspend fun updateWhatsappTemplate(template: String) {
        dataStore.edit { prefs ->
            prefs[Keys.WHATSAPP_TEMPLATE] = template.ifBlank {
                UserPreferences.DEFAULT_WHATSAPP_TEMPLATE
            }
        }
    }

    suspend fun resetWhatsappTemplate() {
        updateWhatsappTemplate(UserPreferences.DEFAULT_WHATSAPP_TEMPLATE)
    }

    suspend fun updateAutoOpenWhatsAppOnSave(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.AUTO_OPEN_WHATSAPP_ON_SAVE] = enabled
        }
    }

    suspend fun updatePendingRemindersEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.PENDING_REMINDERS_ENABLED] = enabled
        }
    }

    suspend fun updatePendingReminderIntervalDays(days: Int) {
        dataStore.edit { prefs ->
            prefs[Keys.PENDING_REMINDER_INTERVAL_DAYS] = days.coerceAtLeast(1)
        }
    }

    suspend fun updateDefaultDateOption(option: DefaultDateOption) {
        dataStore.edit { prefs ->
            prefs[Keys.DEFAULT_DATE_OPTION] = option.name
        }
    }

    suspend fun updateThemePreference(theme: ThemePreference) {
        dataStore.edit { prefs ->
            prefs[Keys.THEME_PREFERENCE] = theme.name
        }
    }
}
