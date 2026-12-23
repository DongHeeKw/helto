package dev.helto

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class PlayerScanTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun localModelSeparatesTwoDrawnFiguresAndRejectsEmptyFloor() {
        val bitmap = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(0xffe6dfcc.toInt())
        val ink = Paint(Paint.ANTI_ALIAS_FLAG)
        ink.color = 0xffb58455.toInt()
        canvas.drawRect(0f, 225f, 640f, 360f, ink)
        PersonDetector(context).use { model ->
            assertTrue(model.detect(bitmap).isEmpty())
            for (x in listOf(170f, 460f)) {
                canvas.save()
                canvas.translate(x, 25f)
                ink.color = 0xffa5653c.toInt()
                canvas.drawOval(-18f, 0f, 18f, 42f, ink)
                canvas.drawRect(-11f, 35f, 11f, 54f, ink)
                ink.color = 0xff232024.toInt()
                canvas.drawOval(-19f, -2f, 19f, 19f, ink)
                for (side in listOf(-1f, 1f)) {
                    ink.color = 0xffa5653c.toInt()
                    ink.strokeCap = Paint.Cap.ROUND
                    ink.strokeWidth = 16f
                    canvas.drawLine(34f * side, 62f, 49f * side, 153f, ink)
                    ink.strokeWidth = 21f
                    canvas.drawLine(18f * side, 165f, 24f * side, 268f, ink)
                    ink.color = 0xff202637.toInt()
                    ink.strokeWidth = 33f
                    canvas.drawLine(14f * side, 137f, 18f * side, 188f, ink)
                    ink.strokeWidth = 14f
                    canvas.drawLine(24f * side, 275f, 39f * side, 276f, ink)
                }
                ink.color = if (x < 300) 0xff315999.toInt() else 0xffb92620.toInt()
                canvas.drawRoundRect(-35f, 48f, 35f, 145f, 12f, 12f, ink)
                canvas.restore()
            }
            val boxes = model.detect(bitmap).sortedBy { it.left }
            assertEquals(boxes.toString(), 2, boxes.size)
            assertEquals(.266, boxes.first().foot.x, .05)
            assertEquals(.719, boxes.last().foot.x, .05)
            assertEquals(.85, boxes.first().foot.y, .10)
        }
    }

    @Test fun playerScanKeepsTheRequestedAnchorAndDecodedTime() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("syntheticDrill") == "true")
        val file = context.cacheDir.resolve("synthetic-drill.webm")
        assertEquals(1217241L, file.length())
        val scan = runBlocking { scanPlayers(context, file, 2235, 9000) {} }
        assertEquals(17, scan.frames.size)
        assertEquals(2235, scan.anchor.slot)
        assertTrue(scan.anchor.ms in 2235..2335)
        assertTrue(scan.frames.all { it.tracks.isEmpty() })
    }
}
