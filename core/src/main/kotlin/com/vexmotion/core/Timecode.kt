package com.vexmotion.core

import java.util.Locale

/** Format "mm:ss:ff" (non-drop-frame). Contoh: 00:01:15 = 1 detik 15 frame. */
fun formatTimecode(time: TimeUs, fps: FrameRate): String {
    val perSec = Math.round(fps.num.toDouble() / fps.den).coerceAtLeast(1L)
    val total = fps.timeToFrame(time).coerceAtLeast(0L)
    val frames = total % perSec
    val secs = total / perSec
    return String.format(Locale.US, "%02d:%02d:%02d", secs / 60, secs % 60, frames)
}
