package dev.helto

import android.graphics.ImageFormat
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.SystemClock
import dev.helto.core.ArcFinder
import dev.helto.core.ArcHint
import dev.helto.core.BallColor
import dev.helto.core.RimMotion
import dev.helto.core.RimScan
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

// Decode a single continuous segment. Thumbnail seeks can repeat keyframes,
// which destroys the curvature of the five-point track.
internal suspend fun scanArcs(
    video: File, start: Int, end: Int, color: BallColor = BallColor.Orange, report: (Float) -> Unit,
): List<ArcHint> {
    val finder = ArcFinder()
    val sampler = MaskSampler(color)
    val decoded = decodeSamples(video, start, end, ArcFinder.STEP_MS, report) { target, ms, image, rotation ->
        sampler.sample(finder, target, ms, image, rotation)
        true
    }
    check(decoded >= 5)
    return finder.results()
}

internal data class RimTarget(val x: Float, val y: Float, val width: Float)

internal suspend fun scanRim(
    video: File, start: Int, end: Int, rim: RimTarget, report: (Float) -> Unit,
): RimScan {
    val finder = RimMotion(startMs = start)
    val grid = IntArray(32 * 48)
    val scene = IntArray(16 * 12)
    var dimensions: Pair<Int, Int>? = null
    decodeSamples(video, start, end, RimMotion.STEP_MS, report) { target, ms, image, rotation ->
        require(image.format == ImageFormat.YUV_420_888)
        val crop = image.cropRect
        val w = crop.width()
        val h = crop.height()
        val size = w to h
        check(dimensions == null || dimensions == size)
        dimensions = size
        val luma = Channel(image.planes[0])
        val rotated = rotation == 90 || rotation == 270
        val step = minOf(w, h) * rim.width / 32
        for (i in grid.indices) {
            val x = (rim.x * (if (rotated) h else w) + (i % 32 - 15.5f) * step).toInt()
            val y = (rim.y * (if (rotated) w else h) + (i / 32 - 23.5f) * step).toInt()
            val u = when (rotation) { 90 -> y; 180 -> w - 1 - x; 270 -> w - 1 - y; else -> x }
            val v = when (rotation) { 90 -> h - 1 - x; 180 -> h - 1 - y; 270 -> x; else -> y }
            grid[i] = luma[crop.left + u.coerceIn(0, w - 1), crop.top + v.coerceIn(0, h - 1)]
        }
        // Sample the full cropped frame in sensor order. The rotation is
        // constant within a track and does not affect the change test.
        for (i in scene.indices) {
            val u = (2 * (i % 16) + 1) * w / 32
            val v = (2 * (i / 16) + 1) * h / 24
            scene[i] = luma[crop.left + u, crop.top + v]
        }
        finder.sample(ms, grid, requestedMs = target, scene = scene)
        finder.needsSamples
    }
    return finder.report(expectedSamples = 1 + (end - start - 1) / RimMotion.STEP_MS)
}

internal suspend fun decodeSamples(
    video: File, start: Int, end: Int, step: Int, report: (Float) -> Unit,
    // Return false to end after the output image and buffer are released.
    sample: (Int, Int, Image, Int) -> Boolean,
) = withContext(Dispatchers.IO) {
    require(start >= 0 && end - start in 1..10_000)
    val extractor = MediaExtractor()
    var decoded = 0
    try {
        extractor.setDataSource(video.path)
        val track = (0 until extractor.trackCount).first {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
        }
        extractor.selectTrack(track)
        val format = extractor.getTrackFormat(track)
        val rotation = if (format.containsKey(MediaFormat.KEY_ROTATION)) format.getInteger(MediaFormat.KEY_ROTATION) else 0
        val origin = extractor.sampleTime
        if (start > 0) extractor.seekTo(origin + start * 1000L, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        format.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
        val decoder = MediaCodec.createDecoderByType(requireNotNull(format.getString(MediaFormat.KEY_MIME)))
        try {
            decoder.configure(format, null, null, 0)
            decoder.start()
            val info = MediaCodec.BufferInfo()
            var target = start.toLong()
            var ended = false
            val deadline = SystemClock.elapsedRealtime() + 45_000
            while (target < end) {
                ensureActive()
                check(SystemClock.elapsedRealtime() < deadline)
                if (!ended) {
                    val input = decoder.dequeueInputBuffer(2_000)
                    if (input >= 0) {
                        val size = extractor.readSampleData(requireNotNull(decoder.getInputBuffer(input)), 0)
                        if (size < 0) {
                            decoder.queueInputBuffer(input, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            ended = true
                        } else {
                            decoder.queueInputBuffer(input, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val output = decoder.dequeueOutputBuffer(info, 5_000)
                if (output < 0) continue
                var sampled = false
                var keepScanning = true
                try {
                    if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                        val ms = (info.presentationTimeUs - origin) / 1000L
                        while (target < end && ms - target > step / 2) target += step
                        if (target < end && ms in target until end.toLong()) {
                            keepScanning = requireNotNull(decoder.getOutputImage(output)).use {
                                sample(target.toInt(), ms.toInt(), it, rotation)
                            }
                            decoded++
                            sampled = true
                            target += step
                        }
                    }
                } finally {
                    decoder.releaseOutputBuffer(output, false)
                }
                if (!keepScanning) break
                if (sampled) withContext(Dispatchers.Main) {
                    report(((target - start).toFloat() / (end - start)).coerceAtMost(1f))
                }
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
            }
        } finally {
            decoder.release()
        }
    } finally {
        extractor.release()
    }
    decoded
}

internal class Channel(plane: Image.Plane) {
    private val data = plane.buffer
    private val offset = data.position()
    private val row = plane.rowStride
    private val pixel = plane.pixelStride
    operator fun get(x: Int, y: Int) = data.get(offset + row * y + pixel * x).toInt() and 255
}

// Reuse the small mask across a scan. Chroma rejects most locations before
// luma access. No frame-sized RGB conversion or bitmap allocation is needed.
private class MaskSampler(private val color: BallColor) {
    private var mask = ByteArray(0)
    private var columns = IntArray(0)
    private var left = -1
    private var cropWidth = 0

    fun sample(finder: ArcFinder, target: Int, decoded: Int, image: Image, rotation: Int) {
        require(image.format == ImageFormat.YUV_420_888)
        val crop = image.cropRect
        val scale = maxOf(crop.width(), crop.height(), 256)
        val w = (crop.width() * 256 / scale).coerceAtLeast(1)
        val h = (crop.height() * 256 / scale).coerceAtLeast(1)
        if (mask.size != w * h) mask = ByteArray(w * h)
        if (columns.size != w || left != crop.left || cropWidth != crop.width()) {
            left = crop.left
            cropWidth = crop.width()
            columns = IntArray(w) { left + (2 * it + 1) * cropWidth / (2 * w) }
        }
        val planes = image.planes
        val luma = Channel(planes[0])
        val blue = Channel(planes[1])
        val red = Channel(planes[2])
        val step = when (rotation) {
            90 -> h
            180 -> -1
            270 -> -h
            else -> 1
        }
        for (y in 0 until h) {
            val py = crop.top + (2 * y + 1) * crop.height() / (2 * h)
            var index = when (rotation) {
                90 -> h - 1 - y
                180 -> mask.lastIndex - y * w
                270 -> (w - 1) * h + y
                else -> y * w
            }
            for (px in columns) {
                val cb = blue[px / 2, py / 2] - 128
                val cr = red[px / 2, py / 2] - 128
                mask[index] = if (color.possible(cb, cr)) color.strength(luma[px, py], cb, cr) else 0
                index += step
            }
        }
        val rotated = rotation == 90 || rotation == 270
        finder.sampleMask(target, decoded, if (rotated) h else w, if (rotated) w else h, mask)
    }
}
