package dev.helto.core

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PlayerReviewTest {
    @get:Rule val folder = TemporaryFolder()

    private val clip by lazy {
        val store = ClipStore(folder.root)
        val pending = store.create(Origin.GALLERY)
        pending.video.writeText("synthetic")
        store.publish(pending)
    }

    @Test fun tiesKeepTheSameRankAndUnassignedShotsStayOutOfPlayerTotals() {
        var at = 0
        fun attempts(number: Int, made: Int, count: Int, kind: Kind = Kind.TWO) {
            repeat(count) { ShotReview.save(clip, Shot.add(at++, kind, it < made, number)) }
        }
        attempts(1, 2, 5, Kind.THREE)
        attempts(3, 6, 10)
        attempts(2, 2, 5)
        attempts(2, 1, 1, Kind.FREE_THROW)
        attempts(4, 1, 1)
        attempts(5, 1, 1, Kind.FREE_THROW)
        val review = ShotReview.save(clip, Shot.add(at, Kind.THREE, true))
        assertEquals(24, review.stats.reviewedAttempts)
        val players = review.players
        assertEquals(listOf(1, 3, 2, 4, 5), players.map { it.number })
        assertEquals(listOf(1, 1, 3, null, null), players.map { it.rank })
        assertEquals(5, players[2].stats.points)
        assertEquals(40.0, players[2].stats.effectiveFieldGoal.percent!!, 0.0)
        assertNotNull(players[3].reason)
        assertNull(players[4].stats.effectiveFieldGoal.percent)
        assertEquals(23, players.sumOf { it.stats.reviewedAttempts })
    }

    @Test fun movingAndRemovingAnAttemptRebuildsEligibilityAndRejectsStaleAttribution() {
        repeat(10) { ShotReview.save(clip, Shot.add(it, Kind.TWO, it < 5, if (it < 5) 1 else 2)) }
        val review = ShotReview.read(clip)
        assertEquals(listOf(1, 2), review.players.map { it.rank })
        val shot = review.active.first()
        val change = shot.correct(Kind.THREE, true, 2)
        ShotReview.save(clip, change)
        val next = ShotReview.save(clip, change)
        assertTrue(next.players.all { it.rank == null && it.reason != null })
        assertEquals(3, next.players.first { it.number == 2 }.stats.points)
        assertThrows(IllegalArgumentException::class.java) { ShotReview.save(clip, shot.correct(Kind.TWO, true, 3)) }
        val unassigned = change.correct(Kind.TWO, true, null)
        assertEquals(10, ShotReview.save(clip, unassigned).stats.points)
        assertEquals(8, ShotReview.save(clip, unassigned.retract()).stats.points)
        assertThrows(IllegalArgumentException::class.java) { shot.copy(playerNumber = 0) }
        assertThrows(IllegalArgumentException::class.java) { shot.copy(playerNumber = 100) }
    }

    @Test fun legacyJournalUpgradesOnlyOnSaveAndRejectsDisguisedAssignments() {
        val shot = Shot.add(300, Kind.THREE, true)
        ShotReview.save(clip, shot)
        val file = clip.directory.resolve("shot-review.json")
        val old = file.readText().replace("\"schema_version\":2", "\"schema_version\":1")
            .replace(",\"player_number\":null", "")
        file.writeText(old)
        assertTrue(ShotReview.read(clip).players.isEmpty())
        assertEquals(old, file.readText())
        ShotReview.save(clip, shot.correct(Kind.THREE, true, 9))
        assertEquals(9, ShotReview.read(clip).players.single().number)
        assertTrue(file.readText().contains("\"schema_version\":2"))
        file.writeText(file.readText().replace("\"schema_version\":2", "\"schema_version\":1"))
        assertThrows(IllegalArgumentException::class.java) { ShotReview.read(clip) }
    }
}
