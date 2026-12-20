package dev.helto.core

enum class Stage {
    HOME, PERMISSION, CONFIGURING, READY, STARTING, RECORDING, FINALIZING, PICKING, IMPORTING;

    fun requestCamera(consent: Boolean, granted: Boolean) = when {
        this != HOME || !consent -> this
        granted -> CONFIGURING
        else -> PERMISSION
    }

    fun permissionResult(granted: Boolean) = when {
        this != PERMISSION -> this
        granted -> CONFIGURING
        else -> HOME
    }

    fun requestGallery(consent: Boolean) = if (this == HOME && consent) PICKING else this

    fun configured() = if (this == CONFIGURING) READY else this

    fun recordingStarted() = if (this == STARTING) RECORDING else this

    fun interrupt() = when (this) {
        STARTING, RECORDING -> FINALIZING
        CONFIGURING, READY -> HOME
        else -> this
    }
}
