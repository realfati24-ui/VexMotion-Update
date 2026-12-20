package com.vexmotion.timeline

import com.vexmotion.project.LayerDoc
import com.vexmotion.text.TextAlign
import com.vexmotion.text.TextDoc

/**
 * Operasi murni atas isi layer teks. Seperti [ShapeOps], semuanya idempoten terhadap daftar layer dasar, jadi cocok dipakai
 * di dalam gestur (dragMove menerapkan operasi pada daftar layer awal gestur) dan menghasilkan satu entri riwayat per gestur.
 * Nilai di luar rentang dipotong ke rentang yang sah, sehingga hasilnya selalu lolos [TextDoc.isValid]. Layer yang bukan
 * layer teks dibiarkan.
 */
object TextOps {
    fun edit(layers: List<LayerDoc>, id: String, f: (TextDoc) -> TextDoc): List<LayerDoc> =
        layers.map { l -> if (l.id == id && l.text != null) l.copy(text = f(l.text!!)) else l }

    /**
     * Mengganti isi teks (dibersihkan lewat [TextDoc.sanitize]). Nama layer ikut berubah hanya bila masih nama otomatis
     * dari teks lama; nama yang sudah diganti pengguna tidak disentuh.
     */
    fun setText(layers: List<LayerDoc>, id: String, raw: String): List<LayerDoc> =
        layers.map { l ->
            val old = l.text
            if (l.id != id || old == null) l else {
                val new = old.copy(text = TextDoc.sanitize(raw))
                l.copy(text = new, name = if (l.name == old.autoName()) new.autoName() else l.name)
            }
        }

    fun setFont(layers: List<LayerDoc>, id: String, family: String): List<LayerDoc> =
        edit(layers, id) { it.copy(fontFamily = family) }

    fun setStyle(layers: List<LayerDoc>, id: String, bold: Boolean, italic: Boolean): List<LayerDoc> =
        edit(layers, id) { it.copy(bold = bold, italic = italic) }

    fun setSize(layers: List<LayerDoc>, id: String, sizePx: Float): List<LayerDoc> =
        edit(layers, id) { it.copy(sizePx = clamp(sizePx, TextDoc.MIN_SIZE, TextDoc.MAX_SIZE, it.sizePx)) }

    fun setFill(layers: List<LayerDoc>, id: String, enabled: Boolean, color: Int? = null): List<LayerDoc> =
        edit(layers, id) { it.copy(fill = enabled, fillColor = color ?: it.fillColor) }

    /** Lebar garis tepi 0 = tanpa garis. [color] null = warna tetap. */
    fun setStroke(layers: List<LayerDoc>, id: String, width: Float, color: Int? = null): List<LayerDoc> =
        edit(layers, id) { it.copy(strokeWidth = clamp(width, 0f, TextDoc.MAX_STROKE, it.strokeWidth), strokeColor = color ?: it.strokeColor) }

    fun setAlign(layers: List<LayerDoc>, id: String, align: TextAlign): List<LayerDoc> =
        edit(layers, id) { it.copy(align = align) }

    fun setLineSpacing(layers: List<LayerDoc>, id: String, factor: Float): List<LayerDoc> =
        edit(layers, id) { it.copy(lineSpacing = clamp(factor, TextDoc.MIN_LINE_SPACING, TextDoc.MAX_LINE_SPACING, it.lineSpacing)) }

    fun setLetterSpacing(layers: List<LayerDoc>, id: String, em: Float): List<LayerDoc> =
        edit(layers, id) { it.copy(letterSpacing = clamp(em, TextDoc.MIN_LETTER_SPACING, TextDoc.MAX_LETTER_SPACING, it.letterSpacing)) }

    /** [width] 0 (atau negatif) = lebar otomatis tanpa bungkus; nilai lain dipotong ke [TextDoc.MIN_BOX]..[TextDoc.MAX_BOX]. */
    fun setBoxWidth(layers: List<LayerDoc>, id: String, width: Float): List<LayerDoc> =
        edit(layers, id) { it.copy(boxWidth = if (!width.isFinite()) it.boxWidth else if (width <= 0f) 0f else width.coerceIn(TextDoc.MIN_BOX, TextDoc.MAX_BOX)) }

    private fun clamp(v: Float, lo: Float, hi: Float, fallback: Float): Float = if (v.isFinite()) v.coerceIn(lo, hi) else fallback
}
