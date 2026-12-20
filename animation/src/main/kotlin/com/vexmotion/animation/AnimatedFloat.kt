package com.vexmotion.animation

import kotlinx.serialization.Serializable
import kotlin.math.abs

/** Waktu keyframe memakai waktu timeline absolut (mikrodetik). [interp] berlaku untuk segmen menuju keyframe berikutnya. */
@Serializable
data class Keyframe(
    val timeUs: Long,
    val value: Float,
    val interp: Interp = Interp.EASE_IN_OUT,
    val bx1: Float = 0.42f,
    val by1: Float = 0f,
    val bx2: Float = 0.58f,
    val by2: Float = 1f,
)

/** Properti float yang bisa statis ([base]) atau beranimasi ([keys], terurut menaik menurut waktu). */
@Serializable
data class AnimatedFloat(val base: Float = 0f, val keys: List<Keyframe> = emptyList()) {
    val isAnimated: Boolean get() = keys.isNotEmpty()

    fun valueAt(timeUs: Long): Float {
        if (keys.isEmpty()) return base
        val first = keys.first()
        if (timeUs <= first.timeUs) return first.value
        val last = keys.last()
        if (timeUs >= last.timeUs) return last.value
        var i = 0
        while (keys[i + 1].timeUs <= timeUs) i++
        val a = keys[i]
        val b = keys[i + 1]
        val p = (timeUs - a.timeUs).toFloat() / (b.timeUs - a.timeUs)
        return a.value + (b.value - a.value) * Easing.apply(a, p)
    }

    fun indexNear(timeUs: Long, tolUs: Long): Int = keys.indexOfFirst { abs(it.timeUs - timeUs) <= tolUs }
    fun keyNear(timeUs: Long, tolUs: Long): Keyframe? = keys.getOrNull(indexNear(timeUs, tolUs))

    /** Mengubah nilai di waktu [timeUs]. Statis: ubah base. Beranimasi: ubah keyframe di situ, atau buat baru (auto-key). */
    fun withValueAt(timeUs: Long, value: Float, tolUs: Long): AnimatedFloat {
        if (keys.isEmpty()) return copy(base = value)
        val i = indexNear(timeUs, tolUs)
        return if (i >= 0) copy(keys = keys.toMutableList().also { it[i] = it[i].copy(value = value) })
        else insert(Keyframe(timeUs, value, inheritInterp(timeUs)))
    }

    /** Menambah keyframe di [timeUs] dengan nilai saat ini (tidak berbuat apa-apa bila sudah ada). */
    fun withKeyAt(timeUs: Long, tolUs: Long): AnimatedFloat =
        if (indexNear(timeUs, tolUs) >= 0) this else insert(Keyframe(timeUs, valueAt(timeUs), inheritInterp(timeUs)))

    /** Menghapus keyframe di [timeUs]. Bila yang terakhir dihapus, properti menjadi statis dengan nilai keyframe itu. */
    fun withoutKeyAt(timeUs: Long, tolUs: Long): AnimatedFloat {
        val i = indexNear(timeUs, tolUs)
        if (i < 0) return this
        val removed = keys[i]
        val rest = keys.filterIndexed { idx, _ -> idx != i }
        return if (rest.isEmpty()) AnimatedFloat(base = removed.value) else copy(keys = rest)
    }

    /** Menjadikan segmen yang diawali keyframe di [timeUs] kurva Bezier kustom. x dibatasi 0..1, y boleh melampaui (overshoot). */
    fun withBezierAt(timeUs: Long, tolUs: Long, x1: Float, y1: Float, x2: Float, y2: Float): AnimatedFloat {
        val i = indexNear(timeUs, tolUs)
        if (i < 0) return this
        return copy(keys = keys.toMutableList().also {
            it[i] = it[i].copy(
                interp = Interp.BEZIER,
                bx1 = x1.coerceIn(0f, 1f), by1 = y1.coerceIn(-2f, 3f),
                bx2 = x2.coerceIn(0f, 1f), by2 = y2.coerceIn(-2f, 3f),
            )
        })
    }

    /**
     * Memindahkan keyframe ke-[index] ke waktu dan nilai baru. Waktu dijaga tetap di antara tetangganya
     * (berjarak minimal [minGapUs]); bila tetangga terlalu rapat, hanya nilainya yang berubah.
     */
    fun withKeyMoved(index: Int, newTimeUs: Long, newValue: Float, minGapUs: Long): AnimatedFloat {
        if (index !in keys.indices) return this
        val lo = keys.getOrNull(index - 1)?.let { it.timeUs + minGapUs } ?: Long.MIN_VALUE
        val hi = keys.getOrNull(index + 1)?.let { it.timeUs - minGapUs } ?: Long.MAX_VALUE
        val t = if (hi < lo) keys[index].timeUs else newTimeUs.coerceIn(lo, hi)
        return copy(keys = keys.toMutableList().also { it[index] = it[index].copy(timeUs = t, value = newValue) })
    }

    fun withInterpAt(timeUs: Long, tolUs: Long, interp: Interp): AnimatedFloat {
        val i = indexNear(timeUs, tolUs)
        if (i < 0) return this
        return copy(keys = keys.toMutableList().also { it[i] = it[i].copy(interp = interp) })
    }

    fun shifted(deltaUs: Long): AnimatedFloat =
        if (keys.isEmpty() || deltaUs == 0L) this else copy(keys = keys.map { it.copy(timeUs = it.timeUs + deltaUs) })

    fun prevKeyTime(timeUs: Long, tolUs: Long): Long? = keys.lastOrNull { it.timeUs < timeUs - tolUs }?.timeUs
    fun nextKeyTime(timeUs: Long, tolUs: Long): Long? = keys.firstOrNull { it.timeUs > timeUs + tolUs }?.timeUs

    fun isValid(): Boolean =
        base.isFinite() &&
            keys.all { it.value.isFinite() && it.bx1 in 0f..1f && it.bx2 in 0f..1f && it.by1.isFinite() && it.by2.isFinite() } &&
            keys.zipWithNext().all { (a, b) -> a.timeUs < b.timeUs }

    private fun insert(k: Keyframe) = copy(keys = (keys + k).sortedBy { it.timeUs })

    private fun inheritInterp(timeUs: Long): Interp = keys.lastOrNull { it.timeUs < timeUs }?.interp ?: Interp.EASE_IN_OUT
}

/** Titik kontrol efektif (x1, y1, x2, y2) dari segmen yang diawali keyframe ini; null untuk Hold. */
fun Keyframe.controlPoints(): FloatArray? = when (interp) {
    Interp.HOLD -> null
    Interp.LINEAR -> floatArrayOf(0f, 0f, 1f, 1f)
    Interp.EASE_IN -> floatArrayOf(0.42f, 0f, 1f, 1f)
    Interp.EASE_OUT -> floatArrayOf(0f, 0f, 0.58f, 1f)
    Interp.EASE_IN_OUT -> floatArrayOf(0.42f, 0f, 0.58f, 1f)
    Interp.BEZIER -> floatArrayOf(bx1, by1, bx2, by2)
}
