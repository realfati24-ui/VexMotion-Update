package com.vexmotion.renderer

import com.vexmotion.animation.Transform
import com.vexmotion.core.FrameRate
import java.io.File

/**
 * Satu layer dalam komposisi. Urutan daftar: indeks 0 = paling belakang.
 * [width]/[height] = ukuran tampil media (sudah memperhitungkan rotasi).
 */
data class CompLayer(
    val id: String,
    val file: File,
    val isVideo: Boolean,
    val startUs: Long,
    val inUs: Long,
    val durationUs: Long,
    val width: Int,
    val height: Int,
    val frameRate: FrameRate,
    val transform: Transform = Transform(),
) {
    val endUs: Long get() = startUs + durationUs
}
