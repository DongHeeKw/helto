package dev.helto

import android.view.Surface
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.VideoCapture
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import dev.helto.core.CaptureSample
import dev.helto.core.Clip
import dev.helto.core.Crop
import dev.helto.core.Frame
import dev.helto.core.LiveAnalysis
import java.util.concurrent.Executor

internal fun bindCamera(
    owner: LifecycleOwner,
    view: PreviewView,
    worker: Executor,
    analyzer: ImageAnalysis.Analyzer,
    ready: (VideoCapture<Recorder>, Boolean, Preview) -> Unit,
    failed: () -> Unit,
): () -> Unit {
    val future = ProcessCameraProvider.getInstance(view.context)
    var disposed = false
    var release: (() -> Unit)? = null
    future.addListener({
        if (disposed) return@addListener
        try {
            val provider = future.get()
            val lens = CameraSelector.DEFAULT_BACK_CAMERA
            val rotation = view.display?.rotation ?: Surface.ROTATION_0
            val preview = Preview.Builder().setTargetRotation(rotation).build()
            preview.setSurfaceProvider(view.surfaceProvider)
            val quality = QualitySelector.fromOrderedList(
                listOf(Quality.FHD, Quality.HD, Quality.SD),
                FallbackStrategy.higherQualityOrLowerThan(Quality.SD),
            )
            val video = VideoCapture.withOutput(Recorder.Builder().setQualitySelector(quality).build())
            video.targetRotation = rotation
            val analysis = ImageAnalysis.Builder()
                .setTargetRotation(rotation)
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
            analysis.setAnalyzer(worker, analyzer)
            release = {
                analysis.clearAnalyzer()
                provider.unbind(preview, video, analysis)
            }
            val withAnalysis = try {
                provider.bindToLifecycle(owner, lens, preview, video, analysis)
                true
            } catch (_: IllegalArgumentException) {
                // Some devices cannot supply all three streams at once.
                analysis.clearAnalyzer()
                provider.unbind(preview, video, analysis)
                provider.bindToLifecycle(owner, lens, preview, video)
                false
            }
            ready(video, withAnalysis, preview)
        } catch (_: Exception) {
            failed()
        }
    }, ContextCompat.getMainExecutor(view.context))
    return {
        disposed = true
        release?.invoke()
    }
}

internal class CameraProbe(val clip: Clip) {
    val analysis = LiveAnalysis { sample: CaptureSample ->
        clip.samples.appendText(sample.encode() + "\n")
    }

    fun read(image: ImageProxy) {
        val timestamp = image.imageInfo.timestamp
        analysis.offer(timestamp) {
            val crop = image.cropRect
            Frame(
                sessionId = clip.source.sessionId,
                sourceId = clip.source.sourceId,
                captureMonotonicNs = timestamp,
                mediaPtsUs = null,
                width = image.width,
                height = image.height,
                rotationDegrees = image.imageInfo.rotationDegrees,
                crop = Crop(crop.left, crop.top, crop.right, crop.bottom),
                mirror = false,
                pixelFormat = "YUV_420_888",
            )
        }
    }
}
