package dev.helto.core

import org.junit.Assert.*
import org.junit.Test

class ReplayCoachTest {
    private fun box(x: Double, score: Double = .8) = PersonBox(x - .05, .2, x + .05, .6, score)
    private val area = listOf(Vec(.25, .25), Vec(.75, .25), Vec(1.0, .75), Vec(0.0, .75))

    @Test fun tracksSurviveReorderingButNotMissingOrAmbiguousPeople() {
        val tracker = PersonTracker()
        fun ids(at: Int, vararg boxes: PersonBox) =
            tracker.sample(at, at + 17, boxes.toList()).map { it.id }
        val first = ids(0, box(.2), box(.8), box(.5, .1))
        assertEquals(2, first.size)
        assertEquals(first.reversed(), ids(200, box(.81), box(.21)))
        assertEquals(first.take(1), ids(400, box(.22)))
        assertFalse(first.last() in ids(600, box(.8), box(.21)))
        val split = ids(800, box(.20), box(.22))
        assertEquals(2, split.distinct().size)
        assertFalse(first.first() in split)
    }

    @Test fun skippedSlotsTimingBreaksAndChangesOfViewEndAssociations() {
        val tracker = PersonTracker()
        val scene = IntArray(192) { if (it % 2 == 0) 200 else 20 }
        fun id(at: Int, ms: Int, grid: IntArray = scene) =
            tracker.sample(at, ms, listOf(box(.3)), grid).single().id
        val start = id(0, 0)
        val gap = id(400, 400)
        assertNotEquals(start, gap)
        val changed = id(600, 600, scene.reversedArray())
        assertNotEquals(gap, changed)
        assertThrows(IllegalArgumentException::class.java) { id(800, 999) }
        assertThrows(IllegalArgumentException::class.java) { box(.0) }
    }

    @Test fun perspectiveMapsTheIntersectionOfDiagonalsToCenterAndRejectsInvalidGround() {
        val floor = requireNotNull(Floor.from(area, 15.0, 14.0))
        val middle = requireNotNull(floor.project(Vec(.5, 5.0 / 12)))
        assertEquals(7.5, middle.x, 1e-8)
        assertEquals(7.0, middle.y, 1e-8)
        assertNull(floor.project(Vec(.05, .26)))
        assertNull(Floor.from(area.reversed(), 15.0, 14.0))
        assertNull(Floor.from(listOf(area[0], area[2], area[1], area[3]), 15.0, 14.0))
        assertNull(Floor.from(List(4) { area.first() }, 15.0, 14.0))
    }

    @Test fun spacingUsesOnlyTheAnchorAndStaysInsideTheMarkedFloor() {
        val me = Vec(7.0, 6.0)
        val other = Vec(8.0, 6.0)
        val floor = requireNotNull(Floor.from(area, 15.0, 14.0))
        val move = requireNotNull(floor.spacing(me, listOf(other)))
        assertEquals(me, move.at(0.0))
        assertTrue(move.end.x < me.x)
        assertEquals(2.0, move.end.distance(me), 1e-8)
        assertEquals(3.0, move.after, 1e-8)
        assertEquals(1.0, move.before, 1e-8)
        assertEquals(1.0, move.at(.5).distance(me), 1e-8)
        assertNull(floor.spacing(me, emptyList()))
        assertNull(floor.spacing(me, listOf(me)))
        assertNull(floor.spacing(Vec(.1, .1), listOf(other)))
        assertNull(floor.spacing(me, listOf(Vec(16.0, 6.0))))
    }
}
