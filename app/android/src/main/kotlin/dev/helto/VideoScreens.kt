package dev.helto

import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.helto.core.Stage

@Composable
internal fun VideoLayout(
    panelFraction: Float = .55f,
    media: @Composable BoxScope.() -> Unit,
    controls: @Composable ColumnScope.() -> Unit,
) {
    val content: @Composable (Modifier) -> Unit = { modifier ->
        Box(modifier.background(Color.Black), contentAlignment = Alignment.Center, content = media)
    }
    val panel: @Composable (Modifier) -> Unit = { modifier ->
        Column(
            modifier.verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = controls,
        )
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth > maxHeight) {
            Row {
                content(Modifier.weight(1f).fillMaxHeight())
                panel(Modifier.fillMaxWidth(.40f))
            }
        } else {
            val controlsHeight = maxHeight * panelFraction
            Column {
                content(Modifier.weight(1f).fillMaxWidth())
                panel(Modifier.fillMaxWidth().heightIn(max = controlsHeight))
            }
        }
    }
}

@Composable
internal fun CameraScreen(capture: CaptureController) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val preview = remember {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FIT_CENTER
            keepScreenOn = true
        }
    }
    val tracker = remember(preview) { PreviewTracker() }
    DisposableEffect(owner, preview) {
        val detach = capture.attach(owner, preview, tracker)
        onDispose { detach() }
    }
    val stage = capture.stage
    val canTrack = capture.analysisAvailable && !capture.hot &&
        (stage == Stage.READY || stage == Stage.STARTING || stage == Stage.RECORDING)
    if (canTrack) {
        DisposableEffect(tracker) { onDispose { tracker.clear() } }
    }
    VideoLayout(media = {
        AndroidView(factory = { preview }, modifier = Modifier.fillMaxSize())
        if (canTrack) {
            Canvas(
                Modifier.matchParentSize().testTag("point-preview")
                    .pointerInput(tracker) { detectTapGestures(onTap = tracker::select) },
            ) {
                tracker.marker?.let { point ->
                    val radius = 17.dp.toPx()
                    drawCircle(Color.Black, radius, point, style = Stroke(5.dp.toPx()))
                    drawCircle(Lime, radius, point, style = Stroke(2.dp.toPx()))
                    drawCircle(Color.Black, 4.dp.toPx(), point)
                    drawCircle(Lime, 2.dp.toPx(), point)
                }
            }
        }
        if (stage == Stage.RECORDING) {
            Text(
                "REC   ${DateUtils.formatElapsedTime(capture.elapsedSeconds)}",
                Modifier.align(Alignment.TopStart).padding(16.dp)
                    .background(Color(0xFFAB2037), ButtonShape).padding(horizontal = 14.dp, vertical = 8.dp),
                color = Color.White,
                fontWeight = FontWeight.Bold,
            )
        }
    }) {
        val storage = if (stage == Stage.CONFIGURING) "" else {
            "  ·  ${Formatter.formatShortFileSize(context, capture.availableBytes)} available"
        }
        Text("Rear camera  ·  Silent$storage", style = MaterialTheme.typography.titleMedium)
        if (canTrack) {
            PointControls(tracker) {
                tracker.select(Offset(preview.width / 2f, preview.height / 2f))
            }
        }
        Text(
            when {
                stage == Stage.CONFIGURING -> "Checking camera and storage…"
                capture.hot -> "Device hot. Analysis paused to protect recording."
                !capture.analysisAvailable -> "Analysis unavailable. Recording is independent."
                else -> "Demo analysis  ·  ${capture.sampleCount} samples  ·  Visibility unknown"
            },
            color = Muted,
            style = MaterialTheme.typography.bodyMedium,
        )
        val recording = stage == Stage.RECORDING
        Button(
            onClick = { if (recording) capture.stop(background = false) else capture.start() },
            enabled = stage == Stage.READY || recording,
            modifier = Modifier.fillMaxWidth().heightIn(min = 58.dp).testTag("record"),
            shape = ButtonShape,
            colors = if (recording) ButtonDefaults.buttonColors(
                containerColor = Color(0xFFAB2037), contentColor = Color.White,
            ) else ButtonDefaults.buttonColors(),
        ) {
            Text(when (stage) {
                Stage.READY -> "Start recording"
                Stage.STARTING -> "Starting…"
                Stage.RECORDING -> "Stop and save"
                Stage.FINALIZING -> "Saving original…"
                else -> "Opening camera…"
            })
        }
        if (stage == Stage.READY || stage == Stage.CONFIGURING) {
            TextButton({ capture.stop(background = false) }, Modifier.fillMaxWidth()) { Text("Cancel") }
        }
    }
}

@Composable
private fun PointControls(tracker: PreviewTracker, selectCenter: () -> Unit) {
    val active = tracker.state == PointState.TRACKING || tracker.state == PointState.SELECTING
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            when (tracker.state) {
                PointState.IDLE -> "Tap a detail to track"
                PointState.SELECTING -> "Checking point…"
                PointState.TRACKING -> "Tracking point"
                PointState.LOST -> "Point lost · Tap again"
            },
            modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodyMedium,
            color = if (tracker.state == PointState.TRACKING) Lime else Color.White,
        )
        TextButton(onClick = if (active) tracker::clear else selectCenter) {
            Text(if (active) "Clear point" else "Track center")
        }
    }
}
