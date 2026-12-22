package com.scrollless.app.detectors.instagram

import android.content.Context
import android.content.pm.PackageManager
import android.view.accessibility.AccessibilityNodeInfo
import com.scrollless.app.core.tracking.Observation
import com.scrollless.app.core.tracking.ViewerKind

const val INSTAGRAM_PACKAGE = "com.instagram.android"

/** Reels viewer pager seen on device (Instagram 459.1.0.56.68). Its scroll events carry the page index. */
const val INSTAGRAM_REELS_PAGER_ID = "com.instagram.android:id/clips_viewer_view_pager"

/** Result of reading one Instagram window with a verified compatibility profile. */
data class ViewerReading(
    val viewer: ViewerKind,
    val presentationKey: String? = null,
    val position: Long? = null,
    val reason: String = "",
)

fun interface ViewerReader {
    fun read(root: AccessibilityNodeInfo): ViewerReading
}

/**
 * Rules verified against one Instagram build on a real device. A profile applies only to the
 * exact version names listed; any other version is UNSUPPORTED and never counted.
 */
data class InstagramCompatibilityProfile(
    val id: String,
    val verifiedVersionNames: Set<String>,
    val reader: ViewerReader,
)

object InstagramProfiles {
    /**
     * TEST PROBE ONLY. Shows the overlay when the Reels viewer's pager ID is present, so the popup
     * can be tested on a device. It reports no presentation key and no position, so the tracker
     * can never confirm or count a Reel with it. Replace with a verified counting profile.
     */
    val verified: List<InstagramCompatibilityProfile> = listOf(
        InstagramCompatibilityProfile(
            id = "PROBE-viewer-detection-only-459.1.0.56.68",
            verifiedVersionNames = setOf("459.1.0.56.68"),
            reader = ViewerReader { root ->
                val inViewer = containsViewId(root, INSTAGRAM_REELS_PAGER_ID)
                ViewerReading(
                    viewer = if (inViewer) ViewerKind.REELS_VIEWER else ViewerKind.NON_REELS,
                    presentationKey = null,
                    reason = if (inViewer) "probe_viewer_present" else "probe_viewer_absent",
                )
            },
        ),
    )

    @Suppress("DEPRECATION")
    private fun containsViewId(node: AccessibilityNodeInfo, id: String): Boolean {
        if (node.viewIdResourceName == id) return true
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            try {
                if (containsViewId(child, id)) return true
            } finally {
                child.recycle()
            }
        }
        return false
    }
}

/**
 * Converts an accessibility window into an application-neutral [Observation].
 * Instagram-specific knowledge lives only in the profiles.
 */
class InstagramDetector(
    private val profiles: List<InstagramCompatibilityProfile> = InstagramProfiles.verified,
) {
    fun classify(root: AccessibilityNodeInfo?, versionName: String?, monotonicMs: Long): Observation {
        // A missing root is a temporary condition; it must never look like leaving the app.
        if (root == null) {
            return Observation(monotonicMs, ViewerKind.UNSUPPORTED, reason = "no_active_root")
        }
        if (root.packageName?.toString() != INSTAGRAM_PACKAGE) {
            return Observation(monotonicMs, ViewerKind.OUTSIDE_TARGET, reason = "outside_target_app")
        }
        val profile = profiles.firstOrNull { versionName != null && versionName in it.verifiedVersionNames }
            ?: return Observation(
                monotonicMs,
                ViewerKind.UNSUPPORTED,
                reason = "no_verified_profile_for_version_${versionName ?: "unknown"}",
            )
        val reading = profile.reader.read(root)
        return Observation(monotonicMs, reading.viewer, reading.presentationKey, reading.position, reading.reason)
    }
}

/** Installed Instagram version name, or null when it is not installed or not visible. */
fun readInstagramVersion(context: Context): String? =
    try {
        context.packageManager.getPackageInfo(INSTAGRAM_PACKAGE, 0).versionName
    } catch (e: PackageManager.NameNotFoundException) {
        null
    }
