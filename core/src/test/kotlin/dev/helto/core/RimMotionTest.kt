package dev.helto.core

import org.junit.Assert.*
import org.junit.Test

class RimMotionTest {
    private fun sample(vararg positions: Int): List<Int> {
        val finder = RimMotion()
        positions.forEachIndexed { n, y ->
            val frame = IntArray(32 * 48) { i ->
                val dx = i % 32 - 16
                val dy = i / 32 - y
                if (y == 99 || dx*dx + dy*dy <= 36) 180 else 50
            }
            finder.sample(n * 100, frame)
        }
        return finder.results()
    }

    @Test fun oneDownwardCrossingReturnsTheMiddleObservation() {
        assertEquals(listOf(200), sample(-20, 10, 24, 38, -20))
    }

    @Test fun upwardMotionCutsAndStationaryObjectsDoNotCount() {
        assertTrue(sample(-20, 38, 24, 10, -20).isEmpty())
        assertTrue(sample(-20, 10, 99, 38).isEmpty())
        assertTrue(sample(-20, 24, 24, 24).isEmpty())
    }

    @Test fun netMotionAndLightingDriftDoNotHideAPassingObject() {
        val finder = RimMotion()
        for (n in 0..15) {
            val row = when (n) { 10 -> 8; 11 -> 24; 12 -> 40; else -> -30 }
            finder.sample(100 * n, IntArray(1536) { i ->
                val dx = i % 32 - 16
                val dy = i / 32 - row
                if (dx*dx + dy*dy <= 36) 220
                else if (i / 32 >= 32 && i % 32 < 5 && n % 2 == 0) 150
                else 30 + 2 * n
            })
        }
        assertEquals(listOf(1100), finder.results())
    }

    @Test fun gapsBreakACrossing() {
        val finder = RimMotion()
        finder.sample(0, IntArray(1536))
        for ((i, time) in listOf(100, 500, 600).withIndex()) {
            finder.sample(time, IntArray(1536) { if (it / 512 == i && it % 32 in 10..21) 190 else 0 })
        }
        assertTrue(finder.results().isEmpty())
    }

    @Test fun quietFootageAndIncompleteScansReportDifferentCoverage() {
        val finder = RimMotion()
        repeat(6) { finder.sample(it * 100, IntArray(1536)) }
        val complete = finder.report(expectedSamples = 6)
        assertEquals(3, complete.usableWindows)
        assertEquals(3, complete.totalWindows)
        assertTrue(complete.positions.isEmpty())
        val truncated = finder.report(expectedSamples = 10)
        assertEquals(3, truncated.usableWindows)
        assertEquals(7, truncated.totalWindows)
    }

    @Test fun skippedTargetBreaksMotionEvenWhenDecodedTimesLookClose() {
        val finder = RimMotion()
        finder.sample(0, IntArray(1536), requestedMs = 0)
        for ((i, time) in listOf(150, 300, 400).withIndex()) {
            finder.sample(time, IntArray(1536) { if (it / 512 == i && it % 32 in 10..21) 190 else 0 },
                requestedMs = listOf(100, 300, 400)[i])
        }
        val scan = finder.report(5)
        assertEquals(0, scan.usableWindows)
        assertEquals(2, scan.totalWindows)
        assertTrue(scan.positions.isEmpty())
    }

    @Test fun aCutExcludesTheTransitionAndTheDetectorCanRecover() {
        val finder = RimMotion()
        repeat(4) { finder.sample(it * 100, IntArray(1536)) }
        repeat(5) { finder.sample((it + 4) * 100, IntArray(1536) { 200 }) }
        val scan = finder.report(9)
        assertEquals(2, scan.usableWindows)
        assertEquals(6, scan.totalWindows)
    }

    @Test fun overlappingGapsYieldOneReviewRangeAtThePlaybackOffset() {
        val finder = RimMotion(startMs = 8_050)
        for (slot in 0..11) {
            if (slot == 5) continue
            val target = 8_050 + slot * 100
            finder.sample(target + 12, IntArray(1536), requestedMs = target)
        }
        val result = finder.report(12)
        assertEquals(5, result.usableWindows)
        assertEquals(listOf(8_250..8_850), result.reviewRanges)
        assertTrue(result.positions.isEmpty())
    }

    @Test fun leadingAndTrailingLossStaySeparateAndWithinTheClip() {
        val finder = RimMotion(startMs = 1000)
        for (ms in 1200..1900 step 100) finder.sample(ms, IntArray(1536), requestedMs = ms)
        assertEquals(listOf(1000..1400, 1700..2100), finder.report(12).reviewRanges)
        assertTrue(RimMotion().report(3).reviewRanges.isEmpty())
    }

    @Test fun aNewCameraAngleInvalidatesTheMarkAndPreservesEarlierCues() {
        val scan = RimMotion(startMs = 3000)
        val view = IntArray(16 * 12) { it % 2 * 170 }
        for (slot in 0..9) {
            if (slot == 5) view.indices.forEach { view[it] = 170 - view[it] }
            val patch = IntArray(1536) { if (it / 512 == slot % 5 - 1 && it % 32 in 8..22) 120 else 0 }
            scan.sample(3010 + slot * 100, patch, scene = view)
        }
        val report = scan.report(10)
        assertEquals(3510, report.viewChangeMs)
        assertEquals(listOf(3210), report.positions)
        assertEquals(2, report.usableWindows)
        assertEquals(7, report.totalWindows)
    }

    @Test fun localizedMovementAndUniformExposureChangesKeepTheMark() {
        val scan = RimMotion()
        val view = IntArray(192) { it % 120 }
        scan.sample(0, IntArray(1536), scene = view)
        for (slot in 1..5) {
            scan.sample(slot * 100, IntArray(1536), scene = IntArray(192) {
                if (it < 40) 210 else view[it] + 45
            })
        }
        assertNull(scan.report(6).viewChangeMs)
        assertEquals(3, scan.report(6).usableWindows)
    }

    @Test fun aTimeGapCannotHideAChangedView() {
        val scan = RimMotion()
        scan.sample(0, IntArray(1536), scene = IntArray(192) { it % 2 * 180 })
        scan.sample(900, IntArray(1536), requestedMs = 900, scene = IntArray(192) { 180 - it % 2 * 180 })
        assertEquals(900, scan.report(10).viewChangeMs)
    }

    @Test fun theDecoderCanStopAtACutWithoutInflatingCoverage() {
        val finder = RimMotion()
        repeat(4) { slot ->
            finder.sample(slot * 100, IntArray(1536), scene = IntArray(192) { it % 2 * 170 })
            assertTrue(finder.needsSamples)
        }
        finder.sample(400, IntArray(1536), scene = IntArray(192) { 170 - it % 2 * 170 })
        assertFalse(finder.needsSamples)
        val report = finder.report(expectedSamples = 100)
        assertEquals(1, report.usableWindows)
        assertEquals(97, report.totalWindows)
        assertEquals(listOf(100..9900), report.reviewRanges)
        assertEquals(400, report.viewChangeMs)
    }
}
