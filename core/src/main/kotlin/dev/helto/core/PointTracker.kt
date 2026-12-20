package dev.helto.core

import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.sqrt

data class Pixel(val x: Int, val y: Int)

// Borrowed for one update. Absolute reads leave the owner's position untouched.
class LumaPlane(
    private val buffer: ByteBuffer,
    private val rowStride: Int,
    private val pixelStride: Int,
    val crop: Crop,
) {
    private val start = buffer.position()

    init {
        require(crop.left in 0 until crop.right && crop.top in 0 until crop.bottom)
        require(pixelStride > 0 && rowStride > (crop.right - 1L) * pixelStride)
        val last = (crop.bottom - 1L) * rowStride + (crop.right - 1L) * pixelStride
        require(last < buffer.remaining())
    }

    internal operator fun get(x: Int, y: Int) =
        buffer.get(start + y * rowStride + x * pixelStride).toInt() and 0xff
}

private const val RADIUS = 7
private const val SIDE = 2 * RADIUS + 1
private const val AREA = SIDE * SIDE
private const val SEARCH = 16
private const val WINDOW = SEARCH * 2 + SIDE

// Experimental, single-selection tracker. Compare to the original texture at every
// step. Never adapt to an occluder or resume from a previous selection after loss.
class PointTracker(selection: Pixel) {
    private var point: Pixel? = selection
    private var lastNs: Long? = null
    private var crop: Crop? = null
    private val template = IntArray(AREA)
    private val tile = IntArray(WINDOW * WINDOW)
    private val scores = DoubleArray((2 * SEARCH + 1) * (2 * SEARCH + 1))
    private var templateSum = 0
    private var templateEnergy = 0.0

    fun update(timestampNs: Long, plane: LumaPlane): Pixel? {
        val previous = point ?: return null
        val last = lastNs
        if (last != null && timestampNs <= last) return previous
        point = when {
            last == null && !initialize(previous, plane) -> null
            last != null && timestampNs - last > 500_000_000L -> null
            crop != plane.crop -> null
            else -> match(previous, plane)
        }
        lastNs = timestampNs
        return point
    }

    private fun initialize(at: Pixel, plane: LumaPlane): Boolean {
        val bounds = plane.crop
        if (at.x !in bounds.left + RADIUS until bounds.right - RADIUS ||
            at.y !in bounds.top + RADIUS until bounds.bottom - RADIUS
        ) return false
        crop = bounds
        var i = 0
        var squares = 0
        for (y in at.y - RADIUS..at.y + RADIUS) for (x in at.x - RADIUS..at.x + RADIUS) {
            val value = plane[x, y]
            template[i++] = value
            templateSum += value
            squares += value * value
        }
        templateEnergy = energy(squares, templateSum)
        return templateEnergy >= MIN_ENERGY
    }

    private fun match(at: Pixel, plane: LumaPlane): Pixel? {
        val bounds = plane.crop
        val left = maxOf(at.x - SEARCH, bounds.left + RADIUS)
        val top = maxOf(at.y - SEARCH, bounds.top + RADIUS)
        val width = minOf(at.x + SEARCH, bounds.right - RADIUS - 1) - left + 1
        val height = minOf(at.y + SEARCH, bounds.bottom - RADIUS - 1) - top + 1
        // Copy only the search neighborhood, avoiding repeated native buffer reads.
        for (y in 0 until height + SIDE - 1) for (x in 0 until width + SIDE - 1) {
            tile[y * WINDOW + x] = plane[left - RADIUS + x, top - RADIUS + y]
        }
        var best = 0
        for (i in 0 until width * height) {
            scores[i] = correlation(i / width * WINDOW + i % width)
            if (scores[i] > scores[best]) best = i
        }
        if (scores[best] < 0.83) return null
        val x = best % width
        val y = best / width
        // Neighboring pixels are part of the same peak. Reject competing peaks.
        for (i in 0 until width * height) {
            if (abs(i % width - x) < 4 && abs(i / width - y) < 4) continue
            if (scores[best] - scores[i] < 0.08) return null
        }
        return Pixel(left + x, top + y)
    }

    // Zero-mean normalized cross-correlation tolerates a change in exposure.
    private fun correlation(start: Int): Double {
        var sum = 0
        var squares = 0
        var product = 0
        var i = 0
        for (row in 0 until SIDE) {
            val offset = start + row * WINDOW
            for (column in 0 until SIDE) {
                val value = tile[offset + column]
                sum += value
                squares += value * value
                product += value * template[i++]
            }
        }
        val energy = energy(squares, sum)
        if (energy < MIN_ENERGY) return -1.0
        return (product - sum.toDouble() * templateSum / AREA) / sqrt(energy * templateEnergy)
    }

    private fun energy(squares: Int, sum: Int) = squares - sum.toDouble() * sum / AREA

    private companion object {
        const val MIN_ENERGY = AREA * 12.0 * 12.0
    }
}
