package dev.helto.core

import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

enum class Origin { CAMERA, GALLERY }

@Serializable
data class Source(
    val origin: Origin,
    val sourceId: String = newId(),
    val sessionId: String = newId(),
    val createdMs: Long = System.currentTimeMillis(),
    val sha256: String? = null,
    val interrupted: Boolean = false,
    val sampleCount: Int? = null,
    val skippedAnalysisFrames: Int? = null,
)

@ConsistentCopyVisibility
data class Clip internal constructor(internal val directory: File, val source: Source) {
    val video get() = directory.resolve(if (source.origin == Origin.CAMERA) "original.mp4" else "original.media")
    val samples get() = directory.resolve("samples.jsonl")
}

// Keep immutable media and its sidecar together. Only a directory rename makes a clip visible.
class ClipStore(private val root: File) {
    fun create(origin: Origin): Clip {
        val source = Source(origin)
        val directory = root.resolve(".pending-${source.sourceId}")
        if (!directory.mkdirs()) throw IOException("Cannot create private clip")
        directory.resolve("source.json").writeText(wire.encodeToString(source))
        return Clip(directory, source)
    }

    fun publish(
        pending: Clip,
        interrupted: Boolean = false,
        sampleCount: Int? = null,
        skippedAnalysisFrames: Int? = null,
    ): Clip {
        val directory = pending.directory
        require(directory.parentFile == root && directory.name == ".pending-${pending.source.sourceId}")
        require(pending.video.length() > 0)
        val source = pending.source.copy(
            sha256 = sha256(pending.video),
            interrupted = interrupted,
            sampleCount = sampleCount,
            skippedAnalysisFrames = skippedAnalysisFrames,
        )
        directory.resolve("manifest.json").writeText(wire.encodeToString(source))
        val destination = root.resolve(source.sourceId)
        if (!directory.renameTo(destination)) throw IOException("Cannot publish clip")
        return Clip(destination, source)
    }

    // Run once at process startup, before allowing a new capture. A partial recording may
    // be unplayable. Keep the original available for inspection and explicit deletion.
    fun recover() {
        for (directory in directories().filter { it.name.startsWith(".pending-") }) {
            val clip = read(directory, "source.json")
            if (clip == null || clip.source.origin == Origin.GALLERY || clip.video.length() == 0L) {
                directory.deleteRecursively()
            } else {
                publish(clip, interrupted = true)
            }
        }
    }

    fun list(): List<Clip> = directories()
        .filterNot { it.name.startsWith(".") }
        .mapNotNull { read(it, "manifest.json") }
        .sortedByDescending { it.source.createdMs }

    fun delete(clip: Clip): Boolean {
        require(clip.directory.parentFile == root)
        return clip.directory.deleteRecursively()
    }

    private fun directories() = root.listFiles()?.filter { it.isDirectory }.orEmpty()

    private fun read(directory: File, name: String): Clip? {
        val file = directory.resolve(name)
        if (!file.exists()) return null
        val source = try {
            wire.decodeFromString<Source>(file.readText())
        } catch (_: IllegalArgumentException) {
            return null
        }
        return Clip(directory, source)
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { stream ->
            val buffer = ByteArray(128 * 1024)
            while (true) {
                val count = stream.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
