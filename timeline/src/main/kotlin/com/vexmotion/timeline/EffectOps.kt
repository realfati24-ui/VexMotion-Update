package com.vexmotion.timeline

import com.vexmotion.animation.AnimatedFloat
import com.vexmotion.animation.Interp
import com.vexmotion.effects.EffectDoc
import com.vexmotion.effects.EffectRegistry
import com.vexmotion.project.LayerDoc

/**
 * Operasi murni atas daftar efek sebuah layer. Seperti [MaskOps], idempoten terhadap daftar layer dasar sehingga cocok di
 * dalam gestur seret (satu gestur = satu entri riwayat). Id layer, efek, atau parameter yang tidak ada dibiarkan.
 * Urutan daftar = urutan penerapan (efek pertama lebih dulu). Nilai parameter dipotong ke rentang definisinya;
 * parameter beranimasi mendapat/mengubah keyframe di [timeUs] (auto-key), seperti properti transform.
 */
object EffectOps {
    fun canAdd(layer: LayerDoc): Boolean = layer.effects.size < EffectDoc.MAX_EFFECTS

    /** Menambah [effect] di akhir daftar. Tidak melakukan apa pun bila sudah [EffectDoc.MAX_EFFECTS] atau id sudah dipakai. */
    fun add(layers: List<LayerDoc>, layerId: String, effect: EffectDoc): List<LayerDoc> =
        layers.map { l -> if (l.id == layerId && canAdd(l) && l.effects.none { it.id == effect.id }) l.copy(effects = l.effects + effect) else l }

    fun remove(layers: List<LayerDoc>, layerId: String, effectId: String): List<LayerDoc> =
        layers.map { l -> if (l.id == layerId) l.copy(effects = l.effects.filter { it.id != effectId }) else l }

    /** [dir] -1 = naik (diterapkan lebih dulu), +1 = turun. */
    fun move(layers: List<LayerDoc>, layerId: String, effectId: String, dir: Int): List<LayerDoc> =
        layers.map { l ->
            if (l.id != layerId) l else {
                val i = l.effects.indexOfFirst { it.id == effectId }
                val j = i + dir
                if (i < 0 || j !in l.effects.indices) l else l.copy(effects = l.effects.toMutableList().apply { val t = this[i]; this[i] = this[j]; this[j] = t })
            }
        }

    fun setEnabled(layers: List<LayerDoc>, layerId: String, effectId: String, on: Boolean): List<LayerDoc> =
        edit(layers, layerId, effectId) { it.copy(enabled = on) }

    /** Mengubah parameter [paramId] di [timeUs]. Statis: ubah nilai dasar; beranimasi: ubah/buat keyframe. */
    fun setParam(layers: List<LayerDoc>, layerId: String, effectId: String, paramId: String, timeUs: Long, value: Float, tolUs: Long): List<LayerDoc> =
        editParam(layers, layerId, effectId, paramId) { a, def ->
            // nilai tak hingga/NaN diabaikan (nilai saat ini dipertahankan); selain itu dipotong ke rentang definisi bila dikenal
            val v = if (!value.isFinite()) a.valueAt(timeUs) else def?.clamp(value) ?: value
            a.withValueAt(timeUs, v, tolUs)
        }

    /** Ada keyframe di [timeUs]: hapus. Belum ada: tambah dengan nilai saat ini. */
    fun toggleKey(layers: List<LayerDoc>, layerId: String, effectId: String, paramId: String, timeUs: Long, tolUs: Long): List<LayerDoc> =
        editParam(layers, layerId, effectId, paramId) { a, _ -> if (a.indexNear(timeUs, tolUs) >= 0) a.withoutKeyAt(timeUs, tolUs) else a.withKeyAt(timeUs, tolUs) }

    fun setInterp(layers: List<LayerDoc>, layerId: String, effectId: String, paramId: String, timeUs: Long, tolUs: Long, interp: Interp): List<LayerDoc> =
        editParam(layers, layerId, effectId, paramId) { a, _ -> a.withInterpAt(timeUs, tolUs, interp) }

    /** Mengembalikan parameter ke nilai bawaan dan menghapus keyframe-nya. */
    fun resetParam(layers: List<LayerDoc>, layerId: String, effectId: String, paramId: String): List<LayerDoc> =
        edit(layers, layerId, effectId) { fx -> fx.copy(params = fx.params - paramId) }

    /** Mengembalikan semua parameter dan warna efek ke nilai bawaan. */
    fun resetAll(layers: List<LayerDoc>, layerId: String, effectId: String): List<LayerDoc> =
        edit(layers, layerId, effectId) { it.copy(params = emptyMap(), colors = emptyMap()) }

    fun setColor(layers: List<LayerDoc>, layerId: String, effectId: String, colorId: String, argb: Int): List<LayerDoc> =
        edit(layers, layerId, effectId) { fx ->
            val known = EffectRegistry.get(fx.type)?.colors?.any { it.id == colorId } ?: true
            if (known) fx.copy(colors = fx.colors + (colorId to argb)) else fx
        }

    fun edit(layers: List<LayerDoc>, layerId: String, effectId: String, f: (EffectDoc) -> EffectDoc): List<LayerDoc> =
        layers.map { l -> if (l.id == layerId) l.copy(effects = l.effects.map { e -> if (e.id == effectId) f(e) else e }) else l }

    private fun editParam(
        layers: List<LayerDoc>, layerId: String, effectId: String, paramId: String,
        f: (AnimatedFloat, com.vexmotion.effects.ParamDef?) -> AnimatedFloat,
    ): List<LayerDoc> = edit(layers, layerId, effectId) { fx ->
        val def = EffectRegistry.get(fx.type)?.params?.firstOrNull { it.id == paramId }
        // efek dikenal: hanya parameter yang ada di definisinya; efek tidak dikenal (file dari versi baru): biarkan
        if (EffectRegistry.get(fx.type) != null && def == null) fx
        else fx.copy(params = fx.params + (paramId to f(fx.params[paramId] ?: AnimatedFloat(def?.default ?: 0f), def)))
    }
}
