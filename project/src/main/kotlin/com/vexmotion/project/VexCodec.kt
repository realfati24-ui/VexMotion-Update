package com.vexmotion.project

import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Baca/tulis format .vex (JSON berversi). */
object VexCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }
    fun isSafeId(id: String) = DocValidator.isSafeId(id)

    fun encode(doc: ProjectDoc): String = json.encodeToString(doc)

    fun decode(text: String): ProjectDoc {
        val doc = try {
            json.decodeFromString<ProjectDoc>(text)
        } catch (e: IllegalArgumentException) { // termasuk SerializationException
            throw InvalidVexFile("Berkas ini bukan proyek VEXMOTION yang valid.", e)
        }
        DocValidator.check(doc)
        return doc
    }
}
