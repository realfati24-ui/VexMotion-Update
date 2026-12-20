package com.vexmotion.project

import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class InvalidVexFile(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Baca/tulis format .vex (JSON berversi). */
object VexCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }
    private val ID_OK = Regex("^[A-Za-z0-9-]{1,64}$")

    fun isSafeId(id: String) = ID_OK.matches(id)

    fun encode(doc: ProjectDoc): String = json.encodeToString(doc)

    fun decode(text: String): ProjectDoc {
        val doc = try {
            json.decodeFromString<ProjectDoc>(text)
        } catch (e: IllegalArgumentException) { // termasuk SerializationException
            throw InvalidVexFile("Berkas ini bukan proyek VEXMOTION yang valid.", e)
        }
        if (doc.format != ProjectDoc.FORMAT) throw InvalidVexFile("Berkas ini bukan proyek VEXMOTION yang valid.")
        if (doc.formatVersion > ProjectDoc.CURRENT_VERSION)
            throw InvalidVexFile("Proyek ini dibuat dengan VEXMOTION versi lebih baru. Perbarui aplikasi untuk membukanya.")
        if (doc.width !in 16..8192 || doc.height !in 16..8192 || doc.fpsNum !in 1..240000 || doc.fpsDen !in 1..10000 || !isSafeId(doc.id))
            throw InvalidVexFile("Pengaturan proyek di berkas ini tidak valid.")
        val mediaOk = doc.media.all { m ->
            VexCodec.isSafeId(m.id) && MediaRef.isSafeFileName(m.fileName) &&
                (m.kind == MediaRef.VIDEO || m.kind == MediaRef.IMAGE) &&
                m.width > 0 && m.height > 0 && m.fpsNum in 1..240000 && m.fpsDen in 1..10000
        }
        if (!mediaOk) throw InvalidVexFile("Daftar media di berkas ini tidak valid.")
        val mediaIds = doc.media.map { it.id }.toSet()
        val layersOk = doc.layers.all { l ->
            VexCodec.isSafeId(l.id) && l.mediaId in mediaIds &&
                l.startUs >= 0 && l.inUs >= 0 && l.durationUs > 0 && l.transform.isValid()
        }
        if (!layersOk) throw InvalidVexFile("Daftar layer di berkas ini tidak valid.")
        return doc
    }
}
