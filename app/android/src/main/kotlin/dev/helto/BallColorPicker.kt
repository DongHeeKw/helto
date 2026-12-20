package dev.helto

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.helto.core.BallColor
import dev.helto.core.Clip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Show the exact decoded image used for sampling. A seek in the player can land
// on a different frame, especially on variable-frame-rate phone footage.
private fun calibrationFrame(clip: Clip, ms: Int): Bitmap? {
    val reader = MediaMetadataRetriever()
    return try {
        reader.setDataSource(clip.video.path)
        val time = ms * 1000L
        val option = MediaMetadataRetriever.OPTION_CLOSEST
        if (Build.VERSION.SDK_INT >= 27) {
            reader.getScaledFrameAtTime(time, option, 960, 960)
        } else {
            val w = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toLongOrNull()
            val h = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toLongOrNull()
            if (w == null || h == null || w * h > 4096L * 2160) null else reader.getFrameAtTime(time, option)
        }
    } finally {
        reader.release()
    }
}

private data class Pick(val x: Float, val y: Float, val color: BallColor?)

private fun Bitmap.pick(x: Float, y: Float): Pick {
    val radius = (minOf(width, height) / 200).coerceIn(1, 5)
    val px = (x * width).toInt()
    val py = (y * height).toInt()
    val left = maxOf(0, px - radius)
    val top = maxOf(0, py - radius)
    val w = minOf(width, px + radius + 1) - left
    val h = minOf(height, py + radius + 1) - top
    val patch = IntArray(w * h)
    getPixels(patch, 0, w, left, top, w, h)
    return Pick(x, y, BallColor.fromPatch(patch))
}

@Composable
internal fun BallColorPicker(
    clip: Clip, ms: Int, dismiss: () -> Unit, accept: (BallColor) -> Unit,
) {
    var frame by remember(clip, ms) { mutableStateOf<Bitmap?>(null) }
    var loaded by remember(clip, ms) { mutableStateOf(false) }
    var selected by remember(clip, ms) { mutableStateOf<Pick?>(null) }
    LaunchedEffect(clip, ms) {
        frame = withContext(Dispatchers.IO) { runCatching { calibrationFrame(clip, ms) }.getOrNull() }
        loaded = true
    }
    Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxWidth(.96f).fillMaxHeight(.9f), shape = ButtonShape) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Sample ball color", style = MaterialTheme.typography.titleLarge)
                Text("Tap the ball away from seams and glare. The color lasts for this review.",
                    style = MaterialTheme.typography.bodySmall)
                Box(Modifier.fillMaxWidth().weight(1f).background(Color.Black), contentAlignment = Alignment.Center) {
                    val bitmap = frame
                    if (bitmap == null) {
                        if (loaded) Text("Couldn’t read this frame. Try another time.", color = Color.White)
                        else CircularProgressIndicator()
                    } else {
                        Image(remember(bitmap) { bitmap.asImageBitmap() }, "Paused frame for ball color selection",
                            contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().pointerInput(bitmap) {
                                detectTapGestures { point ->
                                    val scale = minOf(size.width.toFloat() / bitmap.width, size.height.toFloat() / bitmap.height)
                                    val x = (point.x - size.width / 2f) / (bitmap.width * scale) + .5f
                                    val y = (point.y - size.height / 2f) / (bitmap.height * scale) + .5f
                                    if (x >= 0 && x < 1 && y >= 0 && y < 1) selected = bitmap.pick(x, y)
                                }
                            })
                        selected?.let { mark ->
                            Canvas(Modifier.matchParentSize()) {
                                val scale = minOf(size.width / bitmap.width, size.height / bitmap.height)
                                val center = Offset(size.width / 2 + (mark.x - .5f) * bitmap.width * scale,
                                    size.height / 2 + (mark.y - .5f) * bitmap.height * scale)
                                drawCircle(Color.Black, 16.dp.toPx(), center, style = Stroke(4.dp.toPx()))
                                drawCircle(Color.White, 16.dp.toPx(), center, style = Stroke(2.dp.toPx()))
                            }
                        }
                    }
                }
                val color = selected?.color
                if (selected != null && color == null) {
                    Text("Color is too faint or mixed. Tap a more colorful part of the ball.",
                        style = MaterialTheme.typography.bodySmall)
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (color != null) Box(Modifier.size(28.dp).background(Color(color.rgb or 0xff000000.toInt()), CircleShape))
                    Spacer(Modifier.weight(1f))
                    TextButton(dismiss) { Text("Cancel") }
                    Button({ color?.let(accept) }, enabled = color != null) { Text("Use color") }
                }
            }
        }
    }
}
