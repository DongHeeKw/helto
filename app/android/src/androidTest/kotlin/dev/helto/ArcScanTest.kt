package dev.helto

import androidx.test.platform.app.InstrumentationRegistry
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class ArcScanTest {
    @Test fun syntheticClipHasOnePeakInEachFlight() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("syntheticDrill") == "true")
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val file = ctx.cacheDir.resolve("synthetic-drill.webm")
        assertEquals(1217241L, file.length())
        val sha = MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }
        assertEquals("1ebffc2a54c8d37a3966578ff84a16254f76072dd79db7c04a05094bf89341a4", sha)
        val peaks = runBlocking { scanArcs(file, 0, 9000) {} }.map { it.positionMs }
        assertEquals("Unexpected repeat or missed flight at $peaks", 3, peaks.size)
        for (start in listOf(0, 3000, 6000)) {
            assertTrue("Missing flight at $start, saw $peaks", peaks.any { it - start in 900..1300 })
        }
    }
}
