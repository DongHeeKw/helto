package dev.helto

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import dev.helto.core.Stage

internal val Graphite = Color(0xFF111318)
internal val Lime = Color(0xFFD0F65C)
internal val Muted = Color(0xFFAEB5C0)

class MainActivity : ComponentActivity() {
    private val capture get() = (application as HeltoApplication).capture

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bars = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Lime,
                    onPrimary = Graphite,
                    background = Graphite,
                    surface = Graphite,
                    onSurface = Color.White,
                    onSurfaceVariant = Muted,
                ),
            ) {
                Surface(Modifier.fillMaxSize()) {
                    Box(Modifier.safeDrawingPadding()) { Helto(capture) }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (!capture.hasPermission()) capture.stop(background = true)
    }

    override fun onStop() {
        capture.stop(background = true)
        super.onStop()
    }
}

@Composable
private fun Helto(capture: CaptureController) {
    val context = LocalContext.current
    val permission = rememberLauncherForActivityResult(RequestPermission(), capture::permissionResult)
    val picker = rememberLauncherForActivityResult(PickVisualMedia(), capture::picked)
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val clip = capture.clips.find { it.source.sourceId == selected }
    BackHandler(enabled = clip != null || capture.stage != Stage.HOME) {
        if (clip != null) selected = null else capture.stop(background = false)
    }
    when {
        clip != null -> ClipScreen(clip, close = { selected = null }, delete = {
            selected = null
            capture.delete(clip)
        })
        capture.stage == Stage.HOME -> Home(
            capture,
            camera = {
                capture.openCamera()
                if (capture.stage == Stage.PERMISSION) permission.launch(Manifest.permission.CAMERA)
            },
            gallery = {
                capture.openGallery()
                if (capture.stage == Stage.PICKING) {
                    picker.launch(PickVisualMediaRequest(PickVisualMedia.VideoOnly))
                }
            },
            settings = {
                val uri = Uri.fromParts("package", context.packageName, null)
                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, uri))
            },
            review = { selected = it.source.sourceId },
        )
        capture.stage in setOf(Stage.PICKING, Stage.PERMISSION, Stage.IMPORTING) -> {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(if (capture.stage == Stage.IMPORTING) "Importing private copy…" else "Waiting for selection…")
            }
        }
        else -> CameraScreen(capture)
    }
}
