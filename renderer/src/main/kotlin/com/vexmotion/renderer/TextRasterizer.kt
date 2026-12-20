package com.vexmotion.renderer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import com.vexmotion.text.TextDoc
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * Menggambar [TextDoc] ke bitmap ARGB (premultiplied) dan menghasilkan [ShapeRaster] yang sama dengan layer bentuk, sehingga
 * layer teks memakai jalur tekstur 2D yang sama: posisi/skala/rotasi/anchor/opasitas dikerjakan GPU tanpa rasterisasi ulang.
 * Resolusi: hingga 2x piksel kanvas, dibatasi [MAX_DIM] di sisi terpanjang. Teks yang diperbesar jauh lewat keyframe skala
 * akan tampak lembut di preview; render ekspor (Tahap 14) akan merasterisasi ulang pada skala yang sesuai.
 */
internal object TextRasterizer {
    private const val MAX_SCALE = 2f
    private const val MAX_DIM = 2048

    /** Null bila tidak ada yang tergambar: teks kosong, atau isi dan garis tepi sama-sama mati. */
    fun render(t: TextDoc): ShapeRaster? {
        if (!t.fill && !t.hasStroke) return null
        val blk = TextLayoutEngine.build(t) ?: return null
        val b = t.renderBounds(blk.width.toFloat(), blk.height.toFloat())
        val w = max(b[2] - b[0], 1f)
        val h = max(b[3] - b[1], 1f)
        val scale = min(MAX_SCALE, MAX_DIM / max(w, h))
        val bw = ceil(w * scale).toInt().coerceIn(1, MAX_DIM)
        val bh = ceil(h * scale).toInt().coerceIn(1, MAX_DIM)
        // ukuran satuan dihitung ulang dari piksel bulat supaya persis menutupi bitmap (tanpa skala tak seragam)
        val sx = bw / w
        val sy = bh / h
        val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.scale(sx, sy)
        c.translate(-b[0], -b[1])
        c.translate(-blk.width / 2f, -blk.height / 2f) // blok berpusat di (0,0) pada ruang lokal
        val p = blk.paint
        if (t.fill) {
            p.style = Paint.Style.FILL
            p.color = t.fillColor
            blk.layout.draw(c)
        }
        if (t.hasStroke) { // di atas isi, bersambungan bulat (sambungan runcing menghasilkan duri pada huruf)
            p.style = Paint.Style.STROKE
            p.color = t.strokeColor
            p.strokeWidth = t.strokeWidth
            p.strokeJoin = Paint.Join.ROUND
            p.strokeCap = Paint.Cap.ROUND
            blk.layout.draw(c)
        }
        val wUnits = bw / sx
        val hUnits = bh / sy
        return ShapeRaster(bmp, b[0] + wUnits / 2f, b[1] + hUnits / 2f, wUnits, hUnits)
    }
}
