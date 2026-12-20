package com.vexmotion.media

enum class MediaKind { VIDEO, IMAGE }

/** Ukuran (width/height) sudah memperhitungkan rotasi, yaitu ukuran saat ditampilkan. */
data class MediaInfo(
    val kind: MediaKind,
    val durationUs: Long,
    val width: Int,
    val height: Int,
    val fpsNum: Int,
    val fpsDen: Int,
    val hasAudio: Boolean,
)

class UnsupportedMedia(message: String) : Exception(message)
