package com.vexmotion.renderer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import com.vexmotion.vector.ShapeDoc
import com.vexmotion.vector.StrokeCap
import com.vexmotion.vector.StrokeJoin
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * Hasil rasterisasi bentuk. Bitmap menutupi persegi panjang berukuran [wUnits] x [hUnits] (piksel kanvas) yang pusatnya
 * berada di ([offX],[offY]) pada ruang lokal layer.
 */
internal class ShapeRaster(val bitmap: Bitmap, val offX: Float, val offY: Float, val wUnits: Float, val hUnits: Float)

/**
 * Menggambar [ShapeDoc] ke bitmap ARGB (premultiplied) dengan Canvas/Skia, lalu bitmap diunggah sebagai tekstur biasa.
 * Resolusi: hingga 2x piksel kanvas, dibatasi [MAX_DIM] di sisi terpanjang. Bentuk yang diperbesar jauh melampaui itu lewat
 * keyframe skala akan tampak lembut; render ekspor (Tahap 14) akan merasterisasi ulang pada skala yang sesuai.
 */
internal object ShapeRasterizer {
    private const val MAX_SCALE = 2f
    private const val MAX_DIM = 1536

    fun render(s: ShapeDoc): ShapeRaster? {
        val b = s.renderBounds() ?: return null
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
        val p = toAndroidPath(s)
        if (s.fill) {
            c.drawPath(p, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = s.fillColor })
        }
        if (s.hasStroke) {
            c.drawPath(p, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                color = s.strokeColor
                strokeWidth = s.strokeWidth
                strokeMiter = ShapeDoc.MITER_LIMIT
                strokeCap = when (s.cap) { StrokeCap.BUTT -> Paint.Cap.BUTT; StrokeCap.ROUND -> Paint.Cap.ROUND; StrokeCap.SQUARE -> Paint.Cap.SQUARE }
                strokeJoin = when (s.join) { StrokeJoin.MITER -> Paint.Join.MITER; StrokeJoin.ROUND -> Paint.Join.ROUND; StrokeJoin.BEVEL -> Paint.Join.BEVEL }
            })
        }
        val wUnits = bw / sx
        val hUnits = bh / sy
        return ShapeRaster(bmp, b[0] + wUnits / 2f, b[1] + hUnits / 2f, wUnits, hUnits)
    }

    private fun toAndroidPath(s: ShapeDoc): Path {
        val path = Path()
        val nodes = s.path.nodes
        if (nodes.isEmpty()) return path
        path.moveTo(nodes[0].x, nodes[0].y)
        for (i in 0 until s.path.segmentCount) {
            val c = s.path.segment(i) // segmen yang sama dengan yang dipakai pen tool, jadi tampilan dan penyuntingan selalu cocok
            path.cubicTo(c.x1, c.y1, c.x2, c.y2, c.x3, c.y3)
        }
        if (s.path.closed) path.close()
        return path
    }
}
