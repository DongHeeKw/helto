package dev.helto.core

// Called serially by CameraX's KEEP_ONLY_LATEST analyzer. Never owns the camera or recorder.
class LiveAnalysis(
    private val perception: Perception = FakePerception,
    private val publish: (CaptureSample) -> Unit,
) {
    private var lastNs: Long? = null
    var skipped = 0
        private set
    var published = 0
        private set
    var disabled = false
        private set

    fun offer(timestampNs: Long, readFrame: () -> Frame) {
        val previous = lastNs
        if (disabled || (previous != null && timestampNs - previous < 200_000_000L)) {
            skipped++
            return
        }
        lastNs = timestampNs
        try {
            val frame = readFrame()
            publish(CaptureSample(frame, perception.detect(frame)))
            published++
        } catch (_: Exception) {
            // A model or sidecar failure degrades only this recording's analysis.
            disabled = true
        }
    }
}
