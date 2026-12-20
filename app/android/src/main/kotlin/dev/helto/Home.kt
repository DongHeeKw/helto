package dev.helto

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.helto.core.Clip
import dev.helto.core.Origin
import java.text.DateFormat
import java.util.Date

internal val ButtonShape = RoundedCornerShape(16.dp)

@Composable
internal fun Home(
    capture: CaptureController,
    camera: () -> Unit,
    gallery: () -> Unit,
    settings: () -> Unit,
    review: (Clip) -> Unit,
) {
    val allowed = capture.ready && capture.consent
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.helto), contentDescription = null, Modifier.size(36.dp))
                Spacer(Modifier.width(8.dp))
                Text("helto.", fontWeight = FontWeight.Black, letterSpacing = (-1).sp, fontSize = 28.sp)
                Spacer(Modifier.weight(1f))
                Text("On device only", color = Muted, style = MaterialTheme.typography.labelLarge)
            }
        }
        if (capture.clips.isEmpty() && capture.notice == null) {
            item { CourtArt() }
        }
        item {
            Text(
                if (capture.clips.isEmpty()) "Be the protagonist." else "Capture a game",
                fontWeight = FontWeight.ExtraBold,
                fontSize = 32.sp,
                lineHeight = 38.sp,
                letterSpacing = (-1).sp,
            )
            Spacer(Modifier.height(6.dp))
            Text("Record or import a video. Scan the replay for ball arcs, then confirm your shots.", color = Muted)
        }
        capture.notice?.let { message ->
            item {
                Text(message, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = Lime)
                if (capture.denied) TextButton(settings) { Text("Open settings") }
            }
        }
        item {
            Row(
                Modifier.fillMaxWidth().testTag("consent").toggleable(
                    value = capture.consent,
                    role = Role.Checkbox,
                    onValueChange = { capture.consent = it },
                ).heightIn(min = 60.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(capture.consent, onCheckedChange = null)
                Spacer(Modifier.width(14.dp))
                Text("I have permission to use this footage and consent from everyone in it.",
                    style = MaterialTheme.typography.bodyMedium)
            }
        }
        item {
            Button(
                camera, Modifier.fillMaxWidth().heightIn(min = 58.dp).testTag("camera"),
                enabled = allowed, shape = ButtonShape,
                colors = ButtonDefaults.buttonColors(
                    disabledContainerColor = Color(0xFF394032), disabledContentColor = Color(0xFFC0C6B5),
                ),
            ) {
                val color = LocalContentColor.current
                Canvas(Modifier.size(20.dp)) {
                    drawCircle(color, style = Stroke(2.dp.toPx()))
                    drawCircle(color, radius = 4.dp.toPx())
                }
                Spacer(Modifier.width(10.dp))
                Text("Open camera", fontSize = 16.sp)
            }
        }
        item {
            OutlinedButton(
                gallery, Modifier.fillMaxWidth().heightIn(min = 58.dp).testTag("gallery"),
                enabled = allowed, shape = ButtonShape,
                border = BorderStroke(1.dp, Color(0xFF4F555F)),
                colors = ButtonDefaults.outlinedButtonColors(disabledContentColor = Muted),
            ) {
                Text("Import from gallery", fontSize = 16.sp)
            }
        }
        if (capture.clips.isNotEmpty()) {
            item {
                Text("Private videos", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleLarge)
            }
            items(capture.clips, key = { it.source.sourceId }) { clip ->
                Surface(
                    onClick = { review(clip) },
                    shape = ButtonShape,
                    color = Color(0xFF1E222A),
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(clip.label(), fontWeight = FontWeight.Bold)
                            Text(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                                .format(Date(clip.source.createdMs)), color = Muted, fontSize = 13.sp)
                        }
                        Text("Review", color = Lime)
                    }
                }
            }
        }
    }
}

internal fun Clip.label() = when {
    source.interrupted -> "Interrupted recording"
    source.origin == Origin.CAMERA -> "Camera recording"
    else -> "Imported video"
}

@Composable
private fun CourtArt() {
    Canvas(
        Modifier.fillMaxWidth().heightIn(max = 260.dp).aspectRatio(1.45f)
            .clip(RoundedCornerShape(22.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF313B2A), Color(0xFF1B1F25)))),
    ) {
        val w = size.width
        val h = size.height
        val line = Stroke(2.dp.toPx())
        val chalk = Color(0xFF69765C)
        rotate(-23f) {
            val hoop = Offset(w * .15f, h * .56f)
            drawCircle(chalk, h * .68f, hoop, style = line)
            drawRect(chalk, Offset(-w, h * .31f), Size(w * 1.32f, h * .5f), style = line)
            drawCircle(chalk, h * .25f, Offset(w * .32f, hoop.y), style = line)
            drawLine(chalk, Offset(w * .04f, -h), Offset(w * .04f, h * 2), line.width)
            drawCircle(Lime, h * .073f, hoop, style = line)
            drawLine(Lime, Offset(w * .1f, h * .40f), Offset(w * .1f, h * .72f), line.width)
            drawLine(chalk, Offset(w * .82f, -h), Offset(w * .82f, h * 2), line.width)
        }
        val ball = Offset(w * .78f, h * .42f)
        val r = h * .36f
        drawCircle(Color.Black.copy(alpha = .25f), r, ball + Offset(-r * .18f, r * .24f))
        drawCircle(Lime, r, ball)
        rotate(28f, ball) {
            val seam = Stroke(3.dp.toPx())
            drawLine(Graphite, ball - Offset(r, 0f), ball + Offset(r, 0f), seam.width)
            drawLine(Graphite, ball - Offset(0f, r), ball + Offset(0f, r), seam.width)
            for (side in listOf(-1f, 1f)) {
                val x = ball.x + side * r * .72f
                val curve = Path().apply {
                    moveTo(x, ball.y - r * .70f)
                    quadraticTo(ball.x, ball.y, x, ball.y + r * .70f)
                }
                drawPath(curve, Graphite, style = seam)
            }
        }
    }
}
