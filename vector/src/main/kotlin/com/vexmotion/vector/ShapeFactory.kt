package com.vexmotion.vector

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Pembuat bentuk dasar. Semua bentuk berpusat di (0,0) dan berupa path tertutup biasa, sehingga bisa disunting dengan pen tool. */
object ShapeFactory {
    fun rect(w: Float, h: Float, radius: Float = 0f): VectorPath {
        val hw = w / 2f
        val hh = h / 2f
        val r = radius.coerceIn(0f, min(hw, hh))
        if (r < 0.5f) {
            return VectorPath(listOf(PathNode(-hw, -hh), PathNode(hw, -hh), PathNode(hw, hh), PathNode(-hw, hh)), closed = true)
        }
        val k = r * PathOps.KAPPA
        // searah jarum jam mulai dari tepi atas; tiap sudut bundar = dua titik dengan pegangan mengarah ke sudut
        return VectorPath(
            listOf(
                PathNode(-hw + r, -hh, inDx = -k),
                PathNode(hw - r, -hh, outDx = k),
                PathNode(hw, -hh + r, inDy = -k),
                PathNode(hw, hh - r, outDy = k),
                PathNode(hw - r, hh, inDx = k),
                PathNode(-hw + r, hh, outDx = -k),
                PathNode(-hw, hh - r, inDy = k),
                PathNode(-hw, -hh + r, outDy = -k),
            ),
            closed = true,
        )
    }

    fun ellipse(rx: Float, ry: Float): VectorPath {
        val kx = rx * PathOps.KAPPA
        val ky = ry * PathOps.KAPPA
        return VectorPath(
            listOf(
                PathNode(0f, -ry, inDx = -kx, outDx = kx, smooth = true),
                PathNode(rx, 0f, inDy = -ky, outDy = ky, smooth = true),
                PathNode(0f, ry, inDx = kx, outDx = -kx, smooth = true),
                PathNode(-rx, 0f, inDy = ky, outDy = -ky, smooth = true),
            ),
            closed = true,
        )
    }

    /** Poligon beraturan dengan [sides] sisi (min 3), titik pertama di atas. */
    fun polygon(sides: Int, radius: Float): VectorPath {
        val n = sides.coerceIn(3, 64)
        return VectorPath(List(n) { i ->
            val a = -PI / 2 + 2 * PI * i / n
            PathNode((radius * cos(a)).toFloat(), (radius * sin(a)).toFloat())
        }, closed = true)
    }

    /** Bintang dengan [points] ujung (min 3), titik pertama di atas. [innerRatio] = jari-jari dalam / luar. */
    fun star(points: Int, outer: Float, innerRatio: Float = 0.4f): VectorPath {
        val n = points.coerceIn(3, 64)
        val inner = outer * innerRatio.coerceIn(0.05f, 0.95f)
        return VectorPath(List(n * 2) { i ->
            val r = if (i % 2 == 0) outer else inner
            val a = -PI / 2 + PI * i / n
            PathNode((r * cos(a)).toFloat(), (r * sin(a)).toFloat())
        }, closed = true)
    }

    /** Bentuk siap pakai untuk tombol "tambah bentuk". [size] = ukuran sisi terpanjang dalam piksel kanvas. */
    fun create(kind: String, size: Float): ShapeDoc = when (kind) {
        ShapeDoc.KIND_RECT -> ShapeDoc(rect(size, size * 0.7f), kind)
        ShapeDoc.KIND_ELLIPSE -> ShapeDoc(ellipse(size / 2f, size / 2f), kind)
        ShapeDoc.KIND_POLYGON -> ShapeDoc(polygon(6, size / 2f), kind)
        ShapeDoc.KIND_STAR -> ShapeDoc(star(5, size / 2f), kind)
        // path kosong untuk digambar dengan pen tool: hanya garis tepi sampai ditutup
        else -> ShapeDoc(VectorPath(), ShapeDoc.KIND_PATH, fill = false, strokeWidth = 8f)
    }
}
