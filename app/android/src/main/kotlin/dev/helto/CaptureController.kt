package dev.helto

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.StatFs
import androidx.camera.core.ImageAnalysis
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import dev.helto.core.Clip
import dev.helto.core.ClipStore
import dev.helto.core.Origin
import dev.helto.core.Stage
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val STORAGE_RESERVE = 64L * 1024 * 1024

class HeltoApplication : Application() {
    internal val capture by lazy { CaptureController(this) }
}

// The controller outlives an Activity so Finalize and the private file commit can finish
// after onStop. Preview and camera use cases are bound only while the screen is attached.
internal class CaptureController(private val app: Application) {
    private val main = ContextCompat.getMainExecutor(app)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val worker = Executors.newSingleThreadExecutor()
    private val io = worker.asCoroutineDispatcher()
    private val store = ClipStore(app.noBackupFilesDir.resolve("clips"))
    private var video: VideoCapture<Recorder>? = null
    private var recording: Recording? = null
    private var interrupted = false
    @Volatile private var probe: CameraProbe? = null

    var stage by mutableStateOf(Stage.HOME)
        private set
    var consent by mutableStateOf(false)
    var ready by mutableStateOf(false)
        private set
    var clips by mutableStateOf(emptyList<Clip>())
        private set
    var notice by mutableStateOf<String?>(null)
        private set
    var denied by mutableStateOf(false)
        private set
    var elapsedSeconds by mutableLongStateOf(0L)
        private set
    var availableBytes by mutableLongStateOf(0L)
        private set
    var sampleCount by mutableIntStateOf(0)
        private set
    var analysisAvailable by mutableStateOf(false)
        private set
    var hot by mutableStateOf(false)
        private set

    init {
        scope.launch {
            try {
                withContext(io) { store.recover() }
                refresh()
            } catch (_: Exception) {
                notice = "Could not open private storage. Check free space and restart."
            } finally {
                ready = true
            }
        }
    }

    private suspend fun refresh() {
        clips = withContext(io) { store.list() }
    }

    // Count only space available now, without relying on eviction of other apps' caches.
    private fun videoLimit() =
        (StatFs(app.noBackupFilesDir.path).availableBytes - STORAGE_RESERVE).coerceAtLeast(0L)

    fun hasPermission() = ContextCompat.checkSelfPermission(app, Manifest.permission.CAMERA) ==
        PackageManager.PERMISSION_GRANTED

    fun openCamera() {
        if (!ready || stage != Stage.HOME || !consent) return
        stage = stage.requestCamera(consent, hasPermission())
        consent = false
        notice = null
        denied = false
        elapsedSeconds = 0
        sampleCount = 0
        hot = false
    }

    fun permissionResult(granted: Boolean) {
        if (stage != Stage.PERMISSION) return
        stage = stage.permissionResult(granted)
        if (!granted) {
            denied = true
            notice = "Camera access is off. Allow it in settings or import a video."
        }
    }

    fun openGallery() {
        if (!ready || stage != Stage.HOME || !consent) return
        stage = stage.requestGallery(consent)
        consent = false
        notice = null
        denied = false
    }

    fun picked(uri: Uri?) {
        if (stage != Stage.PICKING) return
        if (uri == null) {
            stage = Stage.HOME
            return
        }
        stage = Stage.IMPORTING
        scope.launch {
            try {
                val analyzed = withContext(io) {
                    val clip = store.create(Origin.GALLERY)
                    try {
                        val input = requireNotNull(app.contentResolver.openInputStream(uri))
                        val sampled = input.use { importVideo(it, clip, videoLimit()) }
                        store.publish(clip, sampleCount = if (sampled) 1 else null)
                        sampled
                    } catch (e: Exception) {
                        store.delete(clip)
                        throw e
                    }
                }
                refresh()
                notice = if (analyzed) "Video imported privately." else "Video imported. Analysis unavailable."
            } catch (e: Exception) {
                notice = if (e is LowStorage) "Free up space to import this video."
                else "Could not import this video. Choose a readable video supported by this device."
            } finally {
                stage = Stage.HOME
            }
        }
    }

    private fun analyzer(tracker: PreviewTracker) = ImageAnalysis.Analyzer { image ->
        try {
            tracker.read(image)
            val active = probe ?: return@Analyzer
            val before = active.analysis.published
            active.read(image)
            if (before != active.analysis.published || active.analysis.disabled) {
                val count = active.analysis.published
                val failed = active.analysis.disabled
                main.execute {
                    if (probe === active) {
                        sampleCount = count
                        if (failed) {
                            probe = null
                            analysisAvailable = false
                        }
                    }
                }
            }
        } finally {
            image.close()
        }
    }

    fun attach(owner: LifecycleOwner, preview: PreviewView, tracker: PreviewTracker): () -> Unit {
        val release = bindCamera(owner, preview, worker, analyzer(tracker), ready = { capture, enabled, stream ->
            if (stage == Stage.CONFIGURING) {
                tracker.geometry = { stream.resolutionInfo?.let(preview::geometry) }
                video = capture
                analysisAvailable = enabled
                availableBytes = videoLimit()
                stage = stage.configured()
            }
        }, failed = {
            if (stage == Stage.CONFIGURING) {
                notice = "Rear camera unavailable. Try again or import a video."
                stage = Stage.HOME
            }
        })
        return {
            tracker.clear()
            tracker.geometry = { null }
            release()
            video = null
        }
    }

    fun start() {
        val camera = video ?: return
        if (stage != Stage.READY) return
        stage = Stage.STARTING
        interrupted = false
        scope.launch {
            var pending: Clip? = null
            try {
                val limit = videoLimit()
                if (limit <= 0) throw LowStorage()
                val clip = withContext(io) { store.create(Origin.CAMERA) }
                pending = clip
                if (stage != Stage.STARTING || !hasPermission()) {
                    withContext(io) { store.delete(clip) }
                    stage = Stage.HOME
                    return@launch
                }
                val options = FileOutputOptions.Builder(clip.video).setFileSizeLimit(limit).build()
                val analysis = if (analysisAvailable) CameraProbe(clip) else null
                recording = camera.output.prepareRecording(app, options).start(main) { event ->
                    when (event) {
                        is VideoRecordEvent.Start -> {
                            stage = stage.recordingStarted()
                            if (stage == Stage.RECORDING) probe = analysis
                        }
                        is VideoRecordEvent.Status -> updateStatus(event, analysis, limit)
                        is VideoRecordEvent.Finalize -> finish(clip, analysis, event)
                    }
                }
            } catch (e: Exception) {
                pending?.let { withContext(io) { store.delete(it) } }
                notice = if (e is LowStorage) "Free up space to record." else "Could not start recording."
                stage = Stage.HOME
            }
        }
    }

    private fun updateStatus(event: VideoRecordEvent.Status, analysis: CameraProbe?, limit: Long) {
        if (stage != Stage.RECORDING) return
        val seconds = event.recordingStats.recordedDurationNanos / 1_000_000_000L
        if (seconds == elapsedSeconds) return
        elapsedSeconds = seconds
        availableBytes = (limit - event.recordingStats.numBytesRecorded).coerceAtLeast(0L)
        if (Build.VERSION.SDK_INT >= 29) {
            hot = app.getSystemService(PowerManager::class.java).currentThermalStatus >=
                PowerManager.THERMAL_STATUS_SEVERE
            probe = if (hot || !analysisAvailable) null else analysis
        }
    }

    fun stop(background: Boolean) {
        if (background) consent = false
        val next = stage.interrupt()
        if (next == stage) return
        stage = next
        if (next == Stage.FINALIZING) {
            interrupted = background
            probe = null
            recording?.stop()
        }
    }

    private fun finish(clip: Clip, active: CameraProbe?, event: VideoRecordEvent.Finalize) {
        stage = Stage.FINALIZING
        recording = null
        probe = null
        val partial = interrupted || event.hasError()
        scope.launch {
            try {
                // The same serial executor drains any in-flight sample before publication.
                val saved = withContext(io) {
                    if (clip.video.length() == 0L) {
                        store.delete(clip)
                        false
                    } else {
                        store.publish(clip, partial, active?.analysis?.published, active?.analysis?.skipped)
                        true
                    }
                }
                refresh()
                notice = when {
                    !saved -> "No video was saved. Check camera access and available space."
                    partial -> "Recording interrupted. Check the partial video before use."
                    else -> "Original saved privately."
                }
            } catch (_: Exception) {
                notice = "Could not finish saving. Free up space and restart to recover the original."
            } finally {
                stage = Stage.HOME
            }
        }
    }

    fun delete(clip: Clip) {
        scope.launch {
            val removed = withContext(io) { store.delete(clip) }
            refresh()
            notice = if (removed) "Private copy deleted." else "Could not delete the entire clip."
        }
    }
}
