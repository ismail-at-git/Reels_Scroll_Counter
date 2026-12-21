package com.scrollless.app.core.tracking

import java.util.UUID

/**
 * Serialized state machine that turns observations into count decisions.
 *
 * Counting rules (see docs/ARCHITECTURE.md for the full policy):
 * - Nothing is counted outside a viewer session.
 * - A presentation must stay identical across [settleMs] of monotonic time before it is confirmed.
 * - The first confirmed presentation of a viewer session counts unless its key equals the last
 *   counted key (resumption after leaving and returning).
 * - Within a session, a confirmed presentation counts only when its position is strictly greater
 *   than the previously confirmed position. Missing position evidence yields [Decision.Unsupported].
 *
 * Not thread-safe: callers must feed observations from one coroutine or thread.
 */
class ReelsTracker(private val settleMs: Long = DEFAULT_SETTLE_MS) {

    private var inViewer = false
    private var candidateKey: String? = null
    private var candidateSinceMs = 0L
    private var presentedKey: String? = null
    private var presentedPosition: Long? = null
    private var sessionHasPresentation = false
    private var lastCountedKey: String? = null
    private var lastObservedMs = Long.MIN_VALUE

    /** True while a candidate presentation awaits settling; the caller should sample again later. */
    val needsResample: Boolean
        get() = candidateKey != null

    fun onObservation(obs: Observation): List<Decision> {
        if (obs.monotonicMs < lastObservedMs) {
            return listOf(Decision.Ignored("stale_observation"))
        }
        lastObservedMs = obs.monotonicMs
        return when (obs.viewer) {
            ViewerKind.UNSUPPORTED -> listOf(Decision.Unsupported(obs.reason))
            ViewerKind.OUTSIDE_TARGET, ViewerKind.NON_REELS -> leaveViewer(obs.reason)
            ViewerKind.REELS_VIEWER -> onReelsViewer(obs)
        }
    }

    private fun leaveViewer(reason: String): List<Decision> {
        if (!inViewer) return listOf(Decision.Ignored(reason))
        inViewer = false
        candidateKey = null
        presentedKey = null
        presentedPosition = null
        sessionHasPresentation = false
        return listOf(Decision.ViewerLeft(reason))
    }

    private fun onReelsViewer(obs: Observation): List<Decision> {
        val out = mutableListOf<Decision>()
        if (!inViewer) {
            inViewer = true
            candidateKey = null
            out += Decision.ViewerEntered(obs.reason)
        }

        val key = obs.presentationKey
        if (key == null) {
            // Missing evidence must not reset counting state; it only restarts the candidate.
            candidateKey = null
            out += Decision.Ignored("missing_presentation_evidence")
            return out
        }

        if (key == presentedKey) {
            candidateKey = null
            out += Decision.Ignored("duplicate_presentation")
            return out
        }

        if (key != candidateKey) {
            candidateKey = key
            candidateSinceMs = obs.monotonicMs
            out += Decision.Ignored("candidate_started")
            return out
        }

        if (obs.monotonicMs - candidateSinceMs < settleMs) {
            out += Decision.Ignored("candidate_settling")
            return out
        }

        candidateKey = null
        out += confirmPresentation(key, obs.position)
        return out
    }

    private fun confirmPresentation(key: String, position: Long?): List<Decision> {
        val previousPosition = presentedPosition
        presentedKey = key
        presentedPosition = position

        if (!sessionHasPresentation) {
            sessionHasPresentation = true
            if (key == lastCountedKey) {
                return listOf(Decision.Ignored("resumed_existing_presentation"))
            }
            lastCountedKey = key
            return listOf(countDecision(key, "first_presentation_in_viewer_session"))
        }

        if (position == null || previousPosition == null) {
            return listOf(Decision.Unsupported("direction_unknown"))
        }
        if (position <= previousPosition) {
            return listOf(Decision.Ignored("non_forward_transition"))
        }
        lastCountedKey = key
        return listOf(countDecision(key, "forward_transition"))
    }

    private fun countDecision(key: String, reason: String) =
        Decision.CountPresentation(
            presentationKey = key,
            commitId = UUID.randomUUID().toString(),
            reason = reason,
        )

    companion object {
        const val DEFAULT_SETTLE_MS = 300L
    }
}
