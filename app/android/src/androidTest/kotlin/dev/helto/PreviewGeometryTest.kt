package dev.helto

import android.graphics.Matrix
import androidx.compose.ui.geometry.Offset
import dev.helto.core.Pixel
import org.junit.Assert.*
import org.junit.Test

class PreviewGeometryTest {
    @Test fun rotatedPreviewWithPaddingAndCroppedAnalysisShareTheSameSensorPoint() {
        // Rotate 400 x 300 clockwise and center in a 500 x 400 view.
        val display = Matrix().apply {
            setRotate(90f)
            postTranslate(400f, 0f)
        }
        val geometry = PreviewGeometry(display, 500, 400, 300, 400)
        assertNull(geometry.sensorAt(Offset(50f, 200f)))
        assertNull(geometry.sensorAt(Offset(400f, 200f)))

        val sensor = requireNotNull(geometry.sensorAt(Offset(319f, 121f)))
        assertEquals(Offset(121f, 81f), sensor)
        val analysis = Matrix().apply {
            setTranslate(-20f, -10f)
            postScale(.5f, .5f)
        }
        val pixel = requireNotNull(analysis.pixelAt(sensor))
        assertEquals(Pixel(50, 35), pixel)
        val fromBuffer = requireNotNull(analysis.sensorAt(pixel))
        assertEquals(Offset(319f, 121f), geometry.viewAt(fromBuffer))
        assertNull(geometry.viewAt(Offset(0f, 325f)))
    }

    @Test fun mirroredPreviewRejectsTopAndBottomBarsAndInvalidMaps() {
        val mirror = Matrix().apply {
            setScale(-2f, 2f)
            postTranslate(400f, 50f)
        }
        val geometry = PreviewGeometry(mirror, 400, 300, 200, 100)
        assertNull(geometry.sensorAt(Offset(200f, 49f)))
        assertNull(geometry.sensorAt(Offset(200f, 250f)))
        val point = requireNotNull(geometry.sensorAt(Offset(358f, 91f)))
        assertEquals(Offset(21f, 20.5f), point)
        assertEquals(Offset(358f, 91f), geometry.viewAt(point))
        val singular = Matrix().apply { setScale(0f, 0f) }
        assertNull(PreviewGeometry(singular, 100, 100, 100, 100).sensorAt(Offset(10f, 10f)))
        assertNull(singular.sensorAt(Pixel(10, 10)))
        assertNull(Matrix().pixelAt(Offset(-.1f, 10f)))
    }
}
