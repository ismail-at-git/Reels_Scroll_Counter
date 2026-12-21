package com.scrollless.app.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsStore: DataStore<Preferences> by preferencesDataStore(name = "scrollless_settings")

data class AppSettings(
    val consentGiven: Boolean = false,
    val trackingEnabled: Boolean = true,
    val overlayEnabled: Boolean = true,
    val diagnosticsEnabled: Boolean = false,
    /** -1 means "use the default position". */
    val overlayX: Int = -1,
    val overlayY: Int = -1,
)

class SettingsRepository(context: Context) {
    private val store = context.applicationContext.settingsStore

    val settings: Flow<AppSettings> = store.data.map { prefs ->
        AppSettings(
            consentGiven = prefs[KEY_CONSENT] ?: false,
            trackingEnabled = prefs[KEY_TRACKING] ?: true,
            overlayEnabled = prefs[KEY_OVERLAY] ?: true,
            diagnosticsEnabled = prefs[KEY_DIAGNOSTICS] ?: false,
            overlayX = prefs[KEY_OVERLAY_X] ?: -1,
            overlayY = prefs[KEY_OVERLAY_Y] ?: -1,
        )
    }

    suspend fun setConsent(value: Boolean) = store.edit { it[KEY_CONSENT] = value }

    suspend fun setTracking(value: Boolean) = store.edit { it[KEY_TRACKING] = value }

    suspend fun setOverlay(value: Boolean) = store.edit { it[KEY_OVERLAY] = value }

    suspend fun setDiagnostics(value: Boolean) = store.edit { it[KEY_DIAGNOSTICS] = value }

    suspend fun saveOverlayPosition(x: Int, y: Int) = store.edit {
        it[KEY_OVERLAY_X] = x
        it[KEY_OVERLAY_Y] = y
    }

    suspend fun resetOverlayPosition() = store.edit {
        it.remove(KEY_OVERLAY_X)
        it.remove(KEY_OVERLAY_Y)
    }

    private companion object {
        val KEY_CONSENT = booleanPreferencesKey("consent_given")
        val KEY_TRACKING = booleanPreferencesKey("tracking_enabled")
        val KEY_OVERLAY = booleanPreferencesKey("overlay_enabled")
        val KEY_DIAGNOSTICS = booleanPreferencesKey("diagnostics_enabled")
        val KEY_OVERLAY_X = intPreferencesKey("overlay_x")
        val KEY_OVERLAY_Y = intPreferencesKey("overlay_y")
    }
}
