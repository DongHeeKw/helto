package dev.helto

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.helto.core.*
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private fun metres(value: Double) = String.format(Locale.getDefault(), "%.1f m", value)

@Composable
internal fun SpacingReplay(
    scan: PlayerScan, floor: Floor, move: SpacingMove, selected: Int, others: List<Vec>, close: () -> Unit,
) {
    val anchor = scan.anchor
    val lead = (anchor.ms - scan.frames.first().ms).toFloat()
    val end = SpacingMove.DURATION_MS.toFloat()
    var cursor by remember { mutableFloatStateOf(end) }
    var playing by remember { mutableStateOf(false) }
    var overhead by remember { mutableStateOf(false) }
    LaunchedEffect(playing) {
        if (playing) {
            if (lead > 0) animate(0f, -lead, animationSpec = tween((lead / 2).toInt(), easing = LinearEasing)) { v, _ ->
                cursor = v
            }
            animate(-lead, end, animationSpec = tween(lead.toInt() + end.toInt(), easing = LinearEasing)) { v, _ ->
                cursor = v
            }
            playing = false
        }
    }
    // Future observations are for comparison only. They never enter the spacing search.
    val trace = remember(scan, selected, floor) {
        scan.frames.filter { it.ms >= anchor.ms }.mapNotNull { frame ->
            val track = frame.tracks.find { it.id == selected } ?: return@mapNotNull null
            floor.project(track.box.foot)?.let { (frame.ms - anchor.ms) to it }
        }
    }
    val branch = cursor >= 0
    val observed = if (branch) trace.filter { it.first <= cursor }.map { it.second } else emptyList()
    val original = scan.frames.minBy { abs(it.ms - anchor.ms - cursor) }
    VideoLayout(panelFraction = .51f, media = {
        if (branch) {
            VirtualCourt(floor, move, others, observed, cursor / end, overhead)
        } else {
            PlayerImage(original, emptyList(), selected, emptySet(), emptyList()) {}
        }
    }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (branch) "SIMULATION" else "ORIGINAL FRAMES", color = if (branch) Lime else Ice,
                fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text(if (branch) "+${time(cursor.toInt())}" else time(original.ms), color = Muted)
        }
        Text("Create space at ${time(anchor.ms)}", style = MaterialTheme.typography.titleLarge)
        Text("Try moving ${metres(move.start.distance(move.end))} along the lime line. " +
            "The nearest gap would grow from ${metres(move.before)} to ${metres(move.after)}.")
        Text(if (trace.size > 1) "Blue dots show estimated foot positions in later frames."
            else "No continuous track for comparison after this moment.", color = Ice,
            style = MaterialTheme.typography.bodySmall)
        Slider(cursor, { playing = false; cursor = it }, valueRange = -lead..end,
            modifier = Modifier.semantics { contentDescription = "Rewind and simulated movement" })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({ playing = !playing }, Modifier.weight(1f)) { Text(if (playing) "Stop" else "Rewind & play") }
            OutlinedButton({ overhead = !overhead }, Modifier.weight(1f)) { Text(if (overhead) "3D view" else "Overhead") }
        }
        Text("Hypothetical drill · ${others.size} other players stay still. Distances depend on the marked area. " +
            "Ball movement, defenders’ reactions and scoring are unknown.", color = Muted,
            style = MaterialTheme.typography.bodySmall)
        TextButton(close, Modifier.fillMaxWidth()) { Text("Back to players") }
    }
}

/** Project the marked rectangle, lines and raised player markers through one camera. */
@Composable
private fun VirtualCourt(
    floor: Floor, move: SpacingMove, others: List<Vec>, observed: List<Vec>, progress: Float, overhead: Boolean,
) {
    val w = floor.width
    val d = floor.depth
    Canvas(Modifier.fillMaxSize().testTag("virtual-court").semantics {
        contentDescription = "Simulated spacing from ${metres(move.before)} to ${metres(move.after)}"
    }) {
        drawRect(Brush.verticalGradient(listOf(Color(0xff121d24), Graphite)))
        val tilt = if (overhead) 0.0 else .85
        val scale = minOf(size.width * .89 / w, size.height * .79 / (d * cos(tilt)))
        fun project(p: Vec, z: Double = 0.0): Offset {
            val depth = p.y - d / 2
            val zoom = scale / (1.0 - (depth * sin(tilt) + z * cos(tilt)) / (2.4 * maxOf(w, d)))
            return Offset((center.x + (p.x - w / 2) * zoom).toFloat(),
                (center.y + (depth * cos(tilt) - z * sin(tilt)) * zoom).toFloat())
        }
        val lines = Color(0xff819b90)
        fun polygon(points: List<Vec>, fill: Color) {
            val path = Path()
            points.map { project(it) }.forEachIndexed { i, p ->
                if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
            }
            path.close()
            drawPath(path, fill)
            drawPath(path, lines, style = Stroke(1.dp.toPx()))
        }
        polygon(listOf(Vec(0.0, 0.0), Vec(w, 0.0), Vec(w, d), Vec(0.0, d)), Color(0xff203c39))
        val grid = lines.copy(alpha = .17f)
        for (x in 1 until w.toInt()) drawLine(grid, project(Vec(x.toDouble(), 0.0)), project(Vec(x.toDouble(), d)))
        for (y in 1 until d.toInt()) drawLine(grid, project(Vec(0.0, y.toDouble())), project(Vec(w, y.toDouble())))
        // Orient the lane along the long axis. The square practice area has no court markings.
        if (w != d) {
            val side = d == 15.0
            for (flip in if (w == 28.0) listOf(false, true) else listOf(false)) {
                fun court(x: Double, y: Double) = if (side) Vec(if (flip) w - y else y, x) else Vec(x, y)
                polygon(listOf(court(5.05, 0.0), court(9.95, 0.0), court(9.95, 5.8), court(5.05, 5.8)),
                    Color(0xff2a4c46))
                fun arc(start: Double, finish: Double, radius: Double, base: Double) {
                    var last: Offset? = null
                    for (i in 0..64) {
                        val a = start + (finish - start) * i / 64
                        val p = project(court(7.5 + radius * cos(a), base + radius * sin(a)))
                        last?.let { drawLine(lines, it, p, 1.dp.toPx()) }
                        last = p
                    }
                }
                arc(0.0, Math.PI * 2, 1.8, 5.8)
                arc(0.0, Math.PI, 6.75, 1.575)
            }
        }
        val start = project(move.start)
        val target = project(move.end)
        drawCircle(Color.White, 6.dp.toPx(), start, style = Stroke(1.5.dp.toPx()))
        drawLine(Lime, start, target, 3.dp.toPx(), StrokeCap.Round)
        drawCircle(Lime, 10.dp.toPx(), target, style = Stroke(1.5.dp.toPx()))
        fun marker(p: Vec, color: Color) {
            val foot = project(p)
            val head = project(p, 1.3)
            val radius = 6.dp.toPx()
            drawCircle(Color.Black.copy(.4f), radius * 1.35f, foot)
            drawLine(color.copy(.65f), foot, head, radius * 1.5f, StrokeCap.Round)
            drawCircle(Graphite, radius + 1.dp.toPx(), head)
            drawCircle(color, radius, head)
        }
        others.sortedBy { it.y }.forEach { marker(it, Color.White) }
        observed.forEach { drawCircle(Ice, 3.dp.toPx(), project(it)) }
        marker(move.at(progress.toDouble()), Lime)
    }
}
