package dev.helto

import android.graphics.ImageFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.SystemClock
import dev.helto.core.CaptureSample
import dev.helto.core.Clip
import dev.helto.core.Crop
import dev.helto.core.FakePerception
import dev.helto.core.Frame
import java.io.IOException
import java.io.InputStream

internal class LowStorage : IOException()

// The picker grant is temporary. Keep an exact private copy, independent of the provider.
internal fun importVideo(input: InputStream, clip: Clip, limit: Long): Boolean {
    if (limit <= 0) throw LowStorage()
    clip.video.outputStream().use { output ->
        var copied = 0L
        val buffer = ByteArray(128 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            copied += count
            if (copied > limit) throw LowStorage()
            output.write(buffer, 0, count)
        }
    }
    val frame = decodeFirstFrame(clip)
    return try {
        val sample = CaptureSample(frame, FakePerception.detect(frame))
        clip.samples.writeText(sample.encode() + "\n")
        true
    } catch (_: Exception) {
        // The video is valid even if inference or the sidecar fails.
        false
    }
}

private fun decodeFirstFrame(clip: Clip): Frame {
    val extractor = MediaExtractor()
    try {
        extractor.setDataSource(clip.video.path)
        val track = (0 until extractor.trackCount).first {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
        }
        extractor.selectTrack(track)
        val format = extractor.getTrackFormat(track)
        val rotation = if (format.containsKey(MediaFormat.KEY_ROTATION)) {
            format.getInteger(MediaFormat.KEY_ROTATION)
        } else 0
        val decoder = MediaCodec.createDecoderByType(requireNotNull(format.getString(MediaFormat.KEY_MIME)))
        try {
            decoder.configure(format, null, null, 0)
            decoder.start()
            return firstOutput(decoder, extractor, rotation, clip)
        } finally {
            decoder.release()
        }
    } finally {
        extractor.release()
    }
}

// Read a decoded output PTS, since compressed input samples may arrive in decode order.
private fun firstOutput(decoder: MediaCodec, extractor: MediaExtractor, rotation: Int, clip: Clip): Frame {
    val info = MediaCodec.BufferInfo()
    val deadline = SystemClock.elapsedRealtime() + 10_000
    var ended = false
    while (SystemClock.elapsedRealtime() < deadline) {
        if (!ended) {
            val index = decoder.dequeueInputBuffer(10_000)
            if (index >= 0) {
                val size = extractor.readSampleData(requireNotNull(decoder.getInputBuffer(index)), 0)
                if (size < 0) {
                    decoder.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    ended = true
                } else {
                    decoder.queueInputBuffer(index, 0, size, extractor.sampleTime, 0)
                    extractor.advance()
                }
            }
        }
        val output = decoder.dequeueOutputBuffer(info, 10_000)
        if (output < 0) continue
        try {
            if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                val format = decoder.getOutputFormat(output)
                val image = decoder.getOutputImage(output)
                val width = image?.width ?: format.getInteger(MediaFormat.KEY_WIDTH)
                val height = image?.height ?: format.getInteger(MediaFormat.KEY_HEIGHT)
                val crop = image?.cropRect?.let { Crop(it.left, it.top, it.right, it.bottom) }
                    ?: Crop(0, 0, width, height)
                return Frame(
                    sessionId = clip.source.sessionId,
                    sourceId = clip.source.sourceId,
                    captureMonotonicNs = null,
                    mediaPtsUs = info.presentationTimeUs,
                    width = width,
                    height = height,
                    rotationDegrees = rotation,
                    crop = crop,
                    mirror = false,
                    pixelFormat = if (image?.format == ImageFormat.YUV_420_888) "YUV_420_888" else "UNKNOWN",
                )
            }
            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
        } finally {
            decoder.releaseOutputBuffer(output, false)
        }
    }
    throw IOException("No decodable video frame")
}
