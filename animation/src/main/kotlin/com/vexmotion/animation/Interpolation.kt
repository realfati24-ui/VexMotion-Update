package com.vexmotion.animation

import kotlinx.serialization.Serializable
import kotlin.math.abs

/** Jenis interpolasi dari sebuah keyframe menuju keyframe berikutnya. */
@Serializable
enum class Interp { HOLD, LINEAR, EASE_IN, EASE_OUT, EASE_IN_OUT, BEZIER }

object CubicBezier {
    /**
     * Mengembalikan y (progres terkurva) untuk progres waktu [x] pada kurva (0,0), (x1,y1), (x2,y2), (1,1).
     * Mencari parameter u dengan Newton-Raphson, lalu bisection sebagai cadangan.
     */
    fun solve(x: Float, x1: Float, y1: Float, x2: Float, y2: Float): Float {
        if (x <= 0f) return 0f
        if (x >= 1f) return 1f
        val xd = x.toDouble()
        var u = xd
        for (i in 0 until 8) {
            val err = bez(u, x1.toDouble(), x2.toDouble()) - xd
            if (abs(err) < 1e-7) return bez(u, y1.toDouble(), y2.toDouble()).toFloat()
            val d = dBez(u, x1.toDouble(), x2.toDouble())
            if (abs(d) < 1e-6) break
            u -= err / d
        }
        var lo = 0.0
        var hi = 1.0
        u = xd
        for (i in 0 until 50) {
            val bx = bez(u, x1.toDouble(), x2.toDouble())
            if (abs(bx - xd) < 1e-7) break
            if (bx < xd) lo = u else hi = u
            u = (lo + hi) / 2
        }
        return bez(u, y1.toDouble(), y2.toDouble()).toFloat()
    }

    /** Titik (x, y) pada kurva untuk parameter [u] di 0..1. Dipakai untuk menggambar kurva di editor. */
    fun point(u: Float, x1: Float, y1: Float, x2: Float, y2: Float): Pair<Float, Float> {
        val d = u.toDouble()
        return bez(d, x1.toDouble(), x2.toDouble()).toFloat() to bez(d, y1.toDouble(), y2.toDouble()).toFloat()
    }

    private fun bez(u: Double, a: Double, b: Double): Double {
        val v = 1 - u
        return 3 * v * v * u * a + 3 * v * u * u * b + u * u * u
    }

    private fun dBez(u: Double, a: Double, b: Double): Double {
        val v = 1 - u
        return 3 * v * v * a + 6 * v * u * (b - a) + 3 * u * u * (1 - b)
    }
}

internal object Easing {
    /** Progres terkurva untuk segmen yang diawali keyframe [k], dengan progres linear [p] di 0..1. */
    fun apply(k: Keyframe, p: Float): Float = when (k.interp) {
        Interp.HOLD -> 0f
        Interp.LINEAR -> p
        Interp.EASE_IN -> CubicBezier.solve(p, 0.42f, 0f, 1f, 1f)
        Interp.EASE_OUT -> CubicBezier.solve(p, 0f, 0f, 0.58f, 1f)
        Interp.EASE_IN_OUT -> CubicBezier.solve(p, 0.42f, 0f, 0.58f, 1f)
        Interp.BEZIER -> CubicBezier.solve(p, k.bx1, k.by1, k.bx2, k.by2)
    }
}
