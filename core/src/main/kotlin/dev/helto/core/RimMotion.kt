package dev.helto.core

import kotlin.math.abs

/** Counts of consecutive four-sample windows, including the initial reference. */
data class RimScan(val positions: List<Int>, val usableWindows: Int, val totalWindows: Int)

/** Fixed-camera motion near a user-marked rim. No shot or outcome inference. */
class RimMotion {
    private var reference: IntArray? = null
    private val ambient = IntArray(3)
    private var previous = -1
    private var previousTarget: Int? = null
    private var samples = 0
    private var consecutive = 0
    private var usable = 0
    private var above = -1
    private var center = -1
    private var strongest = 0
    private var lastHit = -1
    private val times = mutableListOf<Int>()

    fun results(): List<Int> = times.toList()

    fun report(expectedSamples: Int): RimScan {
        require(expectedSamples >= samples)
        return RimScan(results(), usable, (expectedSamples - 3).coerceAtLeast(0))
    }

    private fun reset() {
        above = -1
        center = -1
        strongest = 0
    }

    /** A 32 by 48 luminance patch. Three 16-row bands span the rim. */
    fun sample(ms: Int, luma: IntArray, requestedMs: Int? = null) {
        require(ms >= 0 && luma.size == 32 * 48 && (requestedMs == null || requestedMs >= 0))
        samples++
        val skipped = previousTarget?.let { requestedMs == null || requestedMs - it != 100 } == true
        previousTarget = requestedMs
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
        if (consecutive >= 4) usable++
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
}
