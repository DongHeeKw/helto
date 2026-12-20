package dev.helto.core

import java.nio.ByteBuffer
import org.junit.Assert.*
import org.junit.Test

class PointTrackerTest {
    private val center = Pixel(48, 32)
    private val crop = Crop(6, 4, 90, 60)

    // A synthetic detail on an otherwise plain plane. Include an offset, row
    // padding and interleaving so flat-array indexing cannot accidentally pass.
    private fun plane(vararg points: Pixel, brightness: Int = 0, bounds: Crop = crop): LumaPlane {
        val stride = 208
        val data = ByteBuffer.allocateDirect(stride * 64 + 3)
        data.position(3)
        for (y in 0 until 64) for (x in 0 until 96) {
            val point = points.firstOrNull { x - it.x in -7..7 && y - it.y in -7..7 }
            val value = if (point == null) 80 else {
                val dx = x - point.x + 7
                val dy = y - point.y + 7
                20 + (dx * 23 + dy * 17 + dx * dy * 29) % 180
            }
            data.put(3 + y * stride + x * 2, (value + brightness).toByte())
        }
        return LumaPlane(data, stride, 2, bounds)
    }

    @Test fun followsTranslationAndBrightnessChangesInPaddedBuffers() {
        val tracker = PointTracker(center)
        assertEquals(center, tracker.update(0, plane(center)))
        for ((index, point) in listOf(Pixel(58, 29), Pixel(67, 32), Pixel(74, 40)).withIndex()) {
            assertEquals(point, tracker.update((index + 1) * 100_000_000L, plane(point, brightness = 35)))
        }
    }

    @Test fun rejectsBlankSelectionsAndPatchesOutsideTheCrop() {
        assertNull(PointTracker(center).update(0, plane()))
        val edge = Pixel(8, 24)
        assertNull(PointTracker(edge).update(0, plane(edge)))
    }

    @Test fun disappearanceOrAmbiguousMatchesRequireAnewSelection() {
        for (next in listOf(plane(), plane(Pixel(39, 32), Pixel(57, 32)))) {
            val tracker = PointTracker(center)
            assertEquals(center, tracker.update(0, plane(center)))
            assertNull(tracker.update(100_000_000L, next))
            assertNull(tracker.update(200_000_000L, plane(center)))
        }
    }

    @Test fun skipsOldFramesAndDropsOnLongGapsOrGeometryChanges() {
        val tracker = PointTracker(center)
        assertEquals(center, tracker.update(10L, plane(center)))
        assertEquals(center, tracker.update(9L, plane()))
        assertEquals(center, tracker.update(10L, plane()))
        assertNull(tracker.update(1_000_000_000L, plane(center)))
        val resized = PointTracker(center)
        assertEquals(center, resized.update(0, plane(center)))
        assertNull(resized.update(100_000_000L, plane(center, bounds = crop.copy(left = 10))))
    }
}
