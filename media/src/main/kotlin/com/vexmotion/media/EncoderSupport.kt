package com.vexmotion.media

import android.media.MediaCodecList

/** Mendeteksi encoder video yang tersedia di perangkat (dipakai modul export nanti). */
object EncoderSupport {
    const val AVC = "video/avc"    // H.264
    const val HEVC = "video/hevc"  // H.265

    fun hasEncoder(mime: String): Boolean =
        MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { info ->
            info.isEncoder && info.supportedTypes.any { it.equals(mime, ignoreCase = true) }
        }
}
