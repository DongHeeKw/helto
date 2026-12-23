package dev.helto

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageFormat
import android.graphics.Paint
import android.graphics.RectF
import android.media.Image
import dev.helto.core.PersonBox
import dev.helto.core.PersonTracker
import dev.helto.core.SpacingMove
import dev.helto.core.TrackedPerson
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.tensorflow.lite.Interpreter

internal data class PlayerFrame(val slot: Int, val ms: Int, val image: Bitmap, val tracks: List<TrackedPerson>)
internal class PlayerScan(val frames: List<PlayerFrame>, val anchor: PlayerFrame, val requested: Int)

internal suspend fun scanPlayers(
    context: Context, video: File, position: Int, duration: Int, progress: (Float) -> Unit,
): PlayerScan = withContext(Dispatchers.IO) {
    require(position in 0 until duration)
    val step = PersonTracker.STEP_MS
    val start = position - minOf(10, position / step) * step
    val end = position + minOf(duration - position, SpacingMove.DURATION_MS + step / 2 + 1)
    val tracker = PersonTracker()
    val frames = mutableListOf<PlayerFrame>()
    var geometry: Pair<Int, Int>? = null
    PersonDetector(context).use { detector ->
        decodeSamples(video, start, end, step, progress) { slot, ms, image, rotation ->
            val crop = image.cropRect
            val size = crop.width() to crop.height()
            check(geometry == null || geometry == size)
            geometry = size
            val scene = IntArray(192)
            val bitmap = image.thumbnail(rotation, scene)
            val tracks = tracker.sample(slot, ms, detector.detect(bitmap), scene)
            frames.add(PlayerFrame(slot, ms, bitmap, tracks))
            true
        }
    }
    // A later frame across a gap cannot stand in for the requested instant.
    PlayerScan(frames, frames.single { it.slot == position }, 1 + (end - start - 1) / step)
}

// Keep at most 17 small display-oriented frames, never a borrowed Image or plane.
private fun Image.thumbnail(rotation: Int, scene: IntArray): Bitmap {
    require(format == ImageFormat.YUV_420_888)
    val crop = cropRect
    val scale = maxOf(crop.width(), crop.height(), 512)
    val w = (crop.width() * 512 / scale).coerceAtLeast(1)
    val h = (crop.height() * 512 / scale).coerceAtLeast(1)
    val luma = Channel(planes[0])
    val blue = Channel(planes[1])
    val red = Channel(planes[2])
    for (i in scene.indices) {
        val x = crop.left + (2 * (i % 16) + 1) * crop.width() / 32
        val y = crop.top + (2 * (i / 16) + 1) * crop.height() / 24
        scene[i] = luma[x, y]
    }
    val pixels = IntArray(w * h)
    for (row in 0 until h) {
        val y = crop.top + (2 * row + 1) * crop.height() / (2 * h)
        for (col in 0 until w) {
            val x = crop.left + (2 * col + 1) * crop.width() / (2 * w)
            val light = 298 * (luma[x, y] - 16) + 128
            val u = blue[x / 2, y / 2] - 128
            val v = red[x / 2, y / 2] - 128
            val index = when (rotation) {
                0 -> row * w + col
                90 -> col * h + h - 1 - row
                180 -> pixels.lastIndex - row * w - col
                270 -> (w - 1 - col) * h + row
                else -> error("Unsupported rotation")
            }
            pixels[index] = Color.rgb(((light + 409 * v) shr 8).coerceIn(0, 255),
                ((light - 100 * u - 208 * v) shr 8).coerceIn(0, 255),
                ((light + 516 * u) shr 8).coerceIn(0, 255))
        }
    }
    val rotated = rotation == 90 || rotation == 270
    return Bitmap.createBitmap(pixels, if (rotated) h else w, if (rotated) w else h, Bitmap.Config.ARGB_8888)
}

private const val SIDE = 320

/** EfficientDet Lite0 metadata v1, uint8 RGB with built-in detection postprocessing. */
internal class PersonDetector(context: Context) : AutoCloseable {
    private val model = context.assets.open("efficientdet-lite0.tflite").use { stream ->
        val bytes = stream.readBytes()
        ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()).apply { put(bytes); rewind() }
    }
    private val interpreter = Interpreter(model, Interpreter.Options().setNumThreads(2))
    private val image = Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888)
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val pixels = IntArray(SIDE * SIDE)
    private val rgb = ByteBuffer.allocateDirect(3 * pixels.size).order(ByteOrder.nativeOrder())
    private val limit = interpreter.getOutputTensor(0).shape()[1]
    private val boxes = Array(limit) { FloatArray(4) }
    private val classes = FloatArray(limit)
    private val scores = FloatArray(limit)
    private val count = FloatArray(1)
    private val outputs = mapOf<Int, Any>(0 to arrayOf(boxes), 1 to arrayOf(classes), 2 to arrayOf(scores), 3 to count)

    fun detect(frame: Bitmap): List<PersonBox> {
        val size = maxOf(frame.width, frame.height).toFloat()
        val w = frame.width / size
        val h = frame.height / size
        val left = (1 - w) / 2
        val top = (1 - h) / 2
        image.eraseColor(Color.BLACK)
        Canvas(image).drawBitmap(frame, null, RectF(left * SIDE, top * SIDE, (left + w) * SIDE, (top + h) * SIDE), paint)
        image.getPixels(pixels, 0, SIDE, 0, 0, SIDE, SIDE)
        rgb.rewind()
        for (p in pixels) rgb.put((p shr 16).toByte()).put((p shr 8).toByte()).put(p.toByte())
        rgb.rewind()
        interpreter.runForMultipleInputsOutputs(arrayOf(rgb), outputs)
        fun x(raw: Float) = ((raw - left) / w).toDouble().coerceIn(0.0, 1.0)
        fun y(raw: Float) = ((raw - top) / h).toDouble().coerceIn(0.0, 1.0)
        return buildList {
            for (i in 0 until count[0].toInt().coerceIn(0, limit)) {
                // The embedded label map starts at class 0 (person).
                if (classes[i] != 0f || scores[i] < PersonTracker.MIN_SCORE) continue
                val (t, l, b, r) = boxes[i]
                if (x(l) < x(r) && y(t) < y(b)) add(PersonBox(x(l), y(t), x(r), y(b), scores[i].toDouble()))
            }
        }
    }

    override fun close() = interpreter.close()
}
