package com.vexmotion.animation

/** Pemetaan waktu/nilai ke piksel untuk grafik nilai. Sumbu Y piksel ke bawah, jadi nilai besar ada di atas. */
class GraphScale(
    val t0: Long, val t1: Long, val v0: Float, val v1: Float,
    val width: Float, val height: Float,
) {
    fun x(timeUs: Long): Float = (timeUs - t0).toFloat() / (t1 - t0) * width
    fun y(value: Float): Float = height - (value - v0) / (v1 - v0) * height
    fun timeAt(x: Float): Long = t0 + (x / width * (t1 - t0)).toLong()
    fun valueAt(y: Float): Float = v0 + (1f - y / height) * (v1 - v0)

    companion object {
        /** Rentang nilai yang nyaman dilihat: diberi ruang 10%, dan tidak pernah lebih sempit dari [minSpan]. */
        fun fitRange(min: Float, max: Float, minSpan: Float = 1f, pad: Float = 0.1f): Pair<Float, Float> {
            val span = max - min
            if (span < minSpan) {
                val c = (min + max) / 2f
                return (c - minSpan / 2f) to (c + minSpan / 2f)
            }
            return (min - span * pad) to (max + span * pad)
        }
    }
}
