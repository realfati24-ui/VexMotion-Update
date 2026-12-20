package com.vexmotion.media

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import java.io.File
import java.io.FileOutputStream

object Thumbnails {
    /** Membuat thumbnail JPEG. Mengembalikan false jika gagal. */
    fun create(file: File, kind: MediaKind, durationUs: Long, out: File, maxSide: Int = 320): Boolean {
        val bmp = when (kind) {
            MediaKind.IMAGE -> ImageLoader.load(file, maxSide)
            MediaKind.VIDEO -> videoFrame(file, durationUs, maxSide)
        } ?: return false
        return try {
            out.parentFile?.mkdirs()
            FileOutputStream(out).use { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }
            true
        } catch (e: Exception) { false }
    }

    private fun videoFrame(file: File, durationUs: Long, maxSide: Int): Bitmap? {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(file.path)
            val f = r.getFrameAtTime(minOf(1_000_000L, durationUs / 2), MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: return null
            val s = minOf(1f, maxSide / maxOf(f.width, f.height).toFloat())
            if (s < 1f) Bitmap.createScaledBitmap(f, (f.width * s).toInt().coerceAtLeast(1), (f.height * s).toInt().coerceAtLeast(1), true) else f
        } catch (e: RuntimeException) { null } finally { r.release() }
    }
}
