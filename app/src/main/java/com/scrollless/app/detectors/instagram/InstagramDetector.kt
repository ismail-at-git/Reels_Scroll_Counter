package com.scrollless.app.detectors.instagram

import android.content.Context
import android.content.pm.PackageManager
import android.view.accessibility.AccessibilityNodeInfo
import com.scrollless.app.core.tracking.Observation
import com.scrollless.app.core.tracking.ViewerKind

const val INSTAGRAM_PACKAGE = "com.instagram.android"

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
     * Empty on purpose. No Instagram resource IDs or layout rules have been verified on a device yet,
     * so no profile is shipped. Add a profile only after capturing evidence (see docs/INSTAGRAM-COMPATIBILITY.md).
     */
    val verified: List<InstagramCompatibilityProfile> = emptyList()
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
