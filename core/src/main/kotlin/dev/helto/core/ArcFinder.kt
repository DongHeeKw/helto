package dev.helto.core

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.tanh

data class ArcPoint(val x: Double, val y: Double)
data class ArcHint(
    val positionMs: Int,
    val path: List<ArcPoint>,
    val aspectRatio: Double,
    val model: String = "ball-arc-v3",
) {
    fun projectedPath(width: Int, height: Int, currentMs: Int, playing: Boolean): List<ArcPoint> {
        if (playing || currentMs != positionMs || width <= 0 || height <= 0) return emptyList()
        val w = minOf(width.toDouble(), height * aspectRatio)
        val h = w / aspectRatio
        return path.map { ArcPoint((width - w) / 2 + it.x * w, (height - h) / 2 + it.y * h) }
    }
}

/** One scan, in playback order. No pixels are kept after sample() returns. */
class ArcFinder {
    private data class Region(val center: ArcPoint, val diameter: Double, val density: Double)
    private data class Flight(val path: List<ArcPoint>, val score: Double)

    private data class Frame(val time: Int, val regions: List<Region>)

    private val window = ArrayDeque<Frame>()
    private val hits = mutableListOf<ArcHint>()
    private var last: Int? = null
    private var lastScore = 0.0
    private var frameWidth = 0
    private var frameHeight = 0
    private var queue = IntArray(0)

    fun results(): List<ArcHint> = hits.toList()

    fun sample(positionMs: Int, width: Int, height: Int, pixels: IntArray) {
        require(width in 1..320 && height in 1..320 && pixels.size == width * height)
        val mask = ByteArray(pixels.size) { BallColor.Orange.strength(pixels[it]) }
        sampleMask(positionMs, positionMs, width, height, mask)
    }

    /** Consumes a mutable 0/1/2 mask in display order. The decoder can reuse it immediately. */
    fun sampleMask(positionMs: Int, decodedMs: Int, width: Int, height: Int, mask: ByteArray) {
        require(positionMs >= 0 && decodedMs >= 0 && width in 1..320 && height in 1..320 && mask.size == width * height)
        if (last?.let { positionMs - it != STEP_MS } == true || width != frameWidth || height != frameHeight ||
            window.lastOrNull()?.let { decodedMs - it.time !in 100..300 } == true) {
            window.clear()
        }
        last = positionMs
        frameWidth = width
        frameHeight = height
        val regions = locate(width, height, mask)
        if (regions.isEmpty()) {
            window.clear()
            return
        }
        window.addLast(Frame(decodedMs, regions))
        if (window.size < 5) return
        val peak = window[2].time
        val flight = selectFlight()
        window.removeFirst()
        val (path, score) = flight ?: return
        if (hits.isNotEmpty() && peak - hits.last().positionMs < 1000) {
            if (score <= lastScore) return
            hits.removeLast()
        }
        lastScore = score
        hits.add(ArcHint(peak, path, width.toDouble() / height))
    }

    private fun selectFlight(): Flight? {
        // Normalize time before comparing velocity. Integer subtraction preserves
        // precision for a short window late in a long clip.
        val t = DoubleArray(5) { (window[it].time - window[2].time).toDouble() / STEP_MS }
        val track = ArrayList<Region>(5)
        val ax = DoubleArray(3)
        val ay = DoubleArray(3)
        var best: Flight? = null
        var second = 0.0
        var budget = 1800
        fun extend() {
            val i = track.size
            if (i == 5) {
                val score = flightScore(track, t, ax, ay)
                val previous = best?.score ?: 0.0
                if (score > previous) {
                    second = previous
                    best = Flight(track.map { it.center }, score)
                } else second = maxOf(second, score)
                return
            }
            for (region in window[i].regions) {
                if (--budget < 0) return
                val p = region.center
                if (i > 0) {
                    val lastRegion = track[i - 1]
                    val q = lastRegion.center
                    val dt = t[i] - t[i - 1]
                    val vx = (p.x - q.x) / dt
                    val vy = (p.y - q.y) / dt
                    if (abs(vx) > .27 || abs(vy) > .32 || region.diameter / lastRegion.diameter !in 0.57..1.75) continue
                    if (i >= 2) {
                        val r = track[i - 2].center
                        val before = t[i - 1] - t[i - 2]
                        val x = 2 * (vx - (q.x - r.x) / before) / (dt + before)
                        val y = 2 * (vy - (q.y - r.y) / before) / (dt + before)
                        if (abs(x) > .085 || y !in -0.055..0.23) continue
                        if (i == 2 && (r.y < p.y + .01 || q.y < p.y - .012)) continue
                        if (i > 2 && p.y < track[2].center.y - .012) continue
                        ax[i - 2] = x
                        ay[i - 2] = y
                    }
                }
                track.add(region)
                extend()
                track.removeAt(track.lastIndex)
            }
        }
        extend()
        // Never select a winner if a search was truncated.
        return best?.takeIf { budget >= 0 && it.score >= .90 && it.score - second >= .12 }
    }

    private fun flightScore(track: List<Region>, t: DoubleArray, ax: DoubleArray, ay: DoubleArray): Double {
        val peak = track[2].center
        val span = abs(track[4].center.x - track[0].center.x)
        if (track[4].center.y - peak.y < .01 || span < .04) return 0.0
        val left = (track[0].center.y - peak.y) * 4 / (t[0] * t[0])
        val right = (track[4].center.y - peak.y) * 4 / (t[4] * t[4])
        val scale = track.maxOf { it.diameter } / track.minOf { it.diameter }
        val density = track.maxOf { it.density } - track.minOf { it.density }
        val change = (1..4).maxOf { abs(ln(track[it].diameter / track[it - 1].diameter)) }
        val features = doubleArrayOf(
            minOf(left, right) * 10, abs(left - right) * 8, span * 12 / (t[4] - t[0]),
            ax.maxOf { abs(it) } * 20, (ay.max() - ay.min()) * 15, ay.sum() * 5,
            (scale - 1) * 3, density * 4, ay.min() * 10, change * 4,
        )
        val reject = FlightWeights.last[0]
        val accept = FlightWeights.last[1]
        var logit = accept.last() - reject.last()
        FlightWeights.first.forEachIndexed { index, row ->
            val hidden = tanh(row.last() + features.indices.sumOf { row[it] * features[it] })
            logit += hidden * (accept[index] - reject[index])
        }
        return 1 / (1 + exp(-logit))
    }

    private fun locate(width: Int, height: Int, mask: ByteArray): List<Region> {
        if (queue.size < mask.size) queue = IntArray(mask.size)
        val found = ArrayList<Region>(6)
        for (start in mask.indices) {
            if (mask[start].toInt() != 2) continue
            var strong = 0
            var size = 0
            var cursor = 0
            fun add(index: Int) {
                if (mask[index].toInt() == 0) return
                if (mask[index].toInt() == 2) strong++
                mask[index] = 0
                queue[size++] = index
            }
            add(start)
            var left = width
            var right = 0
            var top = height
            var bottom = 0
            while (cursor < size) {
                val id = queue[cursor++]
                val x = id % width
                val y = id / width
                left = minOf(left, x)
                right = maxOf(right, x)
                top = minOf(top, y)
                bottom = maxOf(bottom, y)
                if (x > 0) add(id - 1)
                if (x + 1 < width) add(id + 1)
                if (y > 0) add(id - width)
                if (y + 1 < height) add(id + width)
            }
            val w = right - left + 1
            val h = bottom - top + 1
            if (minOf(w, h) < 4 || maxOf(w, h) > minOf(width, height) * .20 ||
                w.toDouble() / h !in 0.56..1.78 || size.toDouble() / (w * h) < .44 ||
                strong < 4 || strong * 5 < size) continue
            if (found.size == 6) return emptyList()
            val center = ArcPoint((left + right + 1) / (2.0 * width), (top + bottom + 1) / (2.0 * height))
            found.add(Region(center, (w + h) / 2.0, size.toDouble() / (w * h)))
        }
        return found
    }

    companion object {
        const val STEP_MS = 200
    }
}
