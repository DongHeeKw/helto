package dev.helto.core

import kotlin.math.abs
import kotlin.math.sqrt

/** Chroma direction is more stable than absolute RGB under changes in exposure.
 * Only the representative color survives a calibration, never the sampled patch.
 */
class BallColor private constructor(val rgb: Int, private val u: Int, private val v: Int, private val ratio: Int) {
    // Cb and Cr are centered on zero. Gate chroma before fetching full-resolution luma.
    fun possible(cb: Int, cr: Int): Boolean {
        val dot = cb * u + cr * v
        return dot > 0 && cb * cb + cr * cr >= 100 && abs(cb * v - cr * u) * 2 <= dot
    }

    /** 0 = background, 1 = weak edge, 2 = strong core. */
    fun strength(y: Int, cb: Int, cr: Int): Byte {
        if (y < 22 || !possible(cb, cr)) return 0
        val required = ((y + 24) * ratio shr 8).coerceIn(15, 61)
        val chroma = cb * cb + cr * cr
        if (chroma * 3 < required * required) return 0
        return if (chroma >= required * required && abs(cb * v - cr * u) * 3 <= cb * u + cr * v) 2 else 1
    }

    internal fun strength(pixel: Int): Byte {
        val r = pixel shr 16 and 255
        val g = pixel shr 8 and 255
        val b = pixel and 255
        return strength(luma(r, g, b), blue(r, g, b), red(r, g, b))
    }

    companion object {
        val Orange = BallColor(0xe57731, -47, 53, 62)

        private fun luma(r: Int, g: Int, b: Int) = ((66*r + 129*g + 25*b + 128) shr 8) + 16
        private fun blue(r: Int, g: Int, b: Int) = (-38*r - 74*g + 112*b + 128) shr 8
        private fun red(r: Int, g: Int, b: Int) = (112*r - 94*g - 18*b + 128) shr 8

        fun fromPatch(pixels: IntArray): BallColor? {
            require(pixels.size in 1..121)
            fun median(shift: Int): Int {
                val values = IntArray(pixels.size) { pixels[it] shr shift and 255 }
                values.sort()
                return values[values.size / 2]
            }
            val r = median(16)
            val g = median(8)
            val b = median(0)
            val y = luma(r, g, b)
            val cb = blue(r, g, b)
            val cr = red(r, g, b)
            val magnitude = sqrt((cb * cb + cr * cr).toDouble())
            if (magnitude < 18 || y < 29) return null
            val ratio = (magnitude * 132 / (y + 24)).toInt().coerceIn(26, 82)
            val color = BallColor((r shl 16) or (g shl 8) or b, cb, cr, ratio)
            return color.takeIf { pixels.count { color.strength(it).toInt() == 2 } * 2 > pixels.size }
        }
    }
}
