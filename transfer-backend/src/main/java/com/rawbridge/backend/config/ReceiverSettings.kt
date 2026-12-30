package com.rawbridge.backend.config

data class ReceiverSettings(
    val saveRoot: String = "Pictures/RAWBridge",
    val autoCreateDateFolder: Boolean = true,
    val splitRawAndJpeg: Boolean = true,
    val clearPreviewCacheOnDisconnect: Boolean = false,
)
