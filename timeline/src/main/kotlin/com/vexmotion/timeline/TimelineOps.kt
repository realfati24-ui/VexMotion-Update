package com.vexmotion.timeline

import com.vexmotion.project.LayerDoc
import com.vexmotion.project.MediaRef
import com.vexmotion.text.TextDoc
import com.vexmotion.vector.ShapeDoc

/**
 * Operasi murni atas daftar layer (indeks 0 = belakang). Tidak ada state: mudah diuji dan dipakai untuk undo/redo.
 * [mediaDurationUs] = durasi media sumber; 0 berarti gambar (tanpa batas durasi).
 */
object TimelineOps {
    const val MIN_DURATION_US = 100_000L
    const val DEFAULT_IMAGE_US = 5_000_000L

    fun totalDuration(layers: List<LayerDoc>): Long = layers.maxOfOrNull { it.endUs } ?: 0L

    fun add(layers: List<LayerDoc>, newId: String, media: MediaRef, atUs: Long): List<LayerDoc> {
        val dur = if (media.kind == MediaRef.VIDEO) media.durationUs.coerceAtLeast(MIN_DURATION_US) else DEFAULT_IMAGE_US
        return layers + LayerDoc(newId, media.id, media.name, atUs.coerceAtLeast(0), 0, dur)
    }

    /** Menambah layer bentuk (tanpa media sumber). Durasinya bebas, seperti gambar. */
    fun addShape(layers: List<LayerDoc>, newId: String, name: String, shape: ShapeDoc, atUs: Long, durationUs: Long = DEFAULT_IMAGE_US): List<LayerDoc> =
        layers + LayerDoc(id = newId, name = name, startUs = atUs.coerceAtLeast(0), inUs = 0, durationUs = durationUs.coerceAtLeast(MIN_DURATION_US), shape = shape)

    /** Menambah layer teks (tanpa media sumber). Durasinya bebas, seperti gambar; namanya diambil dari isi teks. */
    fun addText(layers: List<LayerDoc>, newId: String, text: TextDoc, atUs: Long, durationUs: Long = DEFAULT_IMAGE_US): List<LayerDoc> =
        layers + LayerDoc(id = newId, name = text.autoName(), startUs = atUs.coerceAtLeast(0), inUs = 0, durationUs = durationUs.coerceAtLeast(MIN_DURATION_US), text = text)

    fun move(layers: List<LayerDoc>, id: String, newStartUs: Long): List<LayerDoc> =
        update(layers, id) {
            val s = newStartUs.coerceAtLeast(0)
            val d = s - it.startUs
            it.copy(startUs = s, transform = it.transform.shifted(d), effects = it.effects.map { e -> e.shifted(d) }) // keyframe ikut bergeser
        }

    fun trimStart(layers: List<LayerDoc>, id: String, newStartUs: Long, mediaDurationUs: Long): List<LayerDoc> =
        update(layers, id) { l ->
            val isImage = mediaDurationUs <= 0
            val maxStart = l.endUs - MIN_DURATION_US
            val minStart = if (isImage) 0L else maxOf(0L, l.startUs - l.inUs) // video: tidak boleh melewati awal media
            val s = newStartUs.coerceIn(minStart, maxOf(minStart, maxStart))
            val delta = s - l.startUs
            l.copy(startUs = s, inUs = if (isImage) 0 else l.inUs + delta, durationUs = l.durationUs - delta)
        }

    fun trimEnd(layers: List<LayerDoc>, id: String, newEndUs: Long, mediaDurationUs: Long): List<LayerDoc> =
        update(layers, id) { l ->
            val minEnd = l.startUs + MIN_DURATION_US
            val maxEnd = if (mediaDurationUs <= 0) Long.MAX_VALUE / 4 else l.startUs + (mediaDurationUs - l.inUs)
            val e = newEndUs.coerceIn(minEnd, maxOf(minEnd, maxEnd))
            l.copy(durationUs = e - l.startUs)
        }

    /** Memisah layer di [atUs] menjadi dua. Null jika titik di luar layer atau salah satu bagian terlalu pendek. */
    fun split(layers: List<LayerDoc>, id: String, atUs: Long, newId: String): List<LayerDoc>? {
        val i = layers.indexOfFirst { it.id == id }
        if (i < 0) return null
        val l = layers[i]
        if (atUs - l.startUs < MIN_DURATION_US || l.endUs - atUs < MIN_DURATION_US) return null
        val first = l.copy(durationUs = atUs - l.startUs)
        val second = l.copy(id = newId, startUs = atUs, inUs = l.inUs + (atUs - l.startUs), durationUs = l.endUs - atUs)
        return layers.toMutableList().apply { this[i] = first; add(i + 1, second) }
    }

    fun duplicate(layers: List<LayerDoc>, id: String, newId: String): List<LayerDoc>? {
        val i = layers.indexOfFirst { it.id == id }
        if (i < 0) return null
        return layers.toMutableList().apply { add(i + 1, layers[i].copy(id = newId)) }
    }

    fun delete(layers: List<LayerDoc>, id: String): List<LayerDoc> = layers.filter { it.id != id }

    /** Naik = lebih ke depan (indeks lebih besar). */
    fun moveUp(layers: List<LayerDoc>, id: String): List<LayerDoc> = swap(layers, id, +1)
    fun moveDown(layers: List<LayerDoc>, id: String): List<LayerDoc> = swap(layers, id, -1)

    private fun swap(layers: List<LayerDoc>, id: String, dir: Int): List<LayerDoc> {
        val i = layers.indexOfFirst { it.id == id }
        val j = i + dir
        if (i < 0 || j !in layers.indices) return layers
        return layers.toMutableList().apply { val t = this[i]; this[i] = this[j]; this[j] = t }
    }

    private fun update(layers: List<LayerDoc>, id: String, f: (LayerDoc) -> LayerDoc): List<LayerDoc> =
        layers.map { if (it.id == id) f(it) else it }
}
