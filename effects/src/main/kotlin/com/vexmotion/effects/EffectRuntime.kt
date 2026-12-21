package com.vexmotion.effects

/**
 * Nilai sebuah efek pada satu waktu, siap dikirim ke renderer: semua parameter sudah dievaluasi (keyframe), dipotong ke
 * rentangnya, dan lengkap (tanpa parameter yang hilang). Data class supaya perubahan terdeteksi lewat kesamaan.
 */
data class EffectRun(
    val type: String,
    val values: Map<String, Float>,
    val colors: Map<String, Int>,
    val padding: Float,
    val timeSec: Float,
)

object EffectRuntime {
    /** Batas total ruang tambahan sebuah layer (satuan kanvas), supaya tekstur kerja tetap terkendali. */
    const val MAX_PADDING = 400f

    /** Null bila efek mati atau bertipe tidak dikenal. [layerStartUs] = awal layer (untuk `uTime`). */
    fun evaluate(doc: EffectDoc, timeUs: Long, layerStartUs: Long): EffectRun? {
        if (!doc.enabled) return null
        val def = EffectRegistry.get(doc.type) ?: return null
        val values = HashMap<String, Float>(def.params.size * 2)
        for (p in def.params) values[p.id] = p.clamp(doc.param(p).valueAt(timeUs))
        val colors = HashMap<String, Int>(def.colors.size * 2)
        for (c in def.colors) colors[c.id] = doc.color(c)
        val pad = def.padding(values).let { if (it.isFinite()) it.coerceIn(0f, MAX_PADDING) else 0f }
        val t = if (def.usesTime) ((timeUs - layerStartUs).coerceAtLeast(0L) / 1_000_000f) else 0f
        return EffectRun(doc.type, values, colors, pad, t)
    }

    /** Efek aktif dan dikenal, sesuai urutan daftar (efek pertama diterapkan lebih dulu). */
    fun evaluateAll(docs: List<EffectDoc>, timeUs: Long, layerStartUs: Long): List<EffectRun> =
        docs.mapNotNull { evaluate(it, timeUs, layerStartUs) }

    /** Ruang tambahan total di sekeliling layer untuk rantai efek ini (efek berurutan menumpuk), dibatasi [MAX_PADDING]. */
    fun totalPadding(runs: List<EffectRun>): Float = runs.sumOf { it.padding.toDouble() }.toFloat().coerceIn(0f, MAX_PADDING)
}

/**
 * Satu lintasan render yang terjadwal: efek ke-[effectIndex], lintasan ke-[passIndex], membaca buffer [src] dan menulis ke
 * [dst]. [orig] = buffer berisi isi layer sebelum efek ini (hanya untuk efek `needsOriginal`, -1 bila tidak dipakai); buffer
 * itu tidak ditulis selama efeknya berjalan.
 */
data class PassStep(val effectIndex: Int, val passIndex: Int, val src: Int, val dst: Int, val orig: Int = -1)

/**
 * Penjadwal lintasan efek. Isi layer awal ada di buffer 0; tiap lintasan membaca buffer hasil sebelumnya dan menulis ke
 * buffer lain, jadi tidak pernah membaca dan menulis tekstur yang sama. Tanpa efek `needsOriginal` hanya buffer 0 dan 1 yang
 * dipakai (bergantian, ping-pong); efek yang butuh gambar aslinya memakai buffer ketiga supaya masukannya tidak tertimpa.
 */
object PassPlanner {
    const val MAX_BUFFERS = 3

    /** [needsOrig] sejajar dengan [passCounts]; yang tidak tercantum dianggap false. */
    fun plan(passCounts: List<Int>, needsOrig: List<Boolean> = emptyList()): List<PassStep> {
        val steps = ArrayList<PassStep>()
        var cur = 0
        passCounts.forEachIndexed { e, n ->
            val orig = if (n > 0 && needsOrig.getOrElse(e) { false }) cur else -1
            for (p in 0 until n) {
                var dst = 0
                while (dst == cur || dst == orig) dst++
                steps += PassStep(e, p, cur, dst, orig)
                cur = dst
            }
        }
        return steps
    }

    /** Indeks buffer yang berisi hasil akhir (0 bila tidak ada lintasan). */
    fun finalBuffer(steps: List<PassStep>): Int = steps.lastOrNull()?.dst ?: 0

    /** Jumlah buffer yang dibutuhkan jadwal ini: 2 bila ada lintasan, 3 bila ada efek yang butuh gambar aslinya. */
    fun buffersNeeded(steps: List<PassStep>): Int = when {
        steps.isEmpty() -> 1
        steps.any { it.orig >= 0 } -> 3
        else -> 2
    }
}
