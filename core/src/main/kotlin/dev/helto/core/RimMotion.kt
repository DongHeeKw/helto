package dev.helto.core

import kotlin.math.abs

/** Counts of consecutive four-sample windows, including the initial reference. */
data class RimScan(
    val positions: List<Int>,
    val usableWindows: Int,
    val totalWindows: Int,
    val reviewRanges: List<IntRange>,
    val viewChangeMs: Int?,
)

/** Fixed-camera motion near a user-marked rim. No shot or outcome inference. */
class RimMotion(private val startMs: Int = 0) {
    private var reference: IntArray? = null
    private val view = ViewContinuity()
    private var viewChangeMs: Int? = null
    private val ambient = IntArray(3)
    private var previous = -1
    private var previousTarget: Int? = null
    private var samples = 0
    private var consecutive = 0
    private val usableStarts = mutableSetOf<Int>()
    private var above = -1
    private var center = -1
    private var strongest = 0
    private var lastHit = -1
    private val times = mutableListOf<Int>()

    val needsSamples: Boolean get() = viewChangeMs == null

    fun results(): List<Int> = times.toList()

    fun report(expectedSamples: Int): RimScan {
        require(expectedSamples in samples..100)
        val lastRequested = previousTarget
        require(lastRequested == null || (lastRequested - startMs) / STEP_MS < expectedSamples)
        val total = (expectedSamples - 3).coerceAtLeast(0)
        val ranges = mutableListOf<IntRange>()
        // Group overlapping windows so a single missed sample only needs
        // one tap. Include the context needed to review the whole crossing.
        for (index in 0 until total) {
            if (index in usableStarts) continue
            val first = startMs + index * STEP_MS
            val end = first + 3 * STEP_MS
            val last = ranges.lastOrNull()
            if (last != null && first <= last.last) ranges[ranges.lastIndex] = last.first..end
            else ranges.add(first..end)
        }
        return RimScan(results(), usableStarts.size, total, ranges, viewChangeMs)
    }

    private fun reset() {
        above = -1
        center = -1
        strongest = 0
    }

    /** A 32 by 48 luminance patch. Three 16-row bands span the rim. */
    fun sample(ms: Int, luma: IntArray, requestedMs: Int? = null, scene: IntArray? = null) {
        require(ms >= 0 && luma.size == 32 * 48 && (requestedMs == null || requestedMs >= 0))
        val target = requestedMs ?: startMs + samples * STEP_MS
        require(target >= startMs && (target - startMs) % STEP_MS == 0)
        samples++
        val skipped = previousTarget?.let { target - it != STEP_MS } == true
        previousTarget = target
        if (viewChangeMs != null) return
        if (scene != null && view.changedView(scene)) {
            viewChangeMs = ms
            reset()
            return
        }
        val base = reference
        val gap = ms - previous
        previous = ms
        if (base == null || skipped || gap !in 40..185) {
            consecutive = 1
            reference = luma.copyOf()
            ambient.fill(0)
            reset()
            return
        }
        val changed = IntArray(3)
        for (i in luma.indices) {
            if (abs(luma[i] - base[i]) >= 24) changed[i / 512]++
            base[i] = luma[i]
        }
        if (changed.sum() > luma.size * .67) {
            reset()
            consecutive = 0
            reference = null
            return
        }
        // Count continuous input, even during suppression of duplicate cues.
        consecutive++
        if (consecutive >= 4) usableStarts.add((target - startMs) / STEP_MS - 3)
        if (lastHit >= 0 && ms - lastHit < 800) return
        // A net can move even when the hoop is empty. Subtract recent activity
        // in each band independently, freezing that estimate during a crossing.
        val top = (changed[0] - ambient[0]).coerceAtLeast(0)
        val middle = (changed[1] - ambient[1]).coerceAtLeast(0)
        val bottom = (changed[2] - ambient[2]).coerceAtLeast(0)
        if (above >= 0 && ms - above > 1000) reset()
        if (above < 0) {
            if (top >= 42 && top > middle && top > bottom * 2) {
                above = ms
            } else {
                for (i in ambient.indices) ambient[i] = (ambient[i] * 3 + changed[i] + 2) / 4
            }
            return
        }
        if (center >= 0 && bottom >= 42 && bottom > top && bottom >= middle) {
            times.add(center)
            lastHit = ms
            reset()
        } else if (middle >= 42 && middle >= top && middle >= bottom && middle > strongest) {
            center = ms
            strongest = middle
        }
    }

    companion object {
        const val STEP_MS = 100
    }
}

internal class ViewContinuity {
    private var previousScene: IntArray? = null

    // Remove a shared brightness shift, then require widespread changes.
    // Moving balls and players near the mark should not invalidate a whole view.
    fun changedView(scene: IntArray): Boolean {
        require(scene.size == 16 * 12)
        val before = previousScene
        if (before == null) {
            previousScene = scene.copyOf()
            return false
        }
        val shift = (scene.sum() - before.sum()) / scene.size
        val quadrants = IntArray(4)
        for (i in scene.indices) {
            if (abs(scene[i] - before[i] - shift) >= 32) {
                quadrants[(i / 96) * 2 + (i % 16) / 8]++
            }
        }
        scene.copyInto(before)
        return quadrants.sum() >= 96 && quadrants.count { it >= 18 } >= 3
    }
}
