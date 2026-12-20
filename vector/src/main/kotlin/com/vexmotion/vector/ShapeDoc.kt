package com.vexmotion.vector

import kotlinx.serialization.Serializable

@Serializable
enum class StrokeCap { BUTT, ROUND, SQUARE }

@Serializable
enum class StrokeJoin { MITER, ROUND, BEVEL }

/**
 * Isi sebuah layer bentuk. Warna ARGB (Int). [strokeWidth] 0 = tanpa garis tepi. Semua koordinat path di ruang lokal layer,
 * jadi posisi, skala, rotasi, anchor, dan opasitas layer (Transform) berlaku seperti pada layer media.
 */
@Serializable
data class ShapeDoc(
    val path: VectorPath = VectorPath(),
    val kind: String = KIND_PATH,
    val fill: Boolean = true,
    val fillColor: Int = DEFAULT_FILL,
    val strokeWidth: Float = 0f,
    val strokeColor: Int = DEFAULT_STROKE,
    val cap: StrokeCap = StrokeCap.ROUND,
    val join: StrokeJoin = StrokeJoin.ROUND,
) {
    val hasStroke: Boolean get() = strokeWidth > 0f

    fun isValid(): Boolean =
        path.isValid() && strokeWidth.isFinite() && strokeWidth in 0f..MAX_STROKE && kind.length <= 16

    /**
     * Kotak gambar [minX, minY, maxX, maxY] dalam ruang lokal: kotak pembatas path ditambah separuh lebar garis tepi
     * (dikali batas miter bila sambungan runcing) dan 1 piksel untuk antialias. Null bila tak ada yang tergambar.
     */
    fun renderBounds(): FloatArray? {
        if (path.nodes.size < 2) return null
        val b = PathOps.bounds(path) ?: return null
        val pad = (if (hasStroke) strokeWidth / 2f * (if (join == StrokeJoin.MITER) MITER_LIMIT else 1f) else 0f) + 1f
        return floatArrayOf(b[0] - pad, b[1] - pad, b[2] + pad, b[3] + pad)
    }

    companion object {
        const val KIND_PATH = "path"
        const val KIND_RECT = "rect"
        const val KIND_ELLIPSE = "ellipse"
        const val KIND_POLYGON = "polygon"
        const val KIND_STAR = "star"
        const val MAX_STROKE = 2000f
        const val MITER_LIMIT = 4f
        const val DEFAULT_FILL: Int = 0xFF4F8CFF.toInt()
        const val DEFAULT_STROKE: Int = 0xFFFFFFFF.toInt()
    }
}
