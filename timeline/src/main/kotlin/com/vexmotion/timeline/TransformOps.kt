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

    /** Mengatur kurva Bezier kustom untuk segmen yang diawali keyframe di [timeUs]. */
    fun setBezier(layers: List<LayerDoc>, id: String, prop: Prop, timeUs: Long, tolUs: Long, x1: Float, y1: Float, x2: Float, y2: Float): List<LayerDoc> =
        update(layers, id) { l -> l.copy(transform = l.transform.with(prop, l.transform[prop].withBezierAt(timeUs, tolUs, x1, y1, x2, y2))) }

    /** Memindahkan keyframe ke-[index] pada grafik (waktu dan nilai). */
    fun moveKey(layers: List<LayerDoc>, id: String, prop: Prop, index: Int, newTimeUs: Long, newValue: Float, minGapUs: Long): List<LayerDoc> =
        update(layers, id) { l -> l.copy(transform = l.transform.with(prop, l.transform[prop].withKeyMoved(index, newTimeUs, newValue, minGapUs))) }

    /** Mengembalikan properti ke nilai bawaan dan menghapus semua keyframe-nya. */
    fun reset(layers: List<LayerDoc>, id: String, prop: Prop): List<LayerDoc> =
        update(layers, id) { l -> l.copy(transform = l.transform.with(prop, com.vexmotion.animation.AnimatedFloat(prop.default))) }

    private fun update(layers: List<LayerDoc>, id: String, f: (LayerDoc) -> LayerDoc) =
        layers.map { if (it.id == id) f(it) else it }
}
