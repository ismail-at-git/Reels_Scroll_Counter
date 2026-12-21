package com.scrollless.app

import android.app.Application
import android.content.Context
import com.scrollless.app.core.time.DateProvider
import com.scrollless.app.core.time.SystemDateProvider
import com.scrollless.app.data.database.ScrollLessDatabase
import com.scrollless.app.data.preferences.SettingsRepository
import com.scrollless.app.data.repository.DailyUsageRepository
import com.scrollless.app.diagnostics.DiagnosticRecorder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

class ScrollLessApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

/** Manual dependency injection: one place that wires the app's singletons. */
class AppContainer(context: Context) {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val dateProvider: DateProvider = SystemDateProvider()
    val database: ScrollLessDatabase = ScrollLessDatabase.create(context)
    val repository = DailyUsageRepository(database, dateProvider)
    val settingsRepository = SettingsRepository(context)
    val diagnostics = DiagnosticRecorder(File(context.filesDir, "diagnostics.log"), appScope)

    init {
        appScope.launch {
            settingsRepository.settings.collect { diagnostics.enabled = it.diagnosticsEnabled }
        }
    }
}
