package dev.helto

import androidx.test.platform.app.InstrumentationRegistry
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class ArcScanTest {
    @Test fun syntheticClipShowsThreeLaunchesAndTheReturnArcAfterTheMiss() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("syntheticDrill") == "true")
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val file = ctx.cacheDir.resolve("synthetic-drill.webm")
        assertEquals(1217241L, file.length())
        val sha = MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }
        assertEquals("1ebffc2a54c8d37a3966578ff84a16254f76072dd79db7c04a05094bf89341a4", sha)
        val peaks = runBlocking { scanArcs(file, 0, 9000) {} }.map { it.positionMs }
        // The second attempt bounces left. At 5.0–5.8 s the ball rises and
        // falls again. This is another visible arc, not another shot.
        assertEquals("Unexpected repeat or missed flight at $peaks", 4, peaks.size)
        for (peak in listOf(1100, 4100, 5400, 7100)) {
            assertTrue("Missing flight near $peak, saw $peaks", peaks.any { it - peak in -200..200 })
        }
    }
}
