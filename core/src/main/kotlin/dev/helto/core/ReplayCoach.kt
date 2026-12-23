package dev.helto.core

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

data class Vec(val x: Double, val y: Double) {
    operator fun minus(b: Vec) = Vec(x - b.x, y - b.y)
    operator fun plus(b: Vec) = Vec(x + b.x, y + b.y)
    operator fun times(scale: Double) = Vec(x * scale, y * scale)
    fun distance(b: Vec) = hypot(x - b.x, y - b.y)
    internal fun cross(b: Vec) = x * b.y - y * b.x
    internal fun dot(b: Vec) = x * b.x + y * b.y
}

class SpacingMove internal constructor(val start: Vec, val end: Vec, val before: Double, val after: Double) {
    val version = "spacing-v1"
    fun at(fraction: Double): Vec {
        val t = fraction.coerceIn(0.0, 1.0)
        return start + (end - start) * (t * t * (3 - 2 * t))
    }

    companion object { const val DURATION_MS = 1200 }
}

/** A planar homography for a user-marked rectangle, in metres. */
class Floor private constructor(
    val width: Double, val depth: Double,
    private val origin: Vec, private val horizontal: Vec, private val vertical: Vec,
    private val sx: Double, private val sy: Double,
) {
    fun project(foot: Vec): Vec? {
        val offset = foot - origin
        val area = horizontal.cross(vertical)
        val a = offset.cross(vertical) / area
        val b = horizontal.cross(offset) / area
        val scale = 1 + (sx - 1) * a + (sy - 1) * b
        if (scale < 1e-6) return null
        val x = a * sx / scale
        val y = b * sy / scale
        if (x !in -1e-8..1.00000001 || y !in -1e-8..1.00000001) return null
        return Vec(width * x.coerceIn(0.0, 1.0), depth * y.coerceIn(0.0, 1.0))
    }

    fun spacing(me: Vec, others: List<Vec>): SpacingMove? {
        fun inside(p: Vec, margin: Double) = p.x in margin..width - margin && p.y in margin..depth - margin
        if (!inside(me, .4) || others.isEmpty() || others.any { !inside(it, 0.0) }) return null
        val before = others.minOf { it.distance(me) }
        if (before < .75) return null
        var best: SpacingMove? = null
        for (length in listOf(2.0, 1.0)) for (i in 0 until 16) {
            val angle = i * PI / 8
            val step = Vec(cos(angle), sin(angle)) * length
            val end = me + step
            if (!inside(end, .4)) continue
            // Check the closest point on the entire segment, including the endpoints.
            if (others.any {
                val t = ((it - me).dot(step) / step.dot(step)).coerceIn(0.0, 1.0)
                it.distance(me + step * t) < .75
            }) continue
            val after = others.minOf { it.distance(end) }
            if (after >= before + .25 && after > (best?.after ?: before) + 1e-8) {
                best = SpacingMove(me, end, before, after)
            }
        }
        return best
    }

    companion object {
        fun from(corners: List<Vec>, width: Double, depth: Double): Floor? {
            if (corners.size != 4 || width !in 1.0..30.0 || depth !in 1.0..30.0) return null
            if (corners.any { it.x !in 0.0..1.0 || it.y !in 0.0..1.0 }) return null
            val edges = corners.indices.map { corners[(it + 1) % 4] - corners[it] }
            if (edges.indices.any { edges[it].cross(edges[(it + 1) % 4]) < .01 }) return null
            val u = edges[0]
            val v = corners[3] - corners[0]
            // In the affine basis (u,v), choose the two projective scale factors
            // which map the opposite corner to (1,1) and preserve the other three.
            val diagonal = corners[2] - corners[0]
            val a = diagonal.cross(v) / u.cross(v)
            val b = u.cross(diagonal) / u.cross(v)
            return Floor(width, depth, corners[0], u, v, (a + b - 1) / a, (a + b - 1) / b)
        }
    }
}
