package dev.helto.core

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ShotReviewTest {
    @get:Rule val folder = TemporaryFolder()
    private val store by lazy { ClipStore(folder.root) }

    private fun clip(): Clip {
        val pending = store.create(Origin.GALLERY)
        pending.video.writeText("synthetic content")
        return store.publish(pending)
    }

    @Test fun unknownIsDifferentFromAConfirmedMiss() {
        val clip = clip()
        val empty = ShotReview.read(clip).stats
        assertNull(empty.points)
        assertNotNull(empty.fieldGoals.reason)
        val review = ShotReview.save(clip, Shot.add(0, Kind.FREE_THROW, false))
        assertEquals(0, review.stats.points)
        assertNull(review.stats.fieldGoals.percent)
        assertEquals(0.0, review.stats.freeThrows.percent!!, 0.0)
        assertNull(review.stats.freeThrows.reason)
    }

    @Test fun efficiencyUsesAllReviewedAttemptsAndPreservesTheUnderlyingRatios() {
        val clip = clip()
        val attempts = List(12) { index ->
            Shot.add(index * 100, if (index < 2) Kind.THREE else Kind.TWO, index < 6)
        }
        attempts.reversed().forEach { ShotReview.save(clip, it) }
        val stats = ShotReview.read(clip).stats
        assertEquals(2, stats.version)
        assertEquals(12, stats.reviewedAttempts)
        assertEquals(14, stats.points)
        assertEquals(7.0, stats.effectiveFieldGoal.numerator!!, 0.0)
        assertEquals(12.0, stats.effectiveFieldGoal.denominator, 0.0)
        assertEquals(100.0 * 7 / 12, stats.effectiveFieldGoal.percent!!, 1e-9)
        assertEquals(100.0 * 14 / 24, stats.trueShooting.percent!!, 1e-9)
        val mixed = ShotReview.save(clip, Shot.add(1400, Kind.FREE_THROW, true)).stats
        assertEquals(15.0, mixed.trueShooting.numerator!!, 0.0)
        assertEquals(24.88, mixed.trueShooting.denominator, 1e-9)
        assertEquals(1500.0 / 24.88, mixed.trueShooting.percent!!, 1e-9)
        assertEquals(stats.effectiveFieldGoal, mixed.effectiveFieldGoal)
    }

    @Test fun correctionsAndRetractionsRecomputeEfficiencyWithoutClampingOrInventingZero() {
        val clip = clip()
        val three = Shot.add(0, Kind.THREE, true)
        val first = ShotReview.save(clip, three).stats
        assertEquals(150.0, first.effectiveFieldGoal.percent!!, 0.0)
        assertEquals(150.0, first.trueShooting.percent!!, 0.0)
        val miss = three.correct(Kind.FREE_THROW, false)
        ShotReview.save(clip, miss)
        val corrected = ShotReview.save(clip, miss).stats
        assertEquals(1, corrected.reviewedAttempts)
        assertNull(corrected.effectiveFieldGoal.percent)
        assertNotNull(corrected.effectiveFieldGoal.reason)
        assertEquals(0.0, corrected.trueShooting.percent!!, 0.0)
        assertNull(corrected.trueShooting.reason)
        ShotReview.save(clip, miss.retract())
        val empty = ShotReview.read(clip).stats
        assertEquals(0, empty.reviewedAttempts)
        assertNull(empty.trueShooting.numerator)
        assertNull(empty.trueShooting.percent)
        assertNotNull(empty.trueShooting.reason)
        assertNull(empty.effectiveFieldGoal.percent)
        assertNotNull(empty.effectiveFieldGoal.reason)
    }

    @Test fun revisionsRebuildStatsAndSeekOrderWithoutCountingDuplicates() {
        val clip = clip()
        val first = Shot.add(2400, Kind.TWO, true)
        ShotReview.save(clip, first)
        ShotReview.save(clip, first)
        ShotReview.save(clip, Shot.add(125, Kind.THREE, false))
        ShotReview.save(clip, Shot.add(4020, Kind.FREE_THROW, true))
        val corrected = first.correct(Kind.THREE, true)
        val review = ShotReview.save(clip, corrected)
        assertEquals(listOf(125, 2400, 4020), review.active.map { it.positionMs })
        assertEquals(4, review.stats.points)
        assertEquals(50.0, review.stats.fieldGoals.percent!!, 0.0)
        assertEquals(2, review.stats.threes.attempts)
        assertThrows(IllegalArgumentException::class.java) {
            ShotReview.save(clip, first.correct(Kind.TWO, false))
        }
        ShotReview.save(clip, corrected.retract())
        val reopened = ShotReview.read(store.list().single())
        assertEquals(1, reopened.stats.points)
        assertEquals(2, reopened.active.size)
        assertEquals("synthetic content", clip.video.readText())
    }

    @Test fun retractionReturnsToUnknownAndDeletionRemovesHistory() {
        val clip = clip()
        val shot = Shot.add(120, Kind.THREE, true)
        ShotReview.save(clip, shot)
        assertThrows(IllegalArgumentException::class.java) {
            ShotReview.save(clip, Shot.add(120, Kind.THREE, true))
        }
        assertNull(ShotReview.save(clip, shot.retract()).stats.points)
        store.delete(clip)
        assertFalse(clip.directory.exists())
        assertThrows(IllegalArgumentException::class.java) { ShotReview.save(clip, shot) }
    }

    @Test fun damagedAndForeignLogsAreNeverOverwritten() {
        val a = clip()
        val b = clip()
        val shot = Shot.add(0, Kind.TWO, true)
        ShotReview.save(a, shot)
        val log = b.directory.resolve("shot-review.json")
        a.directory.resolve(log.name).copyTo(log)
        assertThrows(IllegalArgumentException::class.java) { ShotReview.read(b) }
        log.writeText("damaged")
        assertThrows(IllegalArgumentException::class.java) { ShotReview.save(b, shot) }
        assertEquals("damaged", log.readText())
        assertThrows(IllegalArgumentException::class.java) { Shot.add(-1, Kind.TWO, false) }
    }
}
