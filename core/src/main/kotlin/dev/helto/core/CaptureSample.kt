package dev.helto.core

import java.util.UUID
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Required
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNamingStrategy

@OptIn(ExperimentalSerializationApi::class)
internal val wire = Json {
    namingStrategy = JsonNamingStrategy.SnakeCase
    encodeDefaults = true
}

internal fun newId() = UUID.randomUUID().toString()

private fun requireId(id: String) {
    require(UUID.fromString(id).toString().equals(id, ignoreCase = true))
}

@Serializable
data class Crop(val left: Int, val top: Int, val right: Int, val bottom: Int)

@Serializable
data class Frame(
    val sessionId: String,
    val sourceId: String,
    val captureMonotonicNs: Long?,
    val mediaPtsUs: Long?,
    val width: Int,
    val height: Int,
    val rotationDegrees: Int,
    val crop: Crop,
    val mirror: Boolean,
    val pixelFormat: String,
    @Required val intrinsics: List<Double>? = null,
    @Required val calibrationId: String? = null,
    @Required val frameId: String = newId(),
) {
    init {
        requireId(sessionId)
        requireId(sourceId)
        requireId(frameId)
        calibrationId?.let(::requireId)
        require(captureMonotonicNs != null || mediaPtsUs != null)
        require(captureMonotonicNs == null || captureMonotonicNs >= 0)
        require(rotationDegrees in setOf(0, 90, 180, 270))
        require(crop.left in 0 until crop.right && crop.right <= width)
        require(crop.top in 0 until crop.bottom && crop.bottom <= height)
        require(intrinsics == null || intrinsics.size == 5)
        require(pixelFormat == "YUV_420_888" || pixelFormat == "UNKNOWN")
    }
}

@Serializable
data class Observation(
    val schemaVersion: Int,
    val id: String,
    val evidenceFrameId: String,
    val modelVersion: String,
    val coordinateSpace: String,
    val visibility: String,
    val trackId: String?,
    val geometry: List<Double>?,
    val confidence: Double?,
    val uncertainty: Double?,
) {
    init {
        requireId(id)
        require(schemaVersion == 1 && modelVersion == "fake-v1")
        require(coordinateSpace == "BUFFER_PIXELS" && visibility == "UNKNOWN")
        require(trackId == null && geometry == null && confidence == null && uncertainty == null)
    }
}

@Serializable
data class CaptureSample(val frame: Frame, val observation: Observation) {
    init {
        require(observation.evidenceFrameId == frame.frameId)
    }

    fun encode() = wire.encodeToString(this)

    companion object {
        fun parse(json: String) = wire.decodeFromString<CaptureSample>(json)
    }
}

fun interface Perception {
    fun detect(frame: Frame): Observation
}

object FakePerception : Perception {
    override fun detect(frame: Frame) = Observation(
        schemaVersion = 1,
        id = newId(),
        evidenceFrameId = frame.frameId,
        modelVersion = "fake-v1",
        coordinateSpace = "BUFFER_PIXELS",
        visibility = "UNKNOWN",
        trackId = null,
        geometry = null,
        confidence = null,
        uncertainty = null,
    )
}
