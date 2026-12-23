package dev.helto

import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import dev.helto.core.ClipStore
import dev.helto.core.Origin
import dev.helto.core.ShotReview
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

class PlayerReviewFlowTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun rewindAndSimulationLeaveTheJournalUntouchedUntilShooterConfirmation() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("syntheticDrill") == "true")
        val context = ui.activity
        val root = context.cacheDir.resolve("player-review-test")
        val store = ClipStore(root)
        val pending = store.create(Origin.GALLERY)
        val video = context.cacheDir.resolve("synthetic-drill.webm")
        assertEquals(1217241L, video.length())
        video.copyTo(pending.video)
        val clip = store.publish(pending)
        try {
            ui.runOnUiThread {
                context.setContent {
                    MaterialTheme(colorScheme = darkColorScheme(primary = Lime)) { ClipScreen(clip, {}, {}) }
                }
            }
            fun tap(text: String) = ui.onNodeWithText(text).performScrollTo().performClick()
            fun mark(x: Float, y: Float) = ui.onNodeWithTag("player-frame").performTouchInput {
                click(Offset(width * x, height * y))
            }
            ui.waitUntil(30_000) { ui.onAllNodes(hasText("Players & rewind") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithTag("advance-5000").performClick()
            tap("Players & rewind")
            ui.waitUntil(60_000) { ui.onAllNodes(hasTestTag("player-frame")).fetchSemanticsNodes().isNotEmpty() }
            mark(.48f, .50f)
            mark(.68f, .55f)
            tap("3D spacing")
            mark(.1f, .1f)
            mark(.9f, .1f)
            mark(.9f, .9f)
            mark(.1f, .9f)
            tap("Simulate")
            ui.onNodeWithTag("virtual-court").assertExists()
            tap("Rewind & play")
            assertTrue(ShotReview.read(clip).active.isEmpty())
            tap("Back to players")
            tap("Review shot")
            ui.onNodeWithTag("player-number").performTextInput("7")
            tap("3 PT")
            tap("Made")
            ui.onNodeWithText("Confirm shot").performClick()
            ui.waitUntil(10_000) { ShotReview.read(clip).players.singleOrNull()?.number == 7 }
            assertEquals(5000, ShotReview.read(clip).active.single().positionMs)
            ui.onNodeWithText("Private shooting ranks").performScrollTo().assertExists()
        } finally {
            ui.runOnUiThread { context.setContent {} }
            store.delete(clip)
            root.delete()
        }
    }
}
