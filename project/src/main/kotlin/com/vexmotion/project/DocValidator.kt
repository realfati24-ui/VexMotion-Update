package com.vexmotion.project

import com.vexmotion.effects.EffectDoc
import com.vexmotion.vector.MaskDoc

/** Pemeriksaan isi dokumen proyek setelah dibaca dari berkas. Murni (tanpa serialisasi) agar mudah diuji. */
internal object DocValidator {
    private val ID_OK = Regex("^[A-Za-z0-9-]{1,64}$")

    fun isSafeId(id: String) = ID_OK.matches(id)

    /** Melempar [InvalidVexFile] bila ada yang tidak valid. */
    fun check(doc: ProjectDoc) {
        if (doc.format != ProjectDoc.FORMAT) throw InvalidVexFile("Berkas ini bukan proyek VEXMOTION yang valid.")
        if (doc.formatVersion > ProjectDoc.CURRENT_VERSION)
            throw InvalidVexFile("Proyek ini dibuat dengan VEXMOTION versi lebih baru. Perbarui aplikasi untuk membukanya.")
        if (doc.width !in 16..8192 || doc.height !in 16..8192 || doc.fpsNum !in 1..240000 || doc.fpsDen !in 1..10000 || !isSafeId(doc.id))
            throw InvalidVexFile("Pengaturan proyek di berkas ini tidak valid.")
        val mediaOk = doc.media.all { m ->
            isSafeId(m.id) && MediaRef.isSafeFileName(m.fileName) &&
                (m.kind == MediaRef.VIDEO || m.kind == MediaRef.IMAGE) &&
                m.width > 0 && m.height > 0 && m.fpsNum in 1..240000 && m.fpsDen in 1..10000
        }
        if (!mediaOk) throw InvalidVexFile("Daftar media di berkas ini tidak valid.")
        val mediaIds = doc.media.map { it.id }.toSet()
        val layersOk = doc.layers.all { l ->
            val shape = l.shape
            val text = l.text
            val sourceOk = when {
                shape != null && text != null -> false // satu layer tidak boleh bentuk sekaligus teks
                shape != null -> shape.isValid() && l.mediaId.isEmpty() && l.inUs == 0L
                text != null -> text.isValid() && l.mediaId.isEmpty() && l.inUs == 0L
                else -> l.mediaId in mediaIds
            }
            isSafeId(l.id) && sourceOk && MaskDoc.listIsValid(l.masks) && l.masks.all { isSafeId(it.id) } &&
            EffectDoc.listIsValid(l.effects) && l.startUs >= 0 && l.inUs >= 0 && l.durationUs > 0 && l.transform.isValid()
        }
        if (!layersOk) throw InvalidVexFile("Daftar layer di berkas ini tidak valid.")
    }
}
