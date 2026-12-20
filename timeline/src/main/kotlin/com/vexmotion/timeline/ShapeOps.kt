package com.vexmotion.timeline

import com.vexmotion.project.LayerDoc
import com.vexmotion.vector.PathOps
import com.vexmotion.vector.ShapeDoc
import com.vexmotion.vector.StrokeCap
import com.vexmotion.vector.StrokeJoin
import com.vexmotion.vector.VectorPath

/**
 * Operasi murni atas isi layer bentuk. Semuanya idempoten terhadap daftar layer dasar, jadi cocok dipakai di dalam gestur
 * seret (dragMove menerapkan operasi pada daftar layer awal gestur) dan menghasilkan satu entri riwayat per gestur.
 * Layer yang bukan layer bentuk dibiarkan.
 */
object ShapeOps {
    fun edit(layers: List<LayerDoc>, id: String, f: (ShapeDoc) -> ShapeDoc): List<LayerDoc> =
        layers.map { l -> if (l.id == id && l.shape != null) l.copy(shape = f(l.shape!!)) else l }

    fun editPath(layers: List<LayerDoc>, id: String, f: (VectorPath) -> VectorPath): List<LayerDoc> =
        edit(layers, id) { it.copy(path = f(it.path)) }

    fun setFill(layers: List<LayerDoc>, id: String, enabled: Boolean, color: Int? = null): List<LayerDoc> =
        edit(layers, id) { it.copy(fill = enabled, fillColor = color ?: it.fillColor) }

    /** Lebar garis tepi 0 = tanpa garis. [color] null = warna tetap. */
    fun setStroke(layers: List<LayerDoc>, id: String, width: Float, color: Int? = null): List<LayerDoc> =
        edit(layers, id) { it.copy(strokeWidth = width.coerceIn(0f, ShapeDoc.MAX_STROKE), strokeColor = color ?: it.strokeColor) }

    fun setStrokeStyle(layers: List<LayerDoc>, id: String, cap: StrokeCap, join: StrokeJoin): List<LayerDoc> =
        edit(layers, id) { it.copy(cap = cap, join = join) }

    /** Menutup path dan, bila belum punya isi warna, menyalakannya supaya bentuk tertutup langsung terlihat solid. */
    fun closePath(layers: List<LayerDoc>, id: String): List<LayerDoc> =
        edit(layers, id) { s ->
            val closed = PathOps.close(s.path)
            if (closed == s.path) s else s.copy(path = closed, fill = true)
        }

    /** Nama bawaan layer bentuk menurut jenisnya. */
    fun defaultName(kind: String): String = when (kind) {
        ShapeDoc.KIND_RECT -> "Persegi"
        ShapeDoc.KIND_ELLIPSE -> "Elips"
        ShapeDoc.KIND_POLYGON -> "Poligon"
        ShapeDoc.KIND_STAR -> "Bintang"
        else -> "Path"
    }
}
