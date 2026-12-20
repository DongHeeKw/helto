package dev.helto

import android.Manifest
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.test.platform.app.InstrumentationRegistry
import dev.helto.core.CaptureSample
import dev.helto.core.ClipStore
import dev.helto.core.Origin
import dev.helto.core.Stage
import dev.helto.core.ShotReview
import java.io.File
import java.util.Locale
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class CaptureFlowTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Before fun waitForRecovery() {
        val capture = (ui.activity.application as HeltoApplication).capture
        ui.waitUntil(30_000) { capture.ready }
    }

    @Test fun systemIconsStayReadableOnTheDarkBackground() {
        val activity = ui.activity
        ui.runOnIdle {
            val window = activity.window
            val bars = WindowCompat.getInsetsController(window, window.decorView)
            assertFalse(bars.isAppearanceLightStatusBars)
            assertFalse(bars.isAppearanceLightNavigationBars)
        }
    }

    @Test fun consentGatesBothSources() {
        ui.onNodeWithTag("camera").assertIsNotEnabled()
        ui.onNodeWithTag("gallery").assertIsNotEnabled()
        ui.onNodeWithTag("consent").performClick()
        ui.onNodeWithTag("camera").assertIsEnabled()
        ui.onNodeWithTag("gallery").assertIsEnabled()
        ui.onNodeWithTag("consent").performClick()
    }

    @Test fun cancelledPickerAndUnreadableMediaLeaveNoPrivateCopy() {
        val app = ui.activity.application as HeltoApplication
        val capture = app.capture
        val root = app.noBackupFilesDir.resolve("clips")
        val before = root.list().orEmpty().toSet()
        val file = File.createTempFile("invalid", ".mp4", app.cacheDir)
        try {
            file.writeText("invalid video")
            ui.onNodeWithTag("consent").performClick()
            ui.runOnIdle {
                capture.openGallery()
                assertEquals(Stage.PICKING, capture.stage)
                capture.picked(null)
                assertEquals(Stage.HOME, capture.stage)
            }
            ui.onNodeWithTag("gallery").assertIsNotEnabled()
            ui.onNodeWithTag("consent").performClick()
            ui.runOnIdle {
                capture.openGallery()
                capture.picked(Uri.fromFile(file))
            }
            ui.waitUntil(30_000) { capture.stage == Stage.HOME }
            assertNotNull(capture.notice)
            assertEquals(before, root.list().orEmpty().toSet())
            assertEquals("invalid video", file.readText())
            ui.onNodeWithTag("camera").assertIsNotEnabled()
        } finally {
            file.delete()
        }
    }

    @Test fun importStopsBeforeWritingPastTheStorageLimit() {
        val root = ui.activity.cacheDir.resolve("limited-import")
        val store = ClipStore(root)
        val clip = store.create(Origin.GALLERY)
        try {
            val input = ByteArray(128 * 1024 + 1).inputStream()
            assertThrows(LowStorage::class.java) {
                importVideo(input, clip, limit = 128 * 1024L)
            }
            assertEquals(128 * 1024L, clip.video.length())
            assertFalse(clip.samples.exists())
            assertTrue(store.list().isEmpty())
        } finally {
            store.delete(clip)
            root.delete()
        }
    }

    private fun startSyntheticRecording(): CaptureController {
        // Recording tests must only run on a dedicated synthetic-camera AVD.
        assumeTrue(Build.HARDWARE.startsWith("ranchu"))
        assumeTrue(InstrumentationRegistry.getArguments().getString("syntheticCamera") == "true")
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = ui.activity.application as HeltoApplication
        instrumentation.uiAutomation.grantRuntimePermission(app.packageName, Manifest.permission.CAMERA)
        val capture = app.capture
        ui.onNodeWithTag("consent").performClick()
        ui.onNodeWithTag("camera").performClick()
        ui.waitUntil(30_000) { capture.stage == Stage.READY }
        ui.onNodeWithTag("record").performClick()
        ui.waitUntil(30_000) { capture.elapsedSeconds >= 2 }
        return capture
    }

    @Test fun stopSavesSilentVideoAndOnlyConfirmedDeletionRemovesIt() {
        val capture = startSyntheticRecording()
        val previous = capture.clips
        ui.onNodeWithTag("point-preview").performTouchInput { click(center) }
        // A plain area of the synthetic camera may correctly yield no unique match.
        ui.waitUntil(10_000) {
            ui.onAllNodes(hasText("Tracking point") or hasText("Point lost · Tap again"))
                .fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(Stage.RECORDING, capture.stage)
        ui.onNodeWithTag("record").performClick()
        ui.waitUntil(30_000) { capture.stage == Stage.HOME }
        val saved = (capture.clips - previous.toSet()).single()
        assertFalse(saved.source.interrupted)
        assertTrue(saved.samples.exists())
        saved.samples.forEachLine { sample ->
            val observation = CaptureSample.parse(sample).observation
            assertEquals("UNKNOWN", observation.visibility)
            assertNull(observation.trackId)
            assertNull(observation.geometry)
        }
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(saved.video.path)
            assertEquals(1, extractor.trackCount)
            assertTrue(extractor.getTrackFormat(0).getString(MediaFormat.KEY_MIME)!!.startsWith("video/"))
        } finally {
            extractor.release()
        }

        ui.onNodeWithTag("camera").assertIsNotEnabled()
        ui.onNodeWithText("Camera recording").performScrollTo().performClick()
        val play = hasText("Play original") and isEnabled()
        ui.waitUntil(30_000) { ui.onAllNodes(play).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("log-shot").performScrollTo().performClick()
        ui.onNodeWithText("3 PT").performClick()
        ui.onNodeWithText("Made").performClick()
        ui.onNodeWithText("Confirm shot").performClick()
        ui.waitUntil(10_000) { ShotReview.read(saved).stats.points == 3 }
        ui.onNodeWithText("Show efficiency").performScrollTo().performClick()
        val madeThree = String.format(Locale.getDefault(), "%.1f%%", 150.0)
        ui.onNodeWithTag("effective-fg").assertTextEquals(madeThree)
        ui.onNodeWithTag("true-shooting").assertTextEquals(madeThree)
        ui.onNodeWithText("1 confirmed shot in this video").assertExists()
        ui.onNodeWithText("Back").performScrollTo().performClick()
        ui.onNodeWithText("Camera recording").performScrollTo().performClick()
        ui.waitUntil(10_000) { ui.onAllNodes(hasText("Edit")).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Edit").performScrollTo().performClick()
        ui.onNodeWithText("Free throw").performClick()
        ui.onNodeWithText("Missed").performClick()
        ui.onNodeWithText("Save correction").performClick()
        ui.waitUntil(10_000) { ShotReview.read(saved).stats.points == 0 }
        ui.onNodeWithText("Show efficiency").performScrollTo().performClick()
        ui.onNodeWithText("No reviewed field goal attempts").assertExists()
        ui.onNodeWithTag("true-shooting").assertTextEquals(String.format(Locale.getDefault(), "%.1f%%", 0.0))
        ui.onNodeWithText("Edit").performScrollTo().performClick()
        ui.onNodeWithText("Remove shot").performClick()
        ui.onNodeWithText("Remove").performClick()
        ui.waitUntil(10_000) { ShotReview.read(saved).stats.points == null }
        ui.onNodeWithText("Show efficiency").assertDoesNotExist()
        ui.onNodeWithText("Edit").assertDoesNotExist()
        ui.onNode(play).performScrollTo().performClick()
        ui.onNodeWithText("Delete video").performScrollTo().performClick()
        ui.onNodeWithText("Keep").performClick()
        assertTrue(saved.video.exists())
        ui.onNodeWithText("Delete video").performScrollTo().performClick()
        ui.onNodeWithText("Delete").performClick()
        ui.waitUntil(30_000) { capture.clips == previous }
        assertFalse(saved.video.exists())
        assertFalse(saved.samples.exists())
    }

    @Test fun emulatedRecordingSurvivesBackgroundAndDecodesAsGalleryInput() {
        val capture = startSyntheticRecording()
        val existing = capture.clips.map { it.source.sourceId }
        ui.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        ui.waitUntil(30_000) { capture.stage == Stage.HOME }
        ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)

        val saved = capture.clips.single { it.source.sourceId !in existing }
        try {
            assertTrue(saved.video.length() > 0)
            assertTrue(saved.source.interrupted)
            val live = CaptureSample.parse(saved.samples.useLines { it.first() })
            assertNotNull(live.frame.captureMonotonicNs)
            assertEquals(saved.source.sourceId, live.frame.sourceId)
            ui.onNodeWithTag("consent").performClick()
            ui.runOnIdle {
                capture.openGallery()
                capture.picked(Uri.fromFile(saved.video))
            }
            ui.waitUntil(30_000) { capture.stage == Stage.HOME }
            val imported = capture.clips.single { it.source.origin == Origin.GALLERY && it.source.sourceId !in existing }
            val gallery = CaptureSample.parse(imported.samples.readText())
            assertNotNull(gallery.frame.mediaPtsUs)
            assertNull(gallery.frame.captureMonotonicNs)
            assertEquals(imported.source.sourceId, gallery.frame.sourceId)
            assertEquals(saved.source.sha256, imported.source.sha256)
        } finally {
            val created = capture.clips.filter { it.source.sourceId !in existing }
            ui.runOnIdle { created.forEach(capture::delete) }
            ui.waitUntil(30_000) { capture.clips.all { it.source.sourceId in existing } }
        }
    }

    @Test fun fineReplayStepsPauseAndUseTheSelectedTimeForTheShot() {
        val capture = startSyntheticRecording()
        val previous = capture.clips
        ui.onNodeWithTag("record").performClick()
        ui.waitUntil(30_000) { capture.stage == Stage.HOME }
        val saved = (capture.clips - previous.toSet()).single()
        try {
            ui.onNodeWithText("Camera recording").performScrollTo().performClick()
            val play = hasText("Play original") and isEnabled()
            ui.waitUntil(30_000) { ui.onAllNodes(play).fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithTag("rewind-100").assertIsNotEnabled()
            ui.onNode(play).performScrollTo().performClick()
            ui.onNodeWithTag("rewind-5000").performScrollTo().performClick()
            ui.onNode(play).assertExists()
            ui.onNodeWithTag("advance-100").performClick().performClick()
            ui.onNodeWithTag("rewind-100").performClick()
            ui.onNodeWithTag("log-shot").performScrollTo().performClick()
            ui.onNodeWithText("Shot at 00:00.100").assertExists()
            ui.onNodeWithText("Cancel").performClick()
            val slider = ui.onNodeWithContentDescription("Replay position")
            fun progress() = slider.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo]
            val duration = progress().range.endInclusive.toInt()
            val forward = ui.onNodeWithTag("advance-5000").performScrollTo()
            // The emulated camera can record longer than five seconds under load.
            var expected = 100
            while (expected < duration) {
                forward.performClick()
                expected = minOf(expected + 5000, duration)
                assertEquals(expected, progress().current.toInt())
            }
            forward.assertIsNotEnabled()
            assertTrue(ShotReview.read(saved).active.isEmpty())
        } finally {
            ui.runOnIdle { capture.delete(saved) }
            ui.waitUntil(30_000) { saved !in capture.clips }
        }
    }
}
