package com.vexmotion.core

/** Waktu dalam mikrodetik. Seluruh timeline VEXMOTION memakai satuan ini. */
@JvmInline
value class TimeUs(val us: Long) : Comparable<TimeUs> {
    override fun compareTo(other: TimeUs) = us.compareTo(other.us)
}

/** Frame rate pecahan, mis. 30 fps = 30/1, 29.97 fps = 30000/1001. */
data class FrameRate(val num: Int, val den: Int = 1) {
    init { require(num > 0 && den > 0) { "FrameRate harus positif" } }

    fun frameToTime(frame: Long): TimeUs = TimeUs(frame * 1_000_000L * den / num)

    fun timeToFrame(time: TimeUs): Long =
        Math.round(time.us.toDouble() * num / (1_000_000.0 * den))

    /** Membulatkan waktu ke batas frame terdekat. */
    fun snap(time: TimeUs): TimeUs = frameToTime(timeToFrame(time))

    companion object {
        val FPS_24 = FrameRate(24)
        val FPS_30 = FrameRate(30)
        val FPS_60 = FrameRate(60)
    }
}
