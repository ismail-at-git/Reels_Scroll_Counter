package com.scrollless.app.core.tracking

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Synthetic fixtures only. None of these sequences were captured from Instagram.
 * They verify the state machine's rules, not detector accuracy on a device.
 */
class ReelsTrackerTest {

    private val settle = 300L

    private fun reel(t: Long, key: String?, pos: Long? = null) =
        Observation(t, ViewerKind.REELS_VIEWER, key, pos)

    private fun outside(t: Long) = Observation(t, ViewerKind.OUTSIDE_TARGET, reason = "outside_target_app")

    private fun unsupported(t: Long) = Observation(t, ViewerKind.UNSUPPORTED, reason = "no_verified_profile")

    private fun ReelsTracker.feed(vararg observations: Observation): List<Decision> =
        observations.flatMap { onObservation(it) }

    private fun List<Decision>.counts() = count { it is Decision.CountPresentation }

    @Test
    fun first_confirmed_presentation_counts_exactly_once() {
        val tracker = ReelsTracker(settle)
        val decisions = tracker.feed(
            reel(0, "A", 0),
            reel(100, "A", 0),
            reel(300, "A", 0),
            reel(400, "A", 0),
            reel(500, "A", 0),
        )
        assertEquals(1, decisions.counts())
    }

    @Test
    fun repeated_observations_of_same_reel_never_count_again() {
        val tracker = ReelsTracker(settle)
        tracker.feed(reel(0, "A", 0), reel(300, "A", 0))
        val later = tracker.feed(reel(1000, "A", 0), reel(2000, "A", 0), reel(3000, "A", 0))
        assertEquals(0, later.counts())
    }

    @Test
    fun forward_transition_counts_once_after_settling() {
        val tracker = ReelsTracker(settle)
        tracker.feed(reel(0, "A", 0), reel(300, "A", 0))
        val transition = tracker.feed(reel(1000, "B", 1), reel(1200, "B", 1), reel(1400, "B", 1), reel(1600, "B", 1))
        assertEquals(1, transition.counts())
    }

    @Test
    fun aborted_swipe_returning_to_same_reel_does_not_count() {
        val tracker = ReelsTracker(settle)
        tracker.feed(reel(0, "A", 0), reel(300, "A", 0))
        val decisions = tracker.feed(
            reel(1000, "B", 1),   // candidate starts
            reel(1100, "A", 0),   // swipe aborted: back on A
            reel(1200, "B", 1),   // candidate restarts
            reel(1300, "A", 0),
        )
        assertEquals(0, decisions.counts())
    }

    @Test
    fun leaving_and_returning_to_same_reel_does_not_recount() {
        val tracker = ReelsTracker(settle)
        val first = tracker.feed(reel(0, "A", 0), reel(300, "A", 0))
        assertEquals(1, first.counts())

        tracker.feed(outside(2000))
        val returned = tracker.feed(reel(3000, "A", 0), reel(3400, "A", 0), reel(3500, "A", 0))
        assertEquals("Resuming the same presentation must not count", 0, returned.counts())
    }

    @Test
    fun advancing_after_returning_counts_once() {
        val tracker = ReelsTracker(settle)
        tracker.feed(reel(0, "A", 0), reel(300, "A", 0))
        tracker.feed(outside(2000))
        tracker.feed(reel(3000, "A", 0), reel(3400, "A", 0))
        val next = tracker.feed(reel(4000, "B", 1), reel(4400, "B", 1), reel(4500, "B", 1))
        assertEquals(1, next.counts())
    }

    @Test
    fun reverse_navigation_does_not_count_but_later_forward_revisit_does() {
        val tracker = ReelsTracker(settle)
        val start = tracker.feed(reel(0, "A", 1), reel(300, "A", 1))
        assertEquals(1, start.counts())

        val reverse = tracker.feed(reel(1000, "B", 0), reel(1300, "B", 0))
        assertEquals(0, reverse.counts())

        val forwardRevisit = tracker.feed(reel(2000, "A", 1), reel(2300, "A", 1))
        assertEquals("A later confirmed forward revisit may count", 1, forwardRevisit.counts())
    }

    @Test
    fun missing_presentation_evidence_neither_counts_nor_leaves_the_viewer() {
        val tracker = ReelsTracker(settle)
        tracker.feed(reel(0, "A", 0), reel(300, "A", 0))
        val gap = tracker.onObservation(reel(500, null))
        assertEquals(0, gap.counts())
        assertTrue(gap.none { it is Decision.ViewerLeft })

        val resumed = tracker.feed(reel(600, "A", 0), reel(1000, "A", 0))
        assertEquals("No reset after a null sample", 0, resumed.counts())
    }

    @Test
    fun unsupported_evidence_never_counts() {
        val tracker = ReelsTracker(settle)
        val decisions = tracker.feed(unsupported(0), unsupported(300), unsupported(600))
        assertEquals(0, decisions.counts())
        assertTrue(decisions.all { it is Decision.Unsupported })
    }

    @Test
    fun stale_observations_are_ignored() {
        val tracker = ReelsTracker(settle)
        tracker.feed(reel(500, "A", 0))
        val stale = tracker.onObservation(reel(100, "B", 1))
        assertEquals(listOf<Decision>(Decision.Ignored("stale_observation")), stale)
    }

    @Test
    fun missing_direction_evidence_inside_a_session_is_unsupported_not_counted() {
        val tracker = ReelsTracker(settle)
        tracker.feed(reel(0, "A", null), reel(300, "A", null))
        val decisions = tracker.feed(reel(1000, "B", null), reel(1300, "B", null))
        assertEquals(0, decisions.counts())
        assertTrue(decisions.any { it == Decision.Unsupported("direction_unknown") })
    }

    @Test
    fun rapid_intermediate_presentation_is_not_counted_documented_limitation() {
        // A is confirmed. B and C arrive faster than the settle interval, so B never settles.
        // Only C is confirmed. This is the intended conservative behaviour and a known miss.
        val tracker = ReelsTracker(settle)
        tracker.feed(reel(0, "A", 0), reel(300, "A", 0))
        val rapid = tracker.feed(reel(1000, "B", 1), reel(1100, "C", 2), reel(1400, "C", 2))
        assertEquals(1, rapid.counts())
    }

    @Test
    fun leaving_clears_pending_candidate_so_it_cannot_count_after_exit() {
        val tracker = ReelsTracker(settle)
        tracker.feed(reel(0, "A", 0), reel(300, "A", 0))
        tracker.feed(reel(1000, "B", 1)) // candidate pending
        assertTrue(tracker.needsResample)
        tracker.feed(outside(1100))
        assertFalse(tracker.needsResample)
        // A fresh session restarts the candidate; nothing from before the exit is carried over.
        val afterReturn = tracker.feed(reel(2000, "B", 1))
        assertEquals(0, afterReturn.counts())
    }
}
