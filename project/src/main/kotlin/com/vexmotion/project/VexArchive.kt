package com.vexmotion.project

import java.io.File
import java.io.OutputStream
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** Kontainer .vex: zip berisi project.json dan media/{fileName}. Berkas .vex JSON lama tetap bisa dibaca. */
object VexArchive {
    const val JSON_ENTRY = "project.json"
    const val MEDIA_PREFIX = "media/"
    private const val MAX_JSON = 5L * 1024 * 1024

    fun isZip(file: File): Boolean = file.inputStream().use {
        val b = ByteArray(2)
        it.read(b) == 2 && b[0] == 'P'.code.toByte() && b[1] == 'K'.code.toByte()
    }

    fun write(doc: ProjectDoc, mediaDir: File, out: OutputStream) {
        val z = ZipOutputStream(out)
        z.setLevel(Deflater.NO_COMPRESSION) // media sudah terkompresi
        z.putNextEntry(ZipEntry(JSON_ENTRY))
        z.write(VexCodec.encode(doc).toByteArray(Charsets.UTF_8))
        z.closeEntry()
        for (m in doc.media) {
            val f = File(mediaDir, m.fileName)
            if (!f.isFile) continue
            z.putNextEntry(ZipEntry(MEDIA_PREFIX + m.fileName))
            f.inputStream().use { it.copyTo(z) }
            z.closeEntry()
        }
        z.finish()
        z.flush()
    }

    fun readDoc(zip: File): ProjectDoc = try {
        ZipFile(zip).use { z ->
            val e = z.getEntry(JSON_ENTRY) ?: throw InvalidVexFile("Arsip .vex tidak berisi project.json.")
            if (e.size > MAX_JSON) throw InvalidVexFile("project.json terlalu besar.")
            VexCodec.decode(z.getInputStream(e).use { it.readBytes().toString(Charsets.UTF_8) })
        }
    } catch (e: ZipException) {
        throw InvalidVexFile("Arsip .vex rusak.", e)
    }

    /** Mengekstrak media ke [destDir]. Mengembalikan dokumen yang hanya memuat media yang benar-benar ada di arsip. */
    fun extractMedia(zip: File, doc: ProjectDoc, destDir: File): ProjectDoc {
        destDir.mkdirs()
        val kept = ZipFile(zip).use { z ->
            doc.media.filter { m ->
                val e = z.getEntry(MEDIA_PREFIX + m.fileName)
                if (e == null) false else {
                    File(destDir, m.fileName).outputStream().use { o -> z.getInputStream(e).use { it.copyTo(o) } }
                    true
                }
            }
        }
        val keptIds = kept.map { it.id }.toSet()
        return doc.copy(media = kept, layers = doc.layers.filter { it.isGenerated || it.mediaId in keptIds }) // layer bentuk dan teks tidak butuh media
    }
}
