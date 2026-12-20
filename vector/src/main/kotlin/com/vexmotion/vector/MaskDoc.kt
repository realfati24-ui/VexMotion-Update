package com.vexmotion.vector

import kotlinx.serialization.Serializable

/** Cara sebuah mask digabung dengan hasil mask sebelumnya (dihitung berurutan dari atas ke bawah daftar). */
@Serializable
enum class MaskMode { ADD, SUBTRACT, INTERSECT }

/**
 * Satu mask pada sebuah layer. [path] berada di ruang lokal layer (sama dengan path bentuk), jadi mask ikut posisi, skala,
 * rotasi, dan anchor layer. Path selalu diperlakukan tertutup saat dirender.
 *
 * [feather] = lebar kira-kira peralihan tepi dalam piksel kanvas (0 = tegas). [expansion] = piksel kanvas untuk memperluas
 * (positif) atau menyusutkan (negatif) mask. [opacity] 0..1 = kekuatan mask. [inverted] membalik daerah mask.
 * Mask dengan kurang dari [MIN_NODES] titik (sedang digambar) atau [enabled] = false tidak berpengaruh ([isActive]).
 * Nilai statis: path, feather, dan lainnya belum bisa dianimasikan dengan keyframe.
 */
@Serializable
data class MaskDoc(
    val id: String,
    val name: String = "Mask",
    val path: VectorPath = VectorPath(),
    val mode: MaskMode = MaskMode.ADD,
    val inverted: Boolean = false,
    val feather: Float = 0f,
    val opacity: Float = 1f,
    val expansion: Float = 0f,
    val enabled: Boolean = true,
) {
    val isActive: Boolean get() = enabled && path.nodes.size >= MIN_NODES

    fun isValid(): Boolean =
        path.isValid() && name.length <= MAX_NAME &&
            feather.isFinite() && feather in 0f..MAX_FEATHER &&
            opacity.isFinite() && opacity in 0f..1f &&
            expansion.isFinite() && expansion in -MAX_EXPANSION..MAX_EXPANSION

    companion object {
        const val MAX_MASKS = 8
        const val MIN_NODES = 3
        const val MAX_NAME = 40
        const val MAX_FEATHER = 500f
        const val MAX_EXPANSION = 500f

        /** True bila [masks] sah: jumlah, nilai tiap mask, dan id unik di dalam satu layer. */
        fun listIsValid(masks: List<MaskDoc>): Boolean =
            masks.size <= MAX_MASKS && masks.all { it.isValid() } && masks.map { it.id }.toSet().size == masks.size
    }
}

/**
 * Aturan penggabungan mask (nilai cakupan 0..1 per piksel). Rasterizer di renderer menjalankan aturan yang sama dengan
 * mode campur Canvas: ADD = SRC_OVER, SUBTRACT = DST_OUT, INTERSECT = DST_IN.
 *
 * Mulai dari cakupan 0 bila mask aktif pertama bertipe ADD, selain itu mulai dari 1 (layer terlihat penuh): satu mask
 * SUBTRACT berarti "layer kecuali area ini", satu mask INTERSECT berarti "hanya area ini".
 */
object MaskMath {
    fun initial(first: MaskMode): Float = if (first == MaskMode.ADD) 0f else 1f

    /** Cakupan efektif mask: [p] = cakupan bentuknya (setelah feather dan perluasan), lalu balik dan opasitas. */
    fun effective(p: Float, m: MaskDoc): Float {
        val s = if (m.inverted) 1f - p else p
        return if (m.mode == MaskMode.INTERSECT) (1f - m.opacity) + m.opacity * s else m.opacity * s
    }

    fun combine(c: Float, e: Float, mode: MaskMode): Float = when (mode) {
        MaskMode.ADD -> c + e - c * e
        MaskMode.SUBTRACT -> c * (1f - e)
        MaskMode.INTERSECT -> c * e
    }

    /** Cakupan akhir di satu piksel; [shapeCoverage] memberi cakupan bentuk tiap mask di piksel itu. Tanpa mask aktif = 1. */
    fun fold(masks: List<MaskDoc>, shapeCoverage: (MaskDoc) -> Float): Float {
        val active = masks.filter { it.isActive }
        if (active.isEmpty()) return 1f
        var c = initial(active.first().mode)
        for (m in active) c = combine(c, effective(shapeCoverage(m), m), m.mode)
        return c
    }
}
