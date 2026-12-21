package com.scrollless.app.ui

import android.app.Application
import android.content.ComponentName
import android.net.Uri
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.scrollless.app.ScrollLessApp
import com.scrollless.app.data.database.DailyUsageEntity
import com.scrollless.app.data.preferences.AppSettings
import com.scrollless.app.detectors.instagram.InstagramProfiles
import com.scrollless.app.detectors.instagram.readInstagramVersion
import com.scrollless.app.service.ScrollLessAccessibilityService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.format.DateTimeFormatter
import java.util.Locale

data class DashboardUiState(
    val dateLabel: String = "",
    val todayCount: Int = 0,
    val history: List<DailyUsageEntity> = emptyList(),
    val settings: AppSettings = AppSettings(),
    val accessibilityEnabled: Boolean = false,
    val serviceConnected: Boolean = false,
    val viewerActive: Boolean = false,
    val instagramVersion: String? = null,
    val detectorStatus: String = "",
)

private data class LiveStatus(
    val connected: Boolean,
    val viewerActive: Boolean,
    val accessibilityEnabled: Boolean,
    val instagramVersion: String?,
)

class DashboardViewModel(application: Application) : AndroidViewModel(application) {

    private val container = (application as ScrollLessApp).container
    private val refreshTick = MutableStateFlow(0)
    private val dateFormat = DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.getDefault())

    private val live = combine(
        ScrollLessAccessibilityService.connected,
        ScrollLessAccessibilityService.viewerActive,
        refreshTick,
    ) { connected, viewer, _ ->
        LiveStatus(
            connected = connected,
            viewerActive = viewer,
            accessibilityEnabled = isAccessibilityServiceEnabled(application),
            instagramVersion = readInstagramVersion(application),
        )
    }

    val state: StateFlow<DashboardUiState> = combine(
        container.repository.observeToday(),
        container.repository.observeHistory(),
        container.settingsRepository.settings,
        live,
    ) { today, history, settings, status ->
        DashboardUiState(
            dateLabel = container.dateProvider.today().format(dateFormat),
            todayCount = today,
            history = history,
            settings = settings,
            accessibilityEnabled = status.accessibilityEnabled,
            serviceConnected = status.connected,
            viewerActive = status.viewerActive,
            instagramVersion = status.instagramVersion,
            detectorStatus = if (InstagramProfiles.verified.isEmpty()) {
                "No verified Instagram profile in this build. Counting is inactive until one is verified on-device."
            } else {
                "Verified Instagram profiles: ${InstagramProfiles.verified.joinToString { it.id }}"
            },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DashboardUiState())

    fun refresh() {
        refreshTick.value = refreshTick.value + 1
    }

    fun giveConsent() {
        viewModelScope.launch { container.settingsRepository.setConsent(true) }
    }

    fun setTracking(enabled: Boolean) {
        viewModelScope.launch { container.settingsRepository.setTracking(enabled) }
    }

    fun setOverlay(enabled: Boolean) {
        viewModelScope.launch { container.settingsRepository.setOverlay(enabled) }
    }

    fun setDiagnostics(enabled: Boolean) {
        viewModelScope.launch { container.settingsRepository.setDiagnostics(enabled) }
    }

    fun resetOverlayPosition() {
        viewModelScope.launch { container.settingsRepository.resetOverlayPosition() }
    }

    fun requestStructureCapture() {
        ScrollLessAccessibilityService.captureRequested = true
    }

    fun clearDiagnostics() {
        container.diagnostics.clear()
    }

    /** Writes the diagnostics log to a user-chosen document. Returns true when content was written. */
    fun exportDiagnostics(uri: Uri, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val written = withContext(Dispatchers.IO) {
                getApplication<Application>().contentResolver.openOutputStream(uri)?.use { out ->
                    container.diagnostics.copyTo(out)
                } ?: false
            }
            onResult(written)
        }
    }

    private fun isAccessibilityServiceEnabled(application: Application): Boolean {
        val enabled = Settings.Secure.getString(
            application.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ) ?: return false
        val expected = ComponentName(application, ScrollLessAccessibilityService::class.java).flattenToString()
        return enabled.split(':').any { it.equals(expected, ignoreCase = true) }
    }
}
