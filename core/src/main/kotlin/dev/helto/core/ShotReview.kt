package dev.helto.core

import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

@Serializable
enum class Kind(val points: Int) { TWO(2), THREE(3), FREE_THROW(1) }

@Serializable
enum class ReviewStatus { VERIFIED, RETRACTED }

@Serializable
enum class Reason { ADDED, CORRECTED, REMOVED }

@Serializable
data class Shot(
    val eventId: String,
    val revision: Int,
    val positionMs: Int,
    val kind: Kind,
    val made: Boolean,
    val status: ReviewStatus,
    val reason: Reason,
    val playerNumber: Int? = null,
) {
    init {
        require(UUID.fromString(eventId).toString() == eventId)
        require(positionMs >= 0 && revision > 0)
        require(playerNumber == null || playerNumber in 1..99)
    }

    fun correct(kind: Kind, made: Boolean, playerNumber: Int? = this.playerNumber) =
        copy(revision = revision + 1, kind = kind, made = made, reason = Reason.CORRECTED, playerNumber = playerNumber)

    fun retract() = copy(revision = revision + 1, status = ReviewStatus.RETRACTED, reason = Reason.REMOVED)

    companion object {
        fun add(positionMs: Int, kind: Kind, made: Boolean, playerNumber: Int? = null) =
            Shot(newId(), 1, positionMs, kind, made, ReviewStatus.VERIFIED, Reason.ADDED, playerNumber)
    }
}

data class Shooting(val makes: Int, val attempts: Int) {
    val percent: Double? = if (attempts == 0) null else 100.0 * makes / attempts
    val reason: String? = if (attempts == 0) "No reviewed attempts" else null
}

@ConsistentCopyVisibility
data class Efficiency internal constructor(
    val numerator: Double?,
    val denominator: Double,
    private val missingReason: String,
) {
    val percent = if (numerator == null || denominator == 0.0) null else 100.0 * numerator / denominator
    val reason = if (percent == null) missingReason else null
}

class ShotStats internal constructor(shots: List<Shot>) {
    val version = 2
    val reviewedAttempts = shots.size
    val points = shots.takeIf { it.isNotEmpty() }?.sumOf { if (it.made) it.kind.points else 0 }
    val pointsReason = if (points == null) "No reviewed shots" else null
    val fieldGoals = shots.filter { it.kind != Kind.FREE_THROW }.shooting()
    val threes = shots.filter { it.kind == Kind.THREE }.shooting()
    val freeThrows = shots.filter { it.kind == Kind.FREE_THROW }.shooting()
    val effectiveFieldGoal = Efficiency(
        numerator = if (fieldGoals.attempts == 0) null else fieldGoals.makes + 0.5 * threes.makes,
        denominator = fieldGoals.attempts.toDouble(),
        missingReason = "No reviewed field goal attempts",
    )
    val trueShooting = Efficiency(
        numerator = points?.toDouble(),
        denominator = 2.0 * (fieldGoals.attempts + 0.44 * freeThrows.attempts),
        missingReason = "No reviewed shots",
    )

    private fun List<Shot>.shooting() = Shooting(count { it.made }, size)
}

@Serializable
private data class History(
    val schemaVersion: Int,
    val sessionId: String,
    val sourceId: String,
    val sha256: String,
    val revisions: List<Shot>,
)

// A clip's measurements are a projection of the full validated journal, never input to a save.
class ShotReview private constructor(private val history: History) {
    val active: List<Shot>
    val stats: ShotStats
    val players: List<PlayerShooting>

    init {
        val latest = mutableMapOf<String, Shot>()
        val occupied = mutableSetOf<Int>()
        for (next in history.revisions) {
            val last = latest[next.eventId]
            if (last == null) {
                require(next.revision == 1 && next.status == ReviewStatus.VERIFIED && next.reason == Reason.ADDED)
                require(occupied.add(next.positionMs)) { "Already reviewed at this position" }
            } else {
                require(last.status == ReviewStatus.VERIFIED)
                when (next.status) {
                    ReviewStatus.VERIFIED -> require(next == last.correct(next.kind, next.made, next.playerNumber))
                    ReviewStatus.RETRACTED -> {
                        require(next == last.retract())
                        occupied.remove(next.positionMs)
                    }
                }
            }
            latest[next.eventId] = next
        }
        active = latest.values.filter { it.status == ReviewStatus.VERIFIED }.sortedBy { it.positionMs }
        stats = ShotStats(active)
        players = shootingRanks(active)
    }

    companion object {
        private const val FILE = "shot-review.json"

        fun read(clip: Clip): ShotReview {
            val source = clip.source
            val digest = requireNotNull(source.sha256)
            require(clip.video.isFile && clip.directory.name == source.sourceId)
            val file = clip.directory.resolve(FILE)
            val data = if (file.exists()) wire.decodeFromString<History>(file.readText())
                else History(2, source.sessionId, source.sourceId, digest, emptyList())
            require(data.schemaVersion in 1..2 && data.sessionId == source.sessionId &&
                data.sourceId == source.sourceId && data.sha256 == digest)
            if (data.schemaVersion == 1) require(data.revisions.all { it.playerNumber == null })
            return ShotReview(data)
        }

        @Synchronized
        fun save(clip: Clip, shot: Shot): ShotReview {
            val current = read(clip)
            val history = current.history
            if (shot in history.revisions) return current
            val update = ShotReview(history.copy(schemaVersion = 2, revisions = history.revisions + shot))
            val temp = File.createTempFile("review", ".tmp", clip.directory)
            try {
                FileOutputStream(temp).use {
                    it.write(wire.encodeToString(update.history).toByteArray())
                    it.fd.sync()
                }
                Files.move(temp.toPath(), clip.directory.resolve(FILE).toPath(),
                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } finally {
                temp.delete()
            }
            return update
        }
    }
}
