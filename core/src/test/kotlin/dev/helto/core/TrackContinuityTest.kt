package dev.helto.core

import org.junit.Assert.*
import org.junit.Test

class TrackContinuityTest {
    private fun box(x: Double) = PersonBox(x - .05, .2, x + .05, .62, .90)

    @Test fun crossingPeopleCannotSilentlyExchangeNumbers() {
        val tracker = PersonTracker()
        val first = tracker.sample(0, 0, listOf(box(.38), box(.62), box(.83)))
        val next = tracker.sample(200, 200, listOf(box(.46), box(.54), box(.84)))
        assertEquals(first.map { it.id }, next.map { it.id })
        val after = tracker.sample(400, 400, listOf(box(.46), box(.54), box(.85)))
        val old = next.take(2).map { it.id }
        assertTrue(after.take(2).none { it.id in old })
        assertEquals(first.last().id, after.last().id)
        assertEquals(3, after.map { it.id }.distinct().size)
    }

    @Test fun aTimingBreakCannotReuseAnOldMotionEstimate() {
        val tracker = PersonTracker()
        fun id(slot: Int, ms: Int, x: Double) = tracker.sample(slot, ms, listOf(box(x))).single().id
        val first = id(0, 80, .10)
        assertEquals(first, id(200, 200, .16))
        assertEquals(first, id(400, 400, .26))
        val later = id(800, 800, .25)
        assertNotEquals(first, later)
        assertEquals(later, id(1000, 1000, .16))
        assertTrue(tracker.sample(1200, 1200, emptyList()).isEmpty())
    }
}
