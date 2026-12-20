package com.vexmotion.timeline

import com.vexmotion.animation.Interp
import com.vexmotion.animation.Prop
import com.vexmotion.project.LayerDoc

/** Operasi murni atas transform/keyframe layer. [timeUs] = waktu timeline absolut (sudah di-snap ke frame). */
object TransformOps {
    /** Mengubah satu properti di [timeUs]. Properti statis berubah nilainya; yang beranimasi mendapat/mengubah keyframe (auto-key). */
    fun setProp(layers: List<LayerDoc>, id: String, prop: Prop, timeUs: Long, value: Float, tolUs: Long): List<LayerDoc> =
        setProps(layers, id, timeUs, mapOf(prop to value), tolUs)

    fun setProps(layers: List<LayerDoc>, id: String, timeUs: Long, values: Map<Prop, Float>, tolUs: Long): List<LayerDoc> =
        update(layers, id) { l ->
            l.copy(transform = values.entries.fold(l.transform) { t, (p, v) -> t.with(p, t[p].withValueAt(timeUs, v, tolUs)) })
        }

    /** Ada keyframe di [timeUs]: hapus. Belum ada: tambah dengan nilai saat ini. */
    fun toggleKey(layers: List<LayerDoc>, id: String, prop: Prop, timeUs: Long, tolUs: Long): List<LayerDoc> =
        update(layers, id) { l ->
            val a = l.transform[prop]
            l.copy(transform = l.transform.with(prop, if (a.indexNear(timeUs, tolUs) >= 0) a.withoutKeyAt(timeUs, tolUs) else a.withKeyAt(timeUs, tolUs)))
        }

    fun setInterp(layers: List<LayerDoc>, id: String, prop: Prop, timeUs: Long, tolUs: Long, interp: Interp): List<LayerDoc> =
        update(layers, id) { l -> l.copy(transform = l.transform.with(prop, l.transform[prop].withInterpAt(timeUs, tolUs, interp))) }

    /** Mengembalikan properti ke nilai bawaan dan menghapus semua keyframe-nya. */
    fun reset(layers: List<LayerDoc>, id: String, prop: Prop): List<LayerDoc> =
        update(layers, id) { l -> l.copy(transform = l.transform.with(prop, com.vexmotion.animation.AnimatedFloat(prop.default))) }

    private fun update(layers: List<LayerDoc>, id: String, f: (LayerDoc) -> LayerDoc) =
        layers.map { if (it.id == id) f(it) else it }
}
