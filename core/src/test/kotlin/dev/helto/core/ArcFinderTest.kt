package dev.helto.core

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.roundToInt

class ArcFinderTest {
    private fun picture(x: Int, y: Int, color: Int = 0xffde7028.toInt(), otherX: Int? = null) =
        IntArray(160 * 100) { i ->
            val dy = i / 160 - y
            val dx = i % 160 - x
            val other = i % 160 - (otherX ?: 0)
            if (dx * dx + dy * dy <= 16 || otherX != null && other * other + dy * dy <= 16) color else 0xff303b48.toInt()
        }

    private fun scan(ys: List<Int>, skip: Int? = null, otherX: ((Int) -> Int)? = null): List<ArcHint> {
        val finder = ArcFinder()
        ys.forEachIndexed { i, y ->
            if (i != skip) finder.sample(i * 200, 160, 100, picture(28 + 9 * i, y, otherX = otherX?.invoke(i)))
        }
        return finder.results()
    }

    @Test fun curvedFlightProducesASingleReplayTargetAtItsPeak() {
        val arc = scan((0..9).map { (20 + 1.8 * (it - 4) * (it - 4)).roundToInt() }).single()
        assertEquals(800, arc.positionMs)
        assertEquals(5, arc.path.size)
        assertEquals(0.4, arc.path[2].x, .01)
    }

    @Test fun rejectsStationaryStraightBouncingAndIncompleteTracks() {
        assertTrue(scan(List(10) { 30 }).isEmpty())
        assertTrue(scan(List(10) { 20 + it * 4 }).isEmpty())
        assertTrue(scan(listOf(30, 46, 52, 46, 30)).isEmpty())
        assertTrue(scan(listOf(37, 25, 20, 25, 37), skip = 2).isEmpty())
    }

    @Test fun aDistractorWithoutHorizontalTravelLeavesOneClearArc() {
        val cue = scan(listOf(37, 25, 20, 25, 37)) { 145 }.single()
        assertEquals(400, cue.positionMs)
        assertTrue(cue.path.all { it.x < .5 })
    }

    @Test fun twoEquallyPlausibleFlightsHaveNoWinner() {
        val heights = listOf(37, 25, 20, 25, 37)
        assertEquals(1, scan(heights).size)
        assertTrue(scan(heights) { 145 - 9 * it }.isEmpty())
    }

    @Test fun unrelatedColorsAndLargeFlatSurfacesSupplyNoPosition() {
        val finder = ArcFinder()
        listOf(38, 25, 20, 25, 38).forEachIndexed { i, y ->
            finder.sample(i * 200, 160, 100, picture(20 + i * 10, y, 0xff2052ff.toInt()))
        }
        assertTrue(finder.results().isEmpty())
        finder.sample(1000, 160, 100, IntArray(16000) { 0xffe27229.toInt() })
        assertTrue(finder.results().isEmpty())
    }
}
