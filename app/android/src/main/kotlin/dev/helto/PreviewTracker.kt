package dev.helto

import android.graphics.Matrix
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.camera.core.ImageProxy
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import dev.helto.core.Crop
import dev.helto.core.LumaPlane
import dev.helto.core.PointTracker

internal enum class PointState { IDLE, SELECTING, TRACKING, LOST }

internal class TrackingFrame(val luma: LumaPlane, val sensorToBuffer: Matrix)

// A new instance for each tap. Only the CameraX worker touches the matcher.
private class Selection(val sensor: Offset) {
    @Volatile var awaitingUi = false
    var lastNs: Long? = null
    private var transform: Matrix? = null
    private var tracker: PointTracker? = null

    fun match(timeNs: Long, frame: TrackingFrame): Offset? {
        val matrix = frame.sensorToBuffer
        if (tracker == null) {
            transform = Matrix(matrix)
            tracker = PointTracker(matrix.pixelAt(sensor) ?: return null)
        } else if (transform != matrix) {
            return null
        }
        val pixel = tracker?.update(timeNs, frame.luma) ?: return null
        return matrix.sensorAt(pixel)
    }
}

// Lives only as long as the preview. All selection and display changes run on
// the main thread. The camera worker passes back a sensor point, never a buffer.
internal class PreviewTracker {
    private val main = Handler(Looper.getMainLooper())
    private val expire = Runnable { reset(PointState.LOST) }
    @Volatile private var selection: Selection? = null

    var geometry: () -> PreviewGeometry? = { null }
    var state by mutableStateOf(PointState.IDLE)
        private set
    var marker by mutableStateOf<Offset?>(null)
        private set

    fun select(tap: Offset) {
        val sensor = geometry()?.sensorAt(tap) ?: return
        reset(PointState.SELECTING)
        selection = Selection(sensor)
        main.postDelayed(expire, 1_500)
    }

    fun clear() = reset(PointState.IDLE)

    private fun reset(next: PointState) {
        main.removeCallbacks(expire)
        selection = null
        marker = null
        state = next
    }

    fun read(image: ImageProxy) {
        if (selection == null) return
        offer(image.imageInfo.timestamp) {
            val y = image.planes[0]
            val rect = image.cropRect
            val crop = Crop(rect.left, rect.top, rect.right, rect.bottom)
            TrackingFrame(
                LumaPlane(y.buffer, y.rowStride, y.pixelStride, crop),
                image.imageInfo.sensorToBufferTransformMatrix,
            )
        }
    }

    fun offer(timestampNs: Long, read: () -> TrackingFrame) {
        val active = selection ?: return
        val last = active.lastNs
        if (active.awaitingUi || (last != null && timestampNs - last < 66_666_667L)) return
        active.lastNs = timestampNs
        val deadline = SystemClock.uptimeMillis() + 500
        val sensor = try {
            active.match(timestampNs, read())
        } catch (_: Exception) {
            // A bad plane or matcher error must not interrupt recording or sampling.
            null
        }
        active.awaitingUi = true
        main.post {
            if (selection !== active) return@post
            val position = sensor?.let { geometry()?.viewAt(it) }
            if (position == null || SystemClock.uptimeMillis() >= deadline) {
                reset(PointState.LOST)
            } else {
                marker = position
                state = PointState.TRACKING
                main.removeCallbacks(expire)
                main.postAtTime(expire, deadline)
                active.awaitingUi = false
            }
        }
    }
}
