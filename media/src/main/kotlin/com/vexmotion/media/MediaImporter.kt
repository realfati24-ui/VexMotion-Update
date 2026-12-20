package com.vexmotion.media

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import java.io.File
import java.util.UUID

data class ImportedFile(val file: File, val displayName: String, val mime: String?)

/** Menyalin media pilihan pengguna ke penyimpanan proyek agar tetap ada walau berkas aslinya dipindah/dihapus. */
object MediaImporter {
    private val EXT_OK = Regex("[a-z0-9]{1,5}")

    fun copy(context: Context, uri: Uri, destDir: File): ImportedFile {
        val cr = context.contentResolver
        val mime = cr.getType(uri)
        val name = displayName(context, uri) ?: "media"
        destDir.mkdirs()
        val dest = File(destDir, UUID.randomUUID().toString().take(12) + "." + extension(name, mime))
        try {
            val input = cr.openInputStream(uri) ?: throw UnsupportedMedia("Tidak bisa membuka berkas itu.")
            input.use { i -> dest.outputStream().use { o -> i.copyTo(o) } }
        } catch (e: UnsupportedMedia) {
            dest.delete(); throw e
        } catch (e: Exception) {
            dest.delete(); throw UnsupportedMedia("Gagal menyalin berkas: ${e.message}")
        }
        return ImportedFile(dest, name.take(120), mime)
    }

    private fun displayName(context: Context, uri: Uri): String? =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }

    private fun extension(name: String, mime: String?): String {
        val fromName = name.substringAfterLast('.', "").lowercase()
        if (EXT_OK.matches(fromName)) return fromName
        val fromMime = mime?.let { MimeTypeMap.getSingleton().getExtensionFromMimeType(it) }
        return fromMime?.takeIf { EXT_OK.matches(it) } ?: "bin"
    }
}
