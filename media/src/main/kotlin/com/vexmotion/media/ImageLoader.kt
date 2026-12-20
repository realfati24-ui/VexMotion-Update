package com.vexmotion.media

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import java.io.File

object ImageLoader {
    /** Ukuran piksel mentah (tanpa rotasi EXIF), atau null jika bukan gambar. */
    fun rawBounds(file: File): Pair<Int, Int>? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, o)
        return if (o.outWidth > 0 && o.outHeight > 0) o.outWidth to o.outHeight else null
    }

    fun exifRotation(file: File): Int = try {
        when (ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90
            ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270 -> 270
            else -> 0
        }
    } catch (e: Exception) { 0 }

    /** Memuat gambar, memutar sesuai EXIF, dan mengecilkan agar sisi terpanjang <= [maxSide]. */
    fun load(file: File, maxSide: Int): Bitmap? {
        val (w, h) = rawBounds(file) ?: return null
        var sample = 1
        while (maxOf(w, h) / sample > maxSide * 2) sample *= 2
        var bmp = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val rot = exifRotation(file)
        val scale = minOf(1f, maxSide / maxOf(bmp.width, bmp.height).toFloat())
        if (rot != 0 || scale < 1f) {
            val m = Matrix()
            if (rot != 0) m.postRotate(rot.toFloat())
            if (scale < 1f) m.postScale(scale, scale)
            bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
        }
        return bmp
    }
}
