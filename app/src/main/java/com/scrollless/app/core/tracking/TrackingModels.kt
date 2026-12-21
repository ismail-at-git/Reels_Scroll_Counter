package com.scrollless.app.core.tracking

/** Application-neutral classification of what is on screen. */
enum class ViewerKind {
    /** Foreground app is not a tracked app (or a tracked app's main window is gone). */
    OUTSIDE_TARGET,

    /** Tracked app is in the foreground but not in its Reels viewer (Home, DMs, Profile, ...). */
    NON_REELS,

    /** A verified Reels viewer is on screen. */
    REELS_VIEWER,

    /** Evidence is missing or contradictory. Never produces a count. */
    UNSUPPORTED,
}

/**
 * One piece of evidence at a point in time, produced by a detector.
 *
 * @property presentationKey Opaque identity of the presented item, or null when the evidence
 *   does not identify one. Must not be derived from private text.
 * @property position Monotonic ordering within the viewer session (e.g. pager index), or null
 *   when no ordering is available.
 */
data class Observation(
    val monotonicMs: Long,
    val viewer: ViewerKind,
    val presentationKey: String? = null,
    val position: Long? = null,
    val reason: String = "",
)

/** Output of [ReelsTracker]. Every decision carries a reason code for diagnostics. */
sealed interface Decision {
    data class CountPresentation(
        val presentationKey: String,
        val commitId: String,
        val reason: String,
    ) : Decision

    data class ViewerEntered(val reason: String) : Decision
    data class ViewerLeft(val reason: String) : Decision
    data class Ignored(val reason: String) : Decision
    data class Unsupported(val reason: String) : Decision
}
