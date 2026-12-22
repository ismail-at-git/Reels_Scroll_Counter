package com.scrollless.app.service

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.scrollless.app.ScrollLessApp
import com.scrollless.app.core.tracking.Decision
import com.scrollless.app.core.tracking.Observation
import com.scrollless.app.core.tracking.ReelsTracker
import com.scrollless.app.core.tracking.ViewerKind
import com.scrollless.app.data.preferences.AppSettings
import com.scrollless.app.detectors.instagram.INSTAGRAM_PACKAGE
import com.scrollless.app.detectors.instagram.INSTAGRAM_REELS_PAGER_ID
import java.util.UUID
import com.scrollless.app.detectors.instagram.InstagramDetector
import com.scrollless.app.detectors.instagram.readInstagramVersion
import com.scrollless.app.diagnostics.DiagnosticRecorder
import com.scrollless.app.diagnostics.snapshotStructure
import com.scrollless.app.overlay.FloatingCounterController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * Owns the accessibility lifecycle and the single processing pipeline:
 * events -> sample the active window -> bounded channel -> ReelsTracker -> commit / overlay.
 * All tracker state is touched only on the main-thread coroutine below.
 */
class ScrollLessAccessibilityService : AccessibilityService() {

    companion object {
        /** True while Android has connected this service. Observed by the dashboard. */
        val connected = MutableStateFlow(false)

        /** True while the tracker is inside a Reels viewer session. */
        val viewerActive = MutableStateFlow(false)

        /** Set by the dashboard; the next Instagram window is captured as a structural snapshot. */
        @Volatile
        var captureRequested = false

        private const val SAMPLE_DELAY_MS = ReelsTracker.DEFAULT_SETTLE_MS + 50
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val observations = Channel<Observation>(capacity = 64)
    private val handler = Handler(Looper.getMainLooper())
    private val detector = InstagramDetector()
    private val resampleRunnable = Runnable { sampleActiveWindow() }

    private var tracker = ReelsTracker()
    private var pagerIndex: Int? = null
    private var settings = AppSettings()
    private var instagramVersion: String? = null
    private var overlay: FloatingCounterController? = null

    private val container get() = (application as ScrollLessApp).container

    override fun onServiceConnected() {
        super.onServiceConnected()
        connected.value = true
        KeepAliveService.start(this)
        instagramVersion = readInstagramVersion(this)
        val c = container
        overlay = FloatingCounterController(
            context = this,
            scope = scope,
            repository = c.repository,
            settingsRepository = c.settingsRepository,
            diagnostics = c.diagnostics,
        )
        scope.launch {
            c.settingsRepository.settings.collect { applySettings(it) }
        }
        scope.launch {
            for (observation in observations) process(observation)
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || !settings.trackingEnabled) return
        val pkg = event.packageName?.toString()
        when {
            pkg == INSTAGRAM_PACKAGE -> {
                // Full check only while Instagram is the source of the event.
                recordEventDetail(event)
                onReelsPagerScroll(event)
                sampleActiveWindow()
            }
            event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && isLeavingTrackedApp(pkg, event) -> {
                // Another app (or our own dashboard) came to the front. This ends any Reels session
                // without reading the other app's screen.
                if (observations.trySend(
                        Observation(container.dateProvider.monotonicMs(), ViewerKind.OUTSIDE_TARGET, reason = "other_app_window"),
                    ).isFailure
                ) {
                    container.diagnostics.record("observation_queue_full", "other_app_window")
                }
            }
            // Other apps' scroll and selection events are ignored: they cost CPU and never matter here.
        }
    }

    private fun isLeavingTrackedApp(pkg: String?, event: AccessibilityEvent): Boolean {
        if (pkg == null) return false
        if (pkg != packageName) return true
        // Our own dashboard counts as leaving Instagram; our overlay windows do not.
        return event.className?.toString()?.endsWith("MainActivity") == true
    }

    /**
     * Counting rule based on the Reels pager index (page index reported by TYPE_VIEW_SCROLLED):
     * - The first index seen in a viewer session is the baseline and is not counted.
     * - Any later move to a higher index counts once, however many pages it skipped.
     * - Same index (duplicate event) and backward moves never count.
     */
    @Suppress("DEPRECATION")
    private fun onReelsPagerScroll(event: AccessibilityEvent) {
        if (event.eventType != AccessibilityEvent.TYPE_VIEW_SCROLLED) return
        if (event.packageName?.toString() != INSTAGRAM_PACKAGE) return
        if (!viewerActive.value) return
        val source = event.source ?: return
        val isReelsPager = try {
            source.viewIdResourceName == INSTAGRAM_REELS_PAGER_ID
        } finally {
            source.recycle()
        }
        if (!isReelsPager) return

        val index = event.toIndex
        if (index < 0) return
        val previous = pagerIndex
        pagerIndex = index
        when {
            previous == null -> container.diagnostics.record("pager_baseline", "index=$index")
            index > previous -> {
                container.diagnostics.record("pager_forward", "from=$previous to=$index")
                scope.launch { commitPagerCount() }
            }
            else -> container.diagnostics.record("pager_no_count", "from=$previous to=$index")
        }
    }

    private suspend fun commitPagerCount() {
        try {
            val committed = container.repository.commitPresentation(UUID.randomUUID().toString())
            container.diagnostics.record(if (committed) "count_committed" else "duplicate_commit_rejected", "pager")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            container.diagnostics.record("database_error", e::class.java.simpleName)
        }
    }

    /**
     * Investigation logging: numeric event fields and the source resource ID only, no text.
     * Used to find out whether Instagram's pager events carry a usable Reel index.
     */
    @Suppress("DEPRECATION")
    private fun recordEventDetail(event: AccessibilityEvent) {
        if (!container.diagnostics.enabled) return
        if (event.packageName?.toString() != INSTAGRAM_PACKAGE) return
        val source = event.source
        try {
            container.diagnostics.record(
                "event_detail",
                "type=${AccessibilityEvent.eventTypeToString(event.eventType)} " +
                    "class=${event.className?.toString()?.substringAfterLast('.')} " +
                    "src=${source?.viewIdResourceName ?: "-"} " +
                    "from=${event.fromIndex} to=${event.toIndex} count=${event.itemCount} " +
                    "cur=${event.currentItemIndex} scrollX=${event.scrollX} scrollY=${event.scrollY} " +
                    "maxX=${event.maxScrollX} maxY=${event.maxScrollY}",
            )
        } finally {
            source?.recycle()
        }
    }

    override fun onInterrupt() {
        // Nothing to cancel: sampling is short and synchronous.
    }

    override fun onUnbind(intent: Intent?): Boolean {
        teardown()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        teardown()
        super.onDestroy()
    }

    private fun teardown() {
        handler.removeCallbacks(resampleRunnable)
        overlay?.hide()
        overlay = null
        connected.value = false
        viewerActive.value = false
        KeepAliveService.stop(this)
        scope.cancel()
    }

    private fun applySettings(newSettings: AppSettings) {
        val wasTracking = settings.trackingEnabled
        settings = newSettings
        if (!newSettings.overlayEnabled || !newSettings.trackingEnabled) {
            overlay?.hide()
        }
        if (wasTracking && !newSettings.trackingEnabled) {
            tracker = ReelsTracker()
            viewerActive.value = false
        }
    }

    /**
     * Reads the active window and queues one observation. Runs on the main thread.
     * Never blocks on the database and never increments anything directly.
     */
    @Suppress("DEPRECATION")
    private fun sampleActiveWindow() {
        if (!settings.trackingEnabled) return
        val root: AccessibilityNodeInfo? = rootInActiveWindow
        try {
            if (captureRequested && root != null && root.packageName?.toString() == INSTAGRAM_PACKAGE) {
                captureRequested = false
                container.diagnostics.record(
                    "structure_snapshot",
                    snapshotStructure(root),
                    maxDetailChars = DiagnosticRecorder.MAX_SNAPSHOT_CHARS,
                )
            }
            val observation = detector.classify(root, instagramVersion, container.dateProvider.monotonicMs())
            if (observations.trySend(observation).isFailure) {
                container.diagnostics.record("observation_queue_full", observation.reason)
            }
        } finally {
            root?.recycle()
        }
    }

    private suspend fun process(observation: Observation) {
        val diagnostics = container.diagnostics
        for (decision in tracker.onObservation(observation)) {
            when (decision) {
                is Decision.ViewerEntered -> {
                    pagerIndex = null
                    viewerActive.value = true
                    overlay?.show(settings)
                    diagnostics.record("viewer_entered", decision.reason)
                }
                is Decision.ViewerLeft -> {
                    pagerIndex = null
                    viewerActive.value = false
                    overlay?.hide()
                    diagnostics.record("viewer_left", decision.reason)
                }
                is Decision.CountPresentation -> commit(decision)
                is Decision.Ignored -> {
                    // Leaving-app repeats happen on every event; logging them would only fill the log.
                    if (decision.reason != "outside_target_app") diagnostics.record("ignored", decision.reason)
                }
                is Decision.Unsupported -> diagnostics.record("unsupported", decision.reason)
            }
        }
        if (tracker.needsResample) {
            // Re-read the window after the settle interval so a stable presentation can be confirmed
            // even when no further accessibility events arrive.
            handler.removeCallbacks(resampleRunnable)
            handler.postDelayed(resampleRunnable, SAMPLE_DELAY_MS)
        }
    }

    private suspend fun commit(decision: Decision.CountPresentation) {
        try {
            val committed = container.repository.commitPresentation(decision.commitId)
            container.diagnostics.record(
                if (committed) "count_committed" else "duplicate_commit_rejected",
                decision.reason,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            container.diagnostics.record("database_error", e::class.java.simpleName)
        }
    }
}
