package dev.helto.core

import kotlin.math.hypot

data class PersonBox(
    val left: Double, val top: Double, val right: Double, val bottom: Double, val score: Double,
) {
    init {
        require(left >= 0 && left < right && right <= 1 && top >= 0 && top < bottom && bottom <= 1)
        require(score in 0.0..1.0)
    }

    val foot = Vec((left + right) / 2, bottom)
    private val width = right - left
    private val height = bottom - top

    internal fun distance(other: PersonBox, from: Vec = foot): Double {
        if (other.height / height !in .6..1.7 || other.width / width !in .45..2.2) return Double.POSITIVE_INFINITY
        return hypot((from.x - other.foot.x) / maxOf(width, other.width),
            (from.y - other.foot.y) * 2 / maxOf(height, other.height))
    }
}

data class TrackedPerson(val id: Int, val box: PersonBox)

/** Short-lived scan ids. Only continue a unique best match in both directions. */
class PersonTracker {
    private var previous = emptyList<TrackedPerson>()
    private var origins = emptyMap<Int, Vec>()
    private var previousInterval = STEP_MS
    private var lastSlot = -STEP_MS
    private var lastMs = -STEP_MS
    private var next = 1
    private val view = ViewContinuity()

    fun sample(slot: Int, ms: Int, boxes: List<PersonBox>, scene: IntArray? = null): List<TrackedPerson> {
        require(slot >= 0 && slot > lastSlot && ms - slot in 0..100)
        val changed = scene != null && view.changedView(scene)
        val elapsed = ms - lastMs
        if (changed || slot - lastSlot != STEP_MS || elapsed !in 100..300) {
            previous = emptyList()
            origins = emptyMap()
        }
        lastSlot = slot
        lastMs = ms
        val current = boxes.filter { it.score >= MIN_SCORE }
        val costs = previous.map { track -> current.map { track.box.distance(it) } }
        // A close pair can swap order between two frames. Motion may veto
        // a nearest match, but cannot create associations or missing boxes.
        val forward = previous.mapIndexed { index, track ->
            val nearest = unique(costs[index]) ?: return@mapIndexed null
            val origin = origins[track.id] ?: return@mapIndexed nearest
            val foot = track.box.foot
            val expected = foot + (foot - origin) * (elapsed.toDouble() / previousInterval)
            val predicted = unique(current.map { track.box.distance(it, expected) })
            nearest.takeIf { it == predicted }
        }
        origins = previous.associate { it.id to it.box.foot }
        previousInterval = elapsed
        previous = current.mapIndexed { i, box ->
            val match = unique(costs.map { it[i] })?.takeIf { forward[it] == i }
            TrackedPerson(if (match == null) next++ else previous[match].id, box)
        }
        return previous
    }

    private fun unique(costs: List<Double>): Int? {
        val best = costs.indices.minByOrNull { costs[it] } ?: return null
        if (costs[best] > 1.1 || costs.indices.any { it != best && costs[it] - costs[best] < .25 }) return null
        return best
    }

    companion object {
        const val MODEL = "efficientdet-lite0-metadata-1"
        const val VERSION = "mutual-motion-v2"
        const val STEP_MS = 200
        const val MIN_SCORE = .35
    }
}
