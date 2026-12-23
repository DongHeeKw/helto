package dev.helto

import android.media.MediaPlayer
import android.widget.VideoView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleStartEffect
import dev.helto.core.*
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun time(ms: Int) = String.format(Locale.ROOT, "%02d:%02d.%03d", ms / 60000, ms / 1000 % 60, ms % 1000)
private val Kind.label get() = when (this) {
    Kind.TWO -> "2 PT"
    Kind.THREE -> "3 PT"
    Kind.FREE_THROW -> "Free throw"
}

@Composable
internal fun ClipScreen(clip: Clip, close: () -> Unit, delete: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var review by remember { mutableStateOf<ShotReview?>(null) }
    var journalError by remember { mutableStateOf(false) }
    var playbackError by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Shot?>(null) }
    var playersAt by remember(clip) { mutableStateOf<Int?>(null) }
    var shooter by remember { mutableStateOf<String?>(null) }
    var newShot by remember { mutableStateOf(false) }
    var writing by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf(false) }
    var position by rememberSaveable { mutableIntStateOf(0) }
    var duration by remember { mutableIntStateOf(0) }
    var playing by remember { mutableStateOf(false) }
    var selectedPeak by remember(clip) { mutableStateOf<ArcHint?>(null) }
    var media by remember { mutableStateOf<MediaPlayer?>(null) }
    val player = remember(clip) {
        VideoView(context).apply {
            setOnPreparedListener {
                media = it
                duration = it.duration.coerceAtLeast(0)
                position = position.coerceIn(0, duration)
                it.seekTo(position.toLong(), MediaPlayer.SEEK_CLOSEST)
            }
            setOnCompletionListener { playing = false; position = duration }
            setOnErrorListener { _, _, _ ->
                playbackError = true
                playing = false
                media = null
                true
            }
            setVideoPath(clip.video.path)
        }
    }
    fun pause() {
        if (player.isPlaying) {
            player.pause()
            position = player.currentPosition.coerceIn(0, duration)
        }
        playing = false
    }
    fun seek(ms: Int, relative: Boolean = false) {
        pause()
        val target = if (relative) position.toLong() + ms else ms.toLong()
        position = target.coerceIn(0L, duration.toLong()).toInt()
        media?.seekTo(position.toLong(), MediaPlayer.SEEK_CLOSEST)
    }
    fun edit(shot: Shot, track: String? = null) {
        shooter = track
        editing = shot
        saveError = false
        newShot = false
    }
    fun reviewAt(ms: Int, track: String? = null) {
        val existing = review?.active?.find { it.positionMs == ms }
        edit(existing ?: Shot.add(ms, Kind.TWO, false), track)
        newShot = existing == null
    }
    fun save(shot: Shot) {
        if (writing) return
        writing = true
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { ShotReview.save(clip, shot) } }
            writing = false
            result.onSuccess { review = it; editing = null }.onFailure { saveError = true }
        }
    }
    LifecycleStartEffect(player) {
        onStopOrDispose { pause(); media = null; playersAt = null }
    }
    DisposableEffect(player) { onDispose { player.stopPlayback() } }
    LaunchedEffect(clip) {
        val result = withContext(Dispatchers.IO) { runCatching { ShotReview.read(clip) } }
        review = result.getOrNull()
        journalError = result.isFailure
    }
    LaunchedEffect(playing) {
        while (playing) {
            position = player.currentPosition.coerceIn(0, duration)
            delay(100)
        }
    }
    val ready = media != null && duration > 0 && !playbackError
    VideoLayout(panelFraction = .62f, media = {
        if (playbackError) Text("This video cannot be played.", color = Muted)
        else AndroidView(factory = { player }, modifier = Modifier.fillMaxSize())
        val peak = selectedPeak?.takeIf { ready && !playing && it.positionMs == position }
        peak?.let { ArcOverlay(it, position, playing) }
        Text(if (peak == null) "ORIGINAL" else "PEAK REVIEW", Modifier.align(Alignment.TopEnd).padding(12.dp)
            .background(Color.Black.copy(.75f), ButtonShape).padding(horizontal = 12.dp, vertical = 5.dp),
            fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Lime)
    }) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(close) { Text("Back") }
            Spacer(Modifier.weight(1f))
            Text(time(position) + " / " + time(duration), color = Muted, fontSize = 13.sp)
            Spacer(Modifier.weight(1f))
            TextButton({ pause(); confirmDelete = true }) {
                Text("Delete video", color = MaterialTheme.colorScheme.error)
            }
        }
        Column {
            Slider(
                value = position.toFloat(),
                onValueChange = { pause(); position = it.toInt() },
                onValueChangeFinished = { seek(position) },
                valueRange = 0f..duration.coerceAtLeast(1).toFloat(),
                enabled = ready,
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Replay position" },
            )
            ReplaySteps(ready && (playing || position > 0), ready && position < duration) { delta ->
                seek(delta, relative = true)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton({
                if (playing) pause() else {
                    if (position == duration) seek(0)
                    player.start()
                    playing = true
                }
            }, Modifier.weight(1f).heightIn(min = 52.dp), enabled = ready, shape = ButtonShape) {
                Text(if (playing) "Pause" else "Play original")
            }
            Button({
                pause()
                reviewAt(position)
            }, Modifier.weight(1f).heightIn(min = 52.dp).testTag("log-shot"),
                enabled = ready && review != null, shape = ButtonShape) {
                Text(if (review?.active?.any { it.positionMs == position } == true) "Edit shot" else "+ Log shot")
            }
        }
        FilledTonalButton({
            pause()
            selectedPeak = null
            if (position < duration) playersAt = position
        }, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = ready && position < duration, shape = ButtonShape) {
            Text("Players & rewind")
        }
        ArcPanel(clip, position, duration, ready, ::pause, { selectedPeak = null; seek(it) }) { peak ->
            selectedPeak = peak
            if (peak != null) seek(peak.positionMs)
        }
        if (journalError) {
            Text("Couldn’t read shot history. Changes are disabled to protect the saved file.",
                color = MaterialTheme.colorScheme.error)
        }
        review?.let { journal ->
            Summary(journal)
            if (journal.players.isNotEmpty()) PlayerTable(journal)
            for (shot in journal.active) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton({ seek(shot.positionMs) }, enabled = ready) { Text(time(shot.positionMs)) }
                    val label = shot.playerNumber?.let { "P$it  ·  " }.orEmpty() + shot.kind.label
                    Text(label + if (shot.made) "  ·  Made" else "  ·  Missed", Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium)
                    TextButton({ seek(shot.positionMs); edit(shot) }, enabled = ready) { Text("Edit") }
                }
            }
        }
        val sampleInfo = when (val count = clip.source.sampleCount) {
            null -> "Analysis unavailable"
            1 -> "1 frame sampled"
            else -> "$count frames sampled"
        }
        Text(clip.label() + "  ·  " + sampleInfo, color = Muted, fontSize = 13.sp)
    }
    playersAt?.let { at ->
        PlayerReplay(clip, at, duration, review != null, dismiss = { playersAt = null }) { track ->
            playersAt = null
            reviewAt(at, track)
        }
    }
    editing?.let { shot ->
        ShotEditor(shot, newShot, shooter, writing, saveError, { editing = null }, ::save)
    }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("Delete private video?") },
        text = { Text("This removes this app’s copy, its shot history and its analysis from this device.") },
        confirmButton = { TextButton(delete) { Text("Delete") } },
        dismissButton = { TextButton({ confirmDelete = false }) { Text("Keep") } },
    )
}

@Composable
private fun PlayerTable(review: ShotReview) {
    Column(Modifier.fillMaxWidth().background(Color(0xff1d222b), ButtonShape).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Private shooting ranks", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
        val assigned = review.players.sumOf { it.stats.reviewedAttempts }
        Text("$assigned of ${review.active.size} shots assigned · This video only", color = Muted)
        Text("Provisional eFG% order. At least two players need 5 field goal attempts each. Defense and passing are unmeasured.",
            color = Muted, style = MaterialTheme.typography.bodySmall)
        fun percent(metric: Efficiency) = metric.percent?.let { String.format(Locale.getDefault(), "%.1f%%", it) } ?: "—"
        for (player in review.players) {
            HorizontalDivider()
            val stats = player.stats
            val fg = stats.fieldGoals
            val rank = player.rank?.let { "#$it" } ?: "—"
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("$rank   P${player.number}", Modifier.weight(1f), fontWeight = FontWeight.Bold)
                Text("eFG  ${percent(stats.effectiveFieldGoal)}", color = Lime, fontWeight = FontWeight.Bold)
            }
            Text("${stats.points} PTS   ·   FG ${fg.makes}/${fg.attempts}   ·   TS ${percent(stats.trueShooting)}",
                style = MaterialTheme.typography.bodyMedium)
            player.reason?.let { Text(it, color = Muted, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
private fun ReplaySteps(canRewind: Boolean, canAdvance: Boolean, step: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth()) {
        for (delta in listOf(-5000, -100, 100, 5000)) {
            val back = delta < 0
            val distance = kotlin.math.abs(delta)
            val seconds = if (distance == 100) "0.1" else "5"
            val action = if (back) "Back" else "Forward"
            val tag = if (back) "rewind" else "advance"
            TextButton(
                onClick = { step(delta) },
                enabled = if (back) canRewind else canAdvance,
                modifier = Modifier.weight(1f).testTag("$tag-$distance")
                    .semantics { contentDescription = "$action $seconds seconds" },
            ) {
                Text((if (back) "−" else "+") + "$seconds s")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Summary(review: ShotReview) {
    Column(
        Modifier.fillMaxWidth().background(Color(0xff1d222b), ButtonShape).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Shot review", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp)
        if (review.active.isEmpty()) {
            Text("Pause at a shot and log the result. Stats appear after you confirm the first attempt.", color = Muted)
        } else {
            val stats = review.stats
            val count = stats.reviewedAttempts
            var expanded by rememberSaveable { mutableStateOf(false) }
            Text(
                if (count == 1) "1 confirmed shot in this video" else "$count confirmed shots in this video",
                color = Muted, style = MaterialTheme.typography.bodySmall,
            )
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column {
                    Text("PTS", color = Muted, fontSize = 12.sp)
                    Text(stats.points.toString(), color = Lime, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                }
                Accuracy("FG", stats.fieldGoals)
                Accuracy("3PT", stats.threes)
                Accuracy("FT", stats.freeThrows)
            }
            TextButton(onClick = { expanded = !expanded }, modifier = Modifier.fillMaxWidth()) {
                Text(if (expanded) "Hide efficiency" else "Show efficiency")
            }
            if (expanded) {
                HorizontalDivider()
                EfficiencyRow(
                    "Effective FG", "effective-fg", stats.effectiveFieldGoal,
                    "A made three counts as 1.5 field goals. Free throws are excluded.",
                )
                EfficiencyRow(
                    "True shooting", "true-shooting", stats.trueShooting,
                    "Estimated from points and attempts. Each free throw counts as 0.44 attempts.",
                )
            }
        }
    }
}

@Composable
private fun EfficiencyRow(label: String, tag: String, metric: Efficiency, explanation: String) {
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), fontWeight = FontWeight.Medium)
            Text(
                metric.percent?.let { String.format(Locale.getDefault(), "%.1f%%", it) } ?: "—",
                modifier = Modifier.testTag(tag), color = Lime, fontWeight = FontWeight.Bold,
            )
        }
        Text(metric.reason ?: explanation, color = Muted, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun Accuracy(name: String, shooting: Shooting) {
    Column {
        Text(name, color = Muted, fontSize = 12.sp)
        Text(shooting.percent?.let { String.format(Locale.getDefault(), "%.0f%%", it) } ?: "—",
            fontWeight = FontWeight.Bold, fontSize = 19.sp)
        Text(if (shooting.reason == null) "${shooting.makes}/${shooting.attempts}" else "No data",
            color = Muted, fontSize = 12.sp)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShotEditor(
    shot: Shot, fresh: Boolean, track: String?, writing: Boolean, failed: Boolean, dismiss: () -> Unit, save: (Shot) -> Unit,
) {
    var kind by remember { mutableStateOf(if (fresh) null else shot.kind) }
    var made by remember { mutableStateOf(if (fresh) null else shot.made) }
    var removing by remember { mutableStateOf(false) }
    var number by remember { mutableStateOf(shot.playerNumber?.toString().orEmpty()) }
    val valid = number.toIntOrNull() in 1..99 || (number.isEmpty() && track == null)
    AlertDialog(
        onDismissRequest = { if (!writing) dismiss() },
        title = { Text(if (removing) "Remove shot?" else "Shot at " + time(shot.positionMs)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (removing) Text("The original video stays intact. Reviewed stats will be recalculated.") else {
                    Text("Attempt")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Kind.entries.forEach { value ->
                            FilterChip(kind == value, { kind = value }, { Text(value.label) })
                        }
                    }
                    Text("Result")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (result in listOf(true, false)) {
                            FilterChip(made == result, { made = result }, { Text(if (result) "Made" else "Missed") })
                        }
                    }
                    OutlinedTextField(
                        value = number,
                        onValueChange = { if (it.length <= 2 && it.all { c -> c in '0'..'9' }) number = it },
                        modifier = Modifier.fillMaxWidth().testTag("player-number"),
                        label = { Text(if (track == null) "Player 1–99 (optional)" else "Player 1–99 for $track") },
                        supportingText = { Text("Use the same private number for this player throughout this video.") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        isError = number.isNotEmpty() && !valid,
                        singleLine = true,
                    )
                    if (!fresh) TextButton({ removing = true }) {
                        Text("Remove shot", color = MaterialTheme.colorScheme.error)
                    }
                }
                if (failed) Text("Couldn’t save. Reopen this video and check the shot history.", color = Lime)
            }
        },
        confirmButton = {
            Button(onClick = {
                save(when {
                    removing -> shot.retract()
                    fresh -> shot.copy(kind = requireNotNull(kind), made = requireNotNull(made), playerNumber = number.toIntOrNull())
                    else -> shot.correct(requireNotNull(kind), requireNotNull(made), number.toIntOrNull())
                })
            }, enabled = !writing && kind != null && made != null && (valid || removing)) {
                Text(when { removing -> "Remove"; fresh -> "Confirm shot"; else -> "Save correction" })
            }
        },
        dismissButton = { TextButton(dismiss, enabled = !writing) { Text("Cancel") } },
    )
}
