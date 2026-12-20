package com.vexmotion.renderer

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import com.vexmotion.vector.MaskDoc
import com.vexmotion.vector.MaskMode
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Menggabungkan semua mask aktif sebuah layer menjadi satu bitmap cakupan (kanal alfa; putih berisi alfa). Bitmap menutupi
 * persegi gambar layer ([qw] x [qh] satuan, berpusat di ([cx],[cy]) pada ruang lokal layer), baris pertama = tepi atas (y
 * lokal terkecil). Shader mengalikan warna layer dengan alfa ini, jadi mask ikut posisi/skala/rotasi/anchor layer tanpa
 * rasterisasi ulang. Aturan penggabungan sama dengan `MaskMath` (modul vector): ADD = SRC_OVER, SUBTRACT = DST_OUT,
 * INTERSECT = DST_IN. Resolusi hingga 2x satuan kanvas, maks [MAX_DIM] di sisi terpanjang; ekspor (Tahap 14) merasterisasi
 * ulang pada resolusi keluaran. Null bila tidak ada mask aktif.
 */
internal object MaskRasterizer {
    private const val MAX_SCALE = 2f
    private const val MAX_DIM = 1536
    private const val FEATHER_TO_BLUR = 0.7f // lebar peralihan BlurMaskFilter kira-kira 1,5x radius

    fun render(masks: List<MaskDoc>, cx: Float, cy: Float, qw: Float, qh: Float): Bitmap? {
        val active = masks.filter { it.isActive }
        if (active.isEmpty() || !(qw > 0f) || !(qh > 0f)) return null
        val scale = min(MAX_SCALE, MAX_DIM / max(qw, qh))
        val bw = ceil(qw * scale).toInt().coerceIn(1, MAX_DIM)
        val bh = ceil(qh * scale).toInt().coerceIn(1, MAX_DIM)
        val sx = bw / qw
        val sy = bh / qh
        // lokal -> piksel bitmap: (p - sudut kiri-atas) * skala
        val mat = Matrix()
        mat.setScale(sx, sy)
        mat.postTranslate(-(cx - qw / 2f) * sx, -(cy - qh / 2f) * sy)

        val acc = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        if (active.first().mode != MaskMode.ADD) acc.eraseColor(Color.WHITE) // layer terlihat penuh sebelum dikurangi/diiriskan
        val out = Canvas(acc)
        for (m in active) {
            val e = effect(m, bw, bh, mat, (sx + sy) / 2f)
            val p = Paint()
            p.xfermode = PorterDuffXfermode(
                when (m.mode) {
                    MaskMode.ADD -> PorterDuff.Mode.SRC_OVER
                    MaskMode.SUBTRACT -> PorterDuff.Mode.DST_OUT
                    MaskMode.INTERSECT -> PorterDuff.Mode.DST_IN
                },
            )
            out.drawBitmap(e, 0f, 0f, p)
            e.recycle()
        }
        return acc
    }

    /** Cakupan efektif satu mask (bentuk + feather + perluasan, lalu balik dan opasitas), sama dengan `MaskMath.effective`. */
    private fun effect(m: MaskDoc, bw: Int, bh: Int, mat: Matrix, devScale: Float): Bitmap {
        var cov = coverage(m, bw, bh, mat, devScale)
        if (m.inverted) {
            val inv = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
            inv.eraseColor(Color.WHITE)
            val p = Paint()
            p.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
            Canvas(inv).drawBitmap(cov, 0f, 0f, p)
            cov.recycle()
            cov = inv
        }
        if (m.opacity >= 0.999f) return cov
        val a = (m.opacity * 255f).roundToInt().coerceIn(0, 255)
        val res = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        val c = Canvas(res)
        val p = Paint()
        p.alpha = a
        if (m.mode == MaskMode.INTERSECT) {
            // irisan berkekuatan o: (1 - o) + o * S, jadi opasitas 0 = tidak berpengaruh
            res.eraseColor(Color.argb(255 - a, 255, 255, 255))
            p.xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
        }
        c.drawBitmap(cov, 0f, 0f, p)
        cov.recycle()
        return res
    }

    /** Cakupan bentuk saja. Semua ukuran (feather, perluasan) dalam piksel bitmap, jadi tidak bergantung pada matriks kanvas. */
    private fun coverage(m: MaskDoc, bw: Int, bh: Int, mat: Matrix, devScale: Float): Bitmap {
        val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val path = toPath(m)
        path.transform(mat)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = Color.WHITE
        if (m.feather > 0f) paint.maskFilter = BlurMaskFilter(max(m.feather * devScale * FEATHER_TO_BLUR, 0.5f), BlurMaskFilter.Blur.NORMAL)
        paint.style = Paint.Style.FILL
        c.drawPath(path, paint)
        val grow = m.expansion * devScale
        if (abs(grow) > 0.01f) {
            val edge = Paint(paint)
            edge.style = Paint.Style.STROKE
            edge.strokeWidth = 2f * abs(grow)
            edge.strokeJoin = Paint.Join.ROUND
            if (grow < 0f) edge.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) // menyusutkan: hapus pita di sepanjang tepi
            c.drawPath(path, edge)
        }
        return bmp
    }

    private fun toPath(m: MaskDoc): Path {
        val path = Path()
        val nodes = m.path.nodes
        if (nodes.isEmpty()) return path
        path.moveTo(nodes[0].x, nodes[0].y)
        // segmen yang sama dengan yang dipakai pen tool; path terbuka dengan >= 3 titik ditutup lurus ke titik awal
        for (i in 0 until m.path.segmentCount) {
            val c = m.path.segment(i)
            path.cubicTo(c.x1, c.y1, c.x2, c.y2, c.x3, c.y3)
        }
        path.close()
        return path
    }
}
