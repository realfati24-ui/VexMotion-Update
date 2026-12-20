package com.vexmotion.timeline

import com.vexmotion.project.LayerDoc
import com.vexmotion.vector.MaskDoc
import com.vexmotion.vector.MaskMode
import com.vexmotion.vector.PathOps
import com.vexmotion.vector.ShapeDoc
import com.vexmotion.vector.ShapeFactory
import com.vexmotion.vector.VectorPath

/**
 * Operasi murni atas daftar mask sebuah layer. Seperti [ShapeOps], semuanya idempoten terhadap daftar layer dasar sehingga
 * cocok di dalam gestur seret (satu gestur = satu entri riwayat). Id layer atau mask yang tidak ada dibiarkan.
 * Urutan daftar = urutan penggabungan (atas ke bawah); mask pertama yang aktif menentukan cakupan awal (lihat MaskMath).
 */
object MaskOps {
    private const val DEFAULT_FRACTION = 0.6f

    /**
     * Mask baru berbentuk [kind] (KIND_RECT, KIND_ELLIPSE, atau path kosong untuk digambar dengan pen tool), berpusat di
     * pusat [frame] = [pusatX, pusatY, setengahLebar, setengahTinggi] ruang lokal layer, berukuran 60% bingkai.
     */
    fun create(id: String, kind: String, frame: FloatArray, index: Int): MaskDoc {
        val cx = frame[0]
        val cy = frame[1]
        val w = (frame[2] * 2f * DEFAULT_FRACTION).coerceAtLeast(2f)
        val h = (frame[3] * 2f * DEFAULT_FRACTION).coerceAtLeast(2f)
        val path = when (kind) {
            ShapeDoc.KIND_RECT -> PathOps.translate(ShapeFactory.rect(w, h), cx, cy)
            ShapeDoc.KIND_ELLIPSE -> PathOps.translate(ShapeFactory.ellipse(w / 2f, h / 2f), cx, cy)
            else -> VectorPath()
        }
        return MaskDoc(id = id, name = "Mask ${index + 1}", path = path)
    }

    fun canAdd(layer: LayerDoc): Boolean = layer.masks.size < MaskDoc.MAX_MASKS

    /** Menambah [mask] di akhir daftar. Tidak melakukan apa pun bila sudah [MaskDoc.MAX_MASKS]. */
    fun add(layers: List<LayerDoc>, layerId: String, mask: MaskDoc): List<LayerDoc> =
        layers.map { l -> if (l.id == layerId && canAdd(l) && l.masks.none { it.id == mask.id }) l.copy(masks = l.masks + mask) else l }

    fun remove(layers: List<LayerDoc>, layerId: String, maskId: String): List<LayerDoc> =
        layers.map { l -> if (l.id == layerId) l.copy(masks = l.masks.filter { it.id != maskId }) else l }

    /** [dir] -1 = naik (diproses lebih dulu), +1 = turun. */
    fun move(layers: List<LayerDoc>, layerId: String, maskId: String, dir: Int): List<LayerDoc> =
        layers.map { l ->
            if (l.id != layerId) l else {
                val i = l.masks.indexOfFirst { it.id == maskId }
                val j = i + dir
                if (i < 0 || j !in l.masks.indices) l else l.copy(masks = l.masks.toMutableList().apply { val t = this[i]; this[i] = this[j]; this[j] = t })
            }
        }

    /** Menyalin mask tepat di bawah aslinya dengan id [newId]. Tidak melakukan apa pun bila daftar penuh. */
    fun duplicate(layers: List<LayerDoc>, layerId: String, maskId: String, newId: String): List<LayerDoc> =
        layers.map { l ->
            val i = l.masks.indexOfFirst { it.id == maskId }
            if (l.id != layerId || i < 0 || !canAdd(l) || l.masks.any { it.id == newId }) l else {
                val src = l.masks[i]
                l.copy(masks = l.masks.toMutableList().apply { add(i + 1, src.copy(id = newId, name = src.name.take(MaskDoc.MAX_NAME - 8) + " salinan")) })
            }
        }

    fun edit(layers: List<LayerDoc>, layerId: String, maskId: String, f: (MaskDoc) -> MaskDoc): List<LayerDoc> =
        layers.map { l -> if (l.id == layerId) l.copy(masks = l.masks.map { m -> if (m.id == maskId) f(m) else m }) else l }

    fun editPath(layers: List<LayerDoc>, layerId: String, maskId: String, f: (VectorPath) -> VectorPath): List<LayerDoc> =
        edit(layers, layerId, maskId) { it.copy(path = f(it.path)) }

    /** Menutup path mask (minimal 3 titik). */
    fun closePath(layers: List<LayerDoc>, layerId: String, maskId: String): List<LayerDoc> =
        editPath(layers, layerId, maskId) { PathOps.close(it) }

    fun setMode(layers: List<LayerDoc>, layerId: String, maskId: String, mode: MaskMode) = edit(layers, layerId, maskId) { it.copy(mode = mode) }
    fun setInverted(layers: List<LayerDoc>, layerId: String, maskId: String, on: Boolean) = edit(layers, layerId, maskId) { it.copy(inverted = on) }
    fun setEnabled(layers: List<LayerDoc>, layerId: String, maskId: String, on: Boolean) = edit(layers, layerId, maskId) { it.copy(enabled = on) }

    fun setName(layers: List<LayerDoc>, layerId: String, maskId: String, name: String) =
        edit(layers, layerId, maskId) { it.copy(name = name.trim().take(MaskDoc.MAX_NAME).ifEmpty { it.name }) }

    fun setFeather(layers: List<LayerDoc>, layerId: String, maskId: String, px: Float) =
        edit(layers, layerId, maskId) { it.copy(feather = clamp(px, 0f, MaskDoc.MAX_FEATHER, it.feather)) }

    fun setOpacity(layers: List<LayerDoc>, layerId: String, maskId: String, v: Float) =
        edit(layers, layerId, maskId) { it.copy(opacity = clamp(v, 0f, 1f, it.opacity)) }

    fun setExpansion(layers: List<LayerDoc>, layerId: String, maskId: String, px: Float) =
        edit(layers, layerId, maskId) { it.copy(expansion = clamp(px, -MaskDoc.MAX_EXPANSION, MaskDoc.MAX_EXPANSION, it.expansion)) }

    private fun clamp(v: Float, lo: Float, hi: Float, fallback: Float): Float = if (v.isFinite()) v.coerceIn(lo, hi) else fallback
}
