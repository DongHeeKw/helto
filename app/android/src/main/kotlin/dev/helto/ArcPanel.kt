package dev.helto

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleStartEffect
import dev.helto.core.ArcHint
import dev.helto.core.Clip
import dev.helto.core.RimScan
import dev.helto.core.BallColor
import java.util.Locale
import kotlinx.coroutines.*

private const val INTERVAL = 10_000
private val Orange = Color(0xffffac73)

private fun shortTime(ms: Int) = String.format(Locale.ROOT, "%02d:%02d.%d", ms / 60000, ms / 1000 % 60, ms / 100 % 10)

@Composable
internal fun ArcPanel(
    clip: Clip, position: Int, duration: Int, ready: Boolean, pause: () -> Unit, seekReview: (Int) -> Unit, select: (ArcHint?) -> Unit,
) {
    if (duration < 1000) return
    val scope = rememberCoroutineScope()
    var job by remember(clip) { mutableStateOf<Job?>(null) }
    var progress by remember { mutableFloatStateOf(0f) }
    var hints by remember(clip) { mutableStateOf<List<ArcHint>?>(null) }
    var rim by remember(clip) { mutableStateOf<RimTarget?>(null) }
    var markedAt by remember(clip) { mutableIntStateOf(0) }
    var marking by remember(clip) { mutableStateOf(false) }
    var rimScan by remember(clip) { mutableStateOf<RimScan?>(null) }
    var failed by remember { mutableStateOf(false) }
    var color by remember(clip) { mutableStateOf(BallColor.Orange) }
    var sampleTime by remember(clip) { mutableStateOf<Int?>(null) }
    fun changeColor(next: BallColor) {
        select(null)
        hints = null
        rimScan = null
        rim = null
        failed = false
        sampleTime = null
        color = next
    }
    sampleTime?.let { time ->
        BallColorPicker(clip, time, { sampleTime = null }, ::changeColor, if (!marking) null else { target ->
            changeColor(color)
            rim = target
            markedAt = time
        })
    }
    var scanStart by remember { mutableIntStateOf(0) }
    val nextStart = if (rim != null) markedAt else (position - INTERVAL / 2).coerceIn(0, maxOf(0, duration - INTERVAL))
    val start = if (job != null || hints != null || rimScan != null || failed) scanStart else nextStart
    val end = start + minOf(INTERVAL, duration - start)
    LifecycleStartEffect(clip) { onStopOrDispose { job?.cancel() } }
    Column(Modifier.fillMaxWidth().background(Color(0xff25242a), ButtonShape).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Canvas(Modifier.size(28.dp)) {
                drawPath(Path().apply {
                    moveTo(0f, size.height * .83f)
                    quadraticTo(size.width * .47f, -size.height * .38f, size.width, size.height * .78f)
                }, Orange, style = Stroke(2.dp.toPx()))
                drawCircle(Orange, 4.dp.toPx(), Offset(size.width * .55f, size.height * .23f))
            }
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                Text(if (rim == null) "Ball arcs" else "Rim motion", fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                Text(shortTime(start) + " – " + shortTime(end), color = Muted, fontSize = 12.sp)
            }
            FilledTonalButton(onClick = {
                if (job != null) {
                    job?.cancel()
                } else if (hints != null || rimScan != null || failed) {
                    select(null)
                    hints = null
                    rimScan = null
                    failed = false
                } else {
                    pause()
                    scanStart = nextStart
                    progress = 0f
                    job = scope.launch {
                        try {
                            val target = rim
                            if (target == null) hints = scanArcs(clip.video, nextStart, end, color) { progress = it }
                            else rimScan = scanRim(clip.video, nextStart, end, target) { progress = it }
                        } catch (cancel: CancellationException) {
                            throw cancel
                        } catch (_: Exception) {
                            failed = true
                        } finally {
                            job = null
                        }
                    }
                }
            }, modifier = Modifier.testTag("arc-scan"),
                enabled = job != null || (ready && (rim == null || end - start > 300 || failed || rimScan != null)),
                colors = ButtonDefaults.filledTonalButtonColors(containerColor = Color(0xff473427), contentColor = Orange)) {
                Text(when {
                    job != null -> "Stop"
                    hints != null || rimScan != null || failed -> "Clear"
                    else -> "Scan"
                })
            }
        }
        if (job != null) LinearProgressIndicator(progress = { progress }, color = Orange, modifier = Modifier.fillMaxWidth())
        val items = hints
        val result = rimScan
        val crossings = result?.positions
        Text(when {
            failed -> "This segment couldn’t be read. You can still review it manually."
            job != null && rim != null -> "Looking for downward motion at the rim…"
            job != null -> "Following possible ball paths on this device…"
            result?.viewChangeMs != null -> "The view changed. Check the new angle and mark the rim again before scanning it."
            rim != null && end - start <= 300 -> "Move the rim mark to an earlier frame with the hoop clear."
            result != null && result.totalWindows == 0 -> "This segment is too short. Choose a longer one."
            result != null && result.usableWindows == 0 -> "No continuous frames. Tap the range to check the original."
            crossings?.isEmpty() == true && result.usableWindows < result.totalWindows ->
                "No clear crossing in the readable parts. Review the gaps manually."
            crossings?.isEmpty() == true -> "No clear crossing. Check the rim mark and start with the hoop clear."
            result != null -> "Tap a time to review downward motion. Check the result yourself."
            rim != null -> "Scan forward from the marked frame. Players or the net can trigger motion."
            items == null && color === BallColor.Orange -> "Scan for an orange ball, or pause on the ball to sample its color."
            items == null -> "Scan with the sampled color. Only confirmed shots count."
            items.isEmpty() -> "No clear arcs. For a fixed camera, mark the rim to find downward motion."
            else -> "Tap a time to inspect the estimated path. Only confirmed shots count."
        }, color = Muted, style = MaterialTheme.typography.bodySmall)
        if (result != null && result.totalWindows > 0) {
            Text("Continuous four-frame windows  ${result.usableWindows} / ${result.totalWindows}",
                color = if (result.usableWindows < result.totalWindows) Orange else Muted,
                style = MaterialTheme.typography.labelMedium)
        }
        if (job == null) {
            Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                if (rim == null) TextButton({ pause(); marking = false; sampleTime = position }, enabled = ready) {
                    Canvas(Modifier.size(18.dp)) {
                        drawCircle(Color(color.rgb or 0xff000000.toInt()))
                        drawCircle(Color.White.copy(alpha = .5f), style = Stroke(1.dp.toPx()))
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(if (color === BallColor.Orange) "Sample ball color" else "Resample")
                }
                TextButton({ pause(); marking = true; sampleTime = position }, enabled = ready) {
                    Text(if (rim == null) "Mark rim" else "Move rim")
                }
                if (rim != null) TextButton({ changeColor(color) }) { Text("Ball arcs") }
                else if (color !== BallColor.Orange) TextButton({ changeColor(BallColor.Orange) }) { Text("Reset") }
            }
        }
        if (!crossings.isNullOrEmpty()) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (ms in crossings.orEmpty()) FilterChip(selected = position == ms,
                    onClick = { seekReview(ms) }, enabled = ready, label = { Text("Motion · " + shortTime(ms)) })
            }
        }
        result?.viewChangeMs?.let { ms ->
            FilterChip(selected = position == ms, onClick = { seekReview(ms) }, enabled = ready,
                modifier = Modifier.testTag("rim-view-change"),
                label = { Text("View changed · " + shortTime(ms)) })
        }
        if (result != null && result.reviewRanges.isNotEmpty()) {
            Text("Check interrupted sections", style = MaterialTheme.typography.labelMedium)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (range in result.reviewRanges) {
                    FilterChip(
                        selected = position in range,
                        onClick = { seekReview(range.first) },
                        enabled = ready,
                        modifier = Modifier.testTag("rim-gap-" + range.first),
                        label = { Text(shortTime(range.first) + " – " + shortTime(range.last)) },
                    )
                }
            }
        }
        if (!items.isNullOrEmpty()) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (hint in items) {
                    FilterChip(selected = position == hint.positionMs,
                        onClick = { select(hint) }, enabled = ready,
                        label = { Text(shortTime(hint.positionMs)) },
                        shape = RoundedCornerShape(12.dp),
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Orange, selectedLabelColor = Graphite))
                }
            }
        }
    }
}

@Composable
internal fun BoxScope.ArcOverlay(hint: ArcHint, position: Int, playing: Boolean) {
    if (playing || position != hint.positionMs) return
    var visible by remember { mutableStateOf(true) }
    if (visible) Canvas(Modifier.matchParentSize().testTag("estimated-path")) {
        val points = hint.projectedPath(size.width.toInt(), size.height.toInt(), position, playing)
            .map { Offset(it.x.toFloat(), it.y.toFloat()) }
        if (points.size != 5) return@Canvas
        val line = Path().apply {
            moveTo(points.first().x, points.first().y)
            points.drop(1).forEach { lineTo(it.x, it.y) }
        }
        drawPath(line, Color.Black.copy(.52f), style = Stroke(4.dp.toPx()))
        drawPath(line, Orange, style = Stroke(2.dp.toPx()))
        points.forEachIndexed { index, point ->
            val r = if (index == 2) 15.dp.toPx() else 4.dp.toPx()
            drawCircle(Color.Black.copy(.65f), r, point, style = Stroke(4.dp.toPx()))
            drawCircle(if (index == 2) Lime else Color.White, r, point, style = Stroke(2.dp.toPx()))
        }
    }
    TextButton(
        onClick = { visible = !visible },
        modifier = Modifier.align(Alignment.BottomStart).padding(10.dp).testTag("path-toggle"),
        colors = ButtonDefaults.textButtonColors(containerColor = Color.Black.copy(.82f), contentColor = Orange),
    ) {
        Text(if (visible) "Hide estimated path" else "Show estimated path")
    }
}
