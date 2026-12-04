package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.PreferredMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "sinalpro_preferences")

data class UserSettings(
    val preferredMode: PreferredMode = PreferredMode.AUTO,
    val autoReconnectEnabled: Boolean = true,
    val realtimeNotificationEnabled: Boolean = true
)

class SettingsRepository(private val context: Context) {

    private object Keys {
        val PREFERRED_MODE = stringPreferencesKey("preferred_mode")
        val AUTO_RECONNECT = booleanPreferencesKey("auto_reconnect")
        val REALTIME_NOTIFICATION = booleanPreferencesKey("realtime_notification")
    }

    val settingsFlow: Flow<UserSettings> = context.dataStore.data.map { prefs ->
        val modeName = prefs[Keys.PREFERRED_MODE] ?: PreferredMode.AUTO.name
        val mode = runCatching { PreferredMode.valueOf(modeName) }.getOrDefault(PreferredMode.AUTO)
        UserSettings(
            preferredMode = mode,
            autoReconnectEnabled = prefs[Keys.AUTO_RECONNECT] ?: true,
            realtimeNotificationEnabled = prefs[Keys.REALTIME_NOTIFICATION] ?: true
        )
    }

    suspend fun setPreferredMode(mode: PreferredMode) {
        context.dataStore.edit { prefs ->
            prefs[Keys.PREFERRED_MODE] = mode.name
        }
    }

    suspend fun setAutoReconnect(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.AUTO_RECONNECT] = enabled
        }
    }

    suspend fun setRealtimeNotification(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.REALTIME_NOTIFICATION] = enabled
        }
    }
}
