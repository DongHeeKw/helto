package dev.helto

import android.graphics.Matrix
import androidx.compose.ui.geometry.Offset
import androidx.test.platform.app.InstrumentationRegistry
import dev.helto.core.Crop
import dev.helto.core.LumaPlane
import java.nio.ByteBuffer
import org.junit.Assert.*
import org.junit.Test

class PreviewTrackerTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val tracker = PreviewTracker().apply {
        geometry = { PreviewGeometry(Matrix(), 64, 64, 64, 64) }
    }
    private val center = Offset(32.5f, 32.5f)
    private val data = ByteArray(64 * 64).also { java.util.Random(7).nextBytes(it) }

    private fun frame(matrix: Matrix = Matrix()) = TrackingFrame(
        LumaPlane(ByteBuffer.wrap(data), 64, 1, Crop(0, 0, 64, 64)), matrix,
    )

    @Test fun markerFollowsTheDetailSkipsStaleFramesAndExpiresWithoutNewEvidence() {
        instrumentation.runOnMainSync { tracker.select(center) }
        tracker.offer(100_000_000) { frame() }
        instrumentation.runOnMainSync { assertEquals(center, tracker.marker) }
        tracker.offer(90_000_000) { throw AssertionError("Read an old frame") }
        tracker.offer(110_000_000) { throw AssertionError("Read an excess frame") }
        val moved = ByteArray(data.size)
        for (y in 0 until 64) data.copyInto(moved, y * 64 + 7, y * 64, y * 64 + 57)
        tracker.offer(200_000_000) {
            TrackingFrame(LumaPlane(ByteBuffer.wrap(moved), 64, 1, Crop(0, 0, 64, 64)), Matrix())
        }
        instrumentation.runOnMainSync {
            assertEquals(PointState.TRACKING, tracker.state)
            assertEquals(Offset(39.5f, 32.5f), tracker.marker)
        }
        android.os.SystemClock.sleep(550)
        instrumentation.runOnMainSync {
            assertEquals(PointState.LOST, tracker.state)
            assertNull(tracker.marker)
        }
    }

    @Test fun lateMatchCannotRestoreAClearedOrReplacedSelection() {
        instrumentation.runOnMainSync {
            tracker.select(center)
            tracker.offer(0) { frame() }
            tracker.select(Offset(20.5f, 20.5f))
        }
        instrumentation.runOnMainSync {
            assertEquals(PointState.SELECTING, tracker.state)
            assertNull(tracker.marker)
            tracker.offer(1) { frame() }
            tracker.clear()
        }
        instrumentation.runOnMainSync {
            assertEquals(PointState.IDLE, tracker.state)
            assertNull(tracker.marker)
        }
    }

    @Test fun changedProjectionAndFrameFailureLoseOnlyTheCurrentPoint() {
        instrumentation.runOnMainSync { tracker.select(center) }
        tracker.offer(0) { frame() }
        instrumentation.runOnMainSync {
            assertEquals(PointState.TRACKING, tracker.state)
            assertEquals(center, tracker.marker)
        }
        tracker.offer(100_000_000) { frame(Matrix().apply { setScale(2f, 2f) }) }
        instrumentation.runOnMainSync {
            assertEquals(PointState.LOST, tracker.state)
            assertNull(tracker.marker)
            tracker.select(center)
        }
        tracker.offer(200_000_000) { error("Plane unavailable") }
        instrumentation.runOnMainSync {
            assertEquals(PointState.LOST, tracker.state)
            assertNull(tracker.marker)
        }
        tracker.offer(300_000_000) { throw AssertionError("Unexpected plane read") }
    }
}
