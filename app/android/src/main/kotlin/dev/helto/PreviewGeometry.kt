package dev.helto

import android.graphics.Matrix
import android.graphics.RectF
import androidx.camera.core.ResolutionInfo
import androidx.camera.view.PreviewView
import androidx.compose.ui.geometry.Offset
import dev.helto.core.Pixel

// CameraX may give the preview and the analysis stream different fields of view.
// Its sensor transforms account for rotation, cropping and mirroring. FIT_CENTER
// still needs an explicit visible rectangle to exclude taps on the black bars.
internal class PreviewGeometry(
    private val sensorToView: Matrix,
    viewWidth: Int,
    viewHeight: Int,
    imageWidth: Int,
    imageHeight: Int,
) {
    private val visible = RectF(0f, 0f, imageWidth.toFloat(), imageHeight.toFloat()).apply {
        val view = RectF(0f, 0f, viewWidth.toFloat(), viewHeight.toFloat())
        val fit = Matrix()
        fit.setRectToRect(this, view, Matrix.ScaleToFit.CENTER)
        fit.mapRect(this)
    }

    fun sensorAt(tap: Offset): Offset? {
        if (!visible.contains(tap.x, tap.y)) return null
        return sensorToView.inverse()?.map(tap)
    }

    fun viewAt(sensor: Offset) = sensorToView.map(sensor)?.takeIf { visible.contains(it.x, it.y) }
}

internal fun PreviewView.geometry(info: ResolutionInfo): PreviewGeometry? {
    val transform = sensorToViewTransform ?: return null
    val crop = info.cropRect
    val swap = info.rotationDegrees % 180 != 0
    return PreviewGeometry(
        transform, width, height,
        if (swap) crop.height() else crop.width(),
        if (swap) crop.width() else crop.height(),
    )
}

private fun Matrix.map(point: Offset): Offset? {
    val xy = floatArrayOf(point.x, point.y)
    mapPoints(xy)
    if (!xy[0].isFinite() || !xy[1].isFinite()) return null
    return Offset(xy[0], xy[1])
}

private fun Matrix.inverse() = Matrix().takeIf { invert(it) }

internal fun Matrix.pixelAt(sensor: Offset): Pixel? {
    val buffer = map(sensor) ?: return null
    if (buffer.x < 0f || buffer.y < 0f) return null
    return Pixel(buffer.x.toInt(), buffer.y.toInt())
}

internal fun Matrix.sensorAt(pixel: Pixel) = inverse()?.map(Offset(pixel.x + .5f, pixel.y + .5f))
