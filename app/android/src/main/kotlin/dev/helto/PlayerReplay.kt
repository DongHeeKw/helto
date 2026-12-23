package dev.helto

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.helto.core.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

internal val Ice = Color(0xff75d7fa)
private fun tag(id: Int) = if (id < 0) "M${-id}" else "T$id"

@Composable
internal fun PlayerReplay(
    clip: Clip, at: Int, duration: Int, canReview: Boolean, dismiss: () -> Unit, review: (String) -> Unit,
) {
    val context = LocalContext.current
    var result by remember { mutableStateOf<PlayerScan?>(null) }
    var progress by remember { mutableFloatStateOf(0f) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(clip, at) {
        try {
            result = scanPlayers(context, clip.video, at, duration) { progress = it }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            failed = true
        } catch (_: LinkageError) {
            failed = true
        }
    }
    Dialog(dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize().safeDrawingPadding(), color = Graphite) {
            val scan = result
            if (scan != null) PlayerWorkspace(scan, canReview, dismiss, review)
            else Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)) {
                Text("Players  /  ${time(at)}", style = MaterialTheme.typography.titleLarge)
                if (failed) Text("Couldn’t analyze this moment. Choose a nearby frame or log the shot manually.")
                else {
                    LinearProgressIndicator({ progress }, Modifier.fillMaxWidth())
                    Text("Looking for people on this device…", color = Muted)
                }
                OutlinedButton(dismiss) { Text(if (failed) "Close" else "Cancel") }
            }
        }
    }
}

private enum class Area(val label: String, val width: Double, val depth: Double) {
    HALF("15 × 14 m", 15.0, 14.0),
    SIDE("14 × 15 m", 14.0, 15.0),
    FULL("28 × 15 m", 28.0, 15.0),
    DRILL("6 × 6 m", 6.0, 6.0),
}

@Composable
private fun PlayerWorkspace(scan: PlayerScan, canReview: Boolean, dismiss: () -> Unit, review: (String) -> Unit) {
    val anchor = scan.anchor
    val home = remember(scan) { scan.frames.indexOf(anchor) }
    var frame by remember { mutableIntStateOf(home) }
    var rewinding by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Int?>(null) }
    var manual by remember { mutableStateOf(emptyList<Vec>()) }
    var excluded by remember { mutableStateOf(emptySet<Int>()) }
    var calibrating by remember { mutableStateOf(false) }
    var corners by remember { mutableStateOf(emptyList<Vec>()) }
    var area by remember { mutableStateOf(Area.HALF) }
    var simulating by remember { mutableStateOf(false) }
    val feet = anchor.tracks.associate { it.id to it.box.foot } + manual.mapIndexed { i, p -> -(i + 1) to p }
    val focus = selected
    val floor = Floor.from(corners, area.width, area.depth)
    val participants = feet.filterKeys { it !in excluded }
    val projected = participants.mapNotNull { (id, point) -> floor?.project(point)?.let { id to it } }.toMap()
    val me = projected[focus]
    val others = projected.filterKeys { it != focus }.values.toList()
    val move = if (me != null && floor != null) floor.spacing(me, others) else null
    if (simulating && move != null && focus != null && floor != null) {
        SpacingReplay(scan, floor, move, focus, others) {
            simulating = false
            calibrating = false
        }
        return
    }
    LaunchedEffect(rewinding) {
        if (rewinding) {
            for (i in home downTo 0) {
                frame = i
                delay(100)
            }
            for (i in 1..home) {
                delay((scan.frames[i].ms - scan.frames[i - 1].ms).toLong().coerceAtMost(400))
                frame = i
            }
            rewinding = false
        }
    }
    val current = scan.frames[frame]
    val atAnchor = frame == home && !rewinding
    VideoLayout(panelFraction = .55f, media = {
        PlayerImage(current, if (atAnchor) manual else emptyList(), focus, excluded, corners.takeIf { calibrating }.orEmpty()) { p ->
            if (!atAnchor) return@PlayerImage
            if (calibrating) {
                if (corners.size < 4) corners = corners + p
            } else {
                val hit = anchor.tracks.filter { (_, b) -> p.x in b.left..b.right && p.y in b.top..b.bottom }
                    .minByOrNull { it.box.foot.distance(p) }?.id
                    ?: feet.keys.firstOrNull { feet.getValue(it).distance(p) < .035 }
                if (hit == null && manual.size < 12) {
                    manual = manual + p
                    selected = -manual.size
                } else if (hit != null && hit !in excluded) selected = hit
            }
        }
    }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (calibrating) "Mark the floor" else "Players", style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f))
            Text(time(current.ms), color = Ice)
            TextButton(dismiss) { Text("Close") }
        }
        if (calibrating) {
            Text("Fixed view only. Choose the real width × depth and tap the four floor corners clockwise.",
                color = Muted, style = MaterialTheme.typography.bodyMedium)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Area.entries.forEach { option ->
                    FilterChip(area == option, { area = option }, { Text(option.label) })
                }
            }
            val instruction = when {
                corners.size < 4 -> "Tap " + listOf("far left", "far right", "near right", "near left")[corners.size] + "  ·  ${corners.size + 1}/4"
                floor == null -> "Invalid corners. Mark a larger rectangle in order."
                me == null -> "Selected player is outside the area."
                others.isEmpty() -> "Include another player inside the area."
                move == null -> "No clear spacing move. Check the feet, boundaries and distances."
                else -> "${projected.size} of ${participants.size} marks inside · Check positions before playing."
            }
            Text(instruction, color = Lime)
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton({ calibrating = false }) { Text("Back") }
                TextButton({ corners = corners.dropLast(1) }, enabled = corners.isNotEmpty()) { Text("Undo") }
                Spacer(Modifier.weight(1f))
                Button({ simulating = true }, enabled = move != null) { Text("Simulate") }
            }
        } else {
            Text("Estimated tracks · ${scan.frames.size}/${scan.requested} frames · ${current.tracks.size} people detected",
                color = Muted, style = MaterialTheme.typography.bodySmall)
            if (scan.frames.size > 1) {
                Slider(frame.toFloat(), { rewinding = false; frame = it.toInt() },
                    valueRange = 0f..scan.frames.lastIndex.toFloat(), steps = scan.frames.size - 2,
                    modifier = Modifier.semantics { contentDescription = "Sampled frames" })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton({ rewinding = !rewinding }, enabled = home > 0) {
                    Text(if (rewinding) "Stop" else "Rewind 2 s")
                }
                Spacer(Modifier.weight(1f))
                TextButton({ rewinding = false; frame = home }) { Text("Return to ${time(anchor.slot)}") }
            }
            if (atAnchor) {
                Text("Tap a person or mark missing feet. Select the player to review. Exclude spectators and cut-off feet.",
                    color = Muted, style = MaterialTheme.typography.bodyMedium)
                if (feet.isNotEmpty()) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (id in feet.keys) {
                            FilterChip(focus == id, { selected = id; excluded = excluded - id },
                                { Text(tag(id) + if (id in excluded) " · out" else "") })
                        }
                    }
                }
                if (focus != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton({ review(tag(focus)) }, Modifier.weight(1f), enabled = canReview) { Text("Review shot") }
                        Button({ calibrating = true }, Modifier.weight(1f), enabled = participants.size >= 2) { Text("3D spacing") }
                    }
                    TextButton({ excluded = excluded + focus; selected = null }) { Text("Exclude ${tag(focus)}") }
                    if (participants.size < 2) Text("Spacing needs two visible players.", color = Muted)
                }
                if (manual.isNotEmpty()) TextButton({
                    if (selected == -manual.size) selected = null
                    excluded = excluded - (-manual.size)
                    manual = manual.dropLast(1)
                }) { Text("Undo last mark") }
                Text("T = temporary track  ·  M = manual mark. Numbers reset with each scan.", color = Muted,
                    style = MaterialTheme.typography.bodySmall)
            } else Text("Return to the requested moment to select a player.", color = Muted)
        }
    }
}

@Composable
internal fun PlayerImage(
    frame: PlayerFrame, manual: List<Vec>, selected: Int?, excluded: Set<Int>, corners: List<Vec>, tap: (Vec) -> Unit,
) {
    val photo = frame.image
    val onTap by rememberUpdatedState(tap)
    Box(Modifier.aspectRatio(photo.width.toFloat() / photo.height).testTag("player-frame")
        .pointerInput(photo) {
            detectTapGestures { onTap(Vec(it.x.toDouble() / size.width, it.y.toDouble() / size.height)) }
        }) {
        Image(photo.asImageBitmap(), "Sampled original at ${time(frame.ms)}", Modifier.fillMaxSize())
        Canvas(Modifier.matchParentSize()) {
            fun point(p: Vec) = Offset(size.width * p.x.toFloat(), size.height * p.y.toFloat())
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.BLACK
                textSize = 11.dp.toPx()
                textAlign = android.graphics.Paint.Align.CENTER
                isFakeBoldText = true
            }
            fun marker(id: Int, p: Vec) {
                if (id in excluded) return
                val at = point(p)
                val color = if (selected == id) Lime else Ice
                drawCircle(Color.Black, 5.dp.toPx(), at)
                drawCircle(color, 3.dp.toPx(), at)
                val radius = 13.dp.toPx()
                val label = Offset(at.x.coerceIn(radius, maxOf(radius, size.width - radius)),
                    (at.y - radius * 1.6f).coerceAtLeast(radius))
                drawCircle(color, radius, label)
                drawContext.canvas.nativeCanvas.drawText(tag(id), label.x, label.y + paint.textSize * .35f, paint)
            }
            frame.tracks.forEach { (id, box) ->
                if (id !in excluded) {
                    val origin = point(Vec(box.left, box.top))
                    val end = point(Vec(box.right, box.bottom))
                    drawRect(if (selected == id) Lime else Ice, origin, Size(end.x - origin.x, end.y - origin.y),
                        style = Stroke(2.dp.toPx()))
                    marker(id, box.foot)
                }
            }
            manual.forEachIndexed { i, p -> marker(-(i + 1), p) }
            corners.forEachIndexed { i, p ->
                if (i > 0 || corners.size == 4) drawLine(Color.White, point(corners[(i + 3) % 4]), point(p), 2.dp.toPx())
                drawCircle(Lime, 5.dp.toPx(), point(p))
            }
        }
    }
}
