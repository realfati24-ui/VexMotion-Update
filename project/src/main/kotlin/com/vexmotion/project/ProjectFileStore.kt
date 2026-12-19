package com.vexmotion.project

import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Penyimpanan berkas {id}.vex. Penulisan atomik: tulis ke .tmp, sync, lalu rename. */
class ProjectFileStore(private val dir: File) {
    init { dir.mkdirs() }

    private fun file(id: String): File {
        require(VexCodec.isSafeId(id)) { "ID proyek tidak valid" }
        return File(dir, "$id.vex")
    }

    fun write(doc: ProjectDoc) {
        val target = file(doc.id)
        val tmp = File(dir, "${doc.id}.vex.tmp")
        FileOutputStream(tmp).use {
            it.write(VexCodec.encode(doc).toByteArray(Charsets.UTF_8))
            it.fd.sync()
        }
        try {
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (e: AtomicMoveNotSupportedException) {
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    fun read(id: String): ProjectDoc = VexCodec.decode(file(id).readText(Charsets.UTF_8))

    fun delete(id: String): Boolean = file(id).delete()

    fun listIds(): List<String> =
        dir.listFiles { f -> f.isFile && f.name.endsWith(".vex") }
            ?.map { it.name.removeSuffix(".vex") }
            ?.filter { VexCodec.isSafeId(it) }
            .orEmpty()

    /** Menghapus sisa penulisan yang terputus (mis. aplikasi crash saat menyimpan). */
    fun cleanTemp() {
        dir.listFiles { f -> f.name.endsWith(".tmp") }?.forEach { it.delete() }
    }
}
