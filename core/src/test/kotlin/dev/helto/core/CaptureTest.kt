package dev.helto.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.*
import org.junit.Test

class CaptureTest {
    private fun fixture(name: String) = javaClass.getResource("/$name.json")!!.readText()

    @Test fun cameraAndGalleryRoundTripWithoutRoundingTimestamps() {
        for (name in listOf("camera", "gallery")) {
            val input = fixture(name)
            val sample = CaptureSample.parse(input)
            assertEquals(Json.parseToJsonElement(input), Json.parseToJsonElement(sample.encode()))
            val probe = FakePerception.detect(sample.frame)
            assertEquals(sample.observation.copy(id = probe.id), probe)
        }
    }

    @Test fun unknownNeverBecomesAnIdentifiedTrackOrScore() {
        val frame = CaptureSample.parse(fixture("camera")).frame
        val observation = FakePerception.detect(frame)
        assertEquals("UNKNOWN", observation.visibility)
        assertEquals(frame.frameId, observation.evidenceFrameId)
        assertNull(observation.trackId)
        assertNull(observation.confidence)
    }

    @Test fun nullableFieldsMustBeExplicitAndRawBuffersAreRejected() {
        val input = Json.parseToJsonElement(fixture("camera")).jsonObject
        for (section in listOf("frame", "observation")) {
            val fields = input.getValue(section).jsonObject
            for (name in fields.keys) {
                val changed = JsonObject(input + (section to JsonObject(fields - name)))
                assertThrows(name, IllegalArgumentException::class.java) { CaptureSample.parse(changed.toString()) }
            }
        }
        val extra = fixture("camera").replace("\"width\":", "\"pixels\": [], \"width\":")
        assertThrows(IllegalArgumentException::class.java) { CaptureSample.parse(extra) }
    }

    @Test fun rejectsUnanchoredSamplesAndBadGeometry() {
        val sample = CaptureSample.parse(fixture("camera"))
        val frame = sample.frame
        assertThrows(IllegalArgumentException::class.java) { frame.copy(captureMonotonicNs = null) }
        assertThrows(IllegalArgumentException::class.java) { frame.copy(rotationDegrees = 45) }
        assertThrows(IllegalArgumentException::class.java) { frame.copy(crop = Crop(0, 0, 800, 1)) }
        assertThrows(IllegalArgumentException::class.java) {
            sample.copy(observation = sample.observation.copy(evidenceFrameId = frame.sessionId))
        }
    }

    @Test fun permissionDenialDoesNotOpenCameraOrBlockGallery() {
        assertEquals(Stage.HOME, Stage.HOME.requestCamera(consent = false, granted = true))
        assertEquals(Stage.HOME, Stage.HOME.requestGallery(consent = false))
        val waiting = Stage.HOME.requestCamera(consent = true, granted = false)
        assertEquals(Stage.PERMISSION, waiting)
        assertEquals(Stage.CONFIGURING, waiting.permissionResult(true))
        assertEquals(Stage.PICKING, waiting.permissionResult(false).requestGallery(consent = true))
    }

    @Test fun interruptedStartFinalizesOnceAndIgnoresLateCallbacks() {
        for (stage in listOf(Stage.STARTING, Stage.RECORDING)) {
            val interrupted = stage.interrupt()
            assertEquals(Stage.FINALIZING, interrupted)
            assertEquals(interrupted, interrupted.recordingStarted())
            assertEquals(interrupted, interrupted.interrupt())
        }
        assertEquals(Stage.HOME, Stage.CONFIGURING.interrupt().configured())
        assertEquals(Stage.HOME, Stage.READY.interrupt())
        assertEquals(Stage.IMPORTING, Stage.IMPORTING.interrupt())
    }

    @Test fun staleAndExcessAnalysisFramesAreSkipped() {
        val frame = CaptureSample.parse(fixture("camera")).frame
        val samples = mutableListOf<CaptureSample>()
        val analysis = LiveAnalysis(publish = { samples.add(it) })
        listOf(0L, 70L, 50L, 200L, 400L).forEach {
            analysis.offer(it * 1_000_000) { frame.copy(captureMonotonicNs = it * 1_000_000) }
        }
        assertEquals(listOf(0L, 200_000_000L, 400_000_000L), samples.map { it.frame.captureMonotonicNs })
        assertEquals(2, analysis.skipped)
    }

    @Test fun recordingSurvivesInferenceFailure() {
        val frame = CaptureSample.parse(fixture("camera")).frame
        var calls = 0
        val analysis = LiveAnalysis(perception = { calls++; error("Model failed") }, publish = { fail() })
        repeat(3) { index -> analysis.offer(index * 200_000_000L) { frame } }
        assertTrue(analysis.disabled)
        assertEquals(1, calls)
        assertEquals(0, analysis.published)
    }
}
