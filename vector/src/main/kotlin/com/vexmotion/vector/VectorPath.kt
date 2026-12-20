package com.vexmotion.vector

import kotlinx.serialization.Serializable

/**
 * Satu titik jangkar path. Koordinat dalam ruang lokal layer (piksel kanvas, asal di titik asal layer, Y ke bawah).
 * Pegangan [inDx],[inDy] (masuk) dan [outDx],[outDy] (keluar) relatif terhadap titik. Pegangan nol = tanpa kelengkungan.
 * [smooth] = pegangan masuk dan keluar dijaga segaris saat salah satunya digeser.
 */
@Serializable
data class PathNode(
    val x: Float,
    val y: Float,
    val inDx: Float = 0f,
    val inDy: Float = 0f,
    val outDx: Float = 0f,
    val outDy: Float = 0f,
    val smooth: Boolean = false,
) {
    val hasIn: Boolean get() = inDx != 0f || inDy != 0f
    val hasOut: Boolean get() = outDx != 0f || outDy != 0f
    val inX: Float get() = x + inDx
    val inY: Float get() = y + inDy
    val outX: Float get() = x + outDx
    val outY: Float get() = y + outDy

    fun isFinite(): Boolean = x.isFinite() && y.isFinite() && inDx.isFinite() && inDy.isFinite() && outDx.isFinite() && outDy.isFinite()
}

/** Satu segmen kubik Bezier: titik awal [x0],[y0], kontrol 1, kontrol 2, titik akhir. */
data class Cubic(
    val x0: Float, val y0: Float,
    val x1: Float, val y1: Float,
    val x2: Float, val y2: Float,
    val x3: Float, val y3: Float,
)

@Serializable
data class VectorPath(val nodes: List<PathNode> = emptyList(), val closed: Boolean = false) {
    /** Jumlah segmen: n-1 untuk path terbuka, n untuk path tertutup (dengan minimal 2 titik). */
    val segmentCount: Int
        get() = when {
            nodes.size < 2 -> 0
            closed -> nodes.size
            else -> nodes.size - 1
        }

    /** Segmen ke-[i] dari titik i menuju titik berikutnya (melingkar bila path tertutup). */
    fun segment(i: Int): Cubic {
        val a = nodes[i]
        val b = nodes[(i + 1) % nodes.size]
        return Cubic(a.x, a.y, a.outX, a.outY, b.inX, b.inY, b.x, b.y)
    }

    fun isValid(): Boolean = nodes.size <= MAX_NODES && nodes.all { it.isFinite() }

    companion object {
        const val MAX_NODES = 2000
    }
}
