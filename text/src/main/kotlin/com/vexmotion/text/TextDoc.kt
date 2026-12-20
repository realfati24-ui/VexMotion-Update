package com.vexmotion.text

import kotlinx.serialization.Serializable

@Serializable
enum class TextAlign { LEFT, CENTER, RIGHT }

/** Keluarga font sistem Android yang ditawarkan editor. Font yang tidak ada di perangkat otomatis jatuh ke font bawaan. */
object TextFonts {
    class Font(val id: String, val label: String)

    const val DEFAULT = "sans-serif"

    val ALL: List<Font> = listOf(
        Font("sans-serif", "Sans"),
        Font("sans-serif-medium", "Sans medium"),
        Font("sans-serif-condensed", "Sans sempit"),
        Font("sans-serif-black", "Sans hitam"),
        Font("serif", "Serif"),
        Font("monospace", "Monospace"),
        Font("cursive", "Cursive"),
        Font("casual", "Kasual"),
    )

    fun label(id: String): String = ALL.firstOrNull { it.id == id }?.label ?: id
}

/**
 * Isi sebuah layer teks. Satu layer = satu blok teks dengan satu gaya (gaya campuran di dalam satu layer belum ada).
 *
 * Ruang lokal: blok teks berpusat di (0,0), jadi posisi, skala, rotasi, anchor, dan opasitas layer (Transform) berlaku
 * seperti pada layer media dan bentuk. Lebar blok = lebar baris terpanjang ([boxWidth] = 0) atau [boxWidth] bila > 0
 * (teks dibungkus per kata). Satuan ukuran: piksel kanvas. [letterSpacing] dalam em. [lineSpacing] = pengali tinggi baris.
 * Warna ARGB (Int). [strokeWidth] 0 = tanpa garis tepi; garis tepi digambar di atas isi, bersambungan bulat.
 */
@Serializable
data class TextDoc(
    val text: String = DEFAULT_TEXT,
    val fontFamily: String = TextFonts.DEFAULT,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val sizePx: Float = 96f,
    val fill: Boolean = true,
    val fillColor: Int = DEFAULT_FILL,
    val strokeWidth: Float = 0f,
    val strokeColor: Int = DEFAULT_STROKE,
    val align: TextAlign = TextAlign.CENTER,
    val lineSpacing: Float = 1f,
    val letterSpacing: Float = 0f,
    val boxWidth: Float = 0f,
) {
    val hasStroke: Boolean get() = strokeWidth > 0f
    val isBlank: Boolean get() = text.isBlank()
    val wrapped: Boolean get() = boxWidth > 0f
    val lineCount: Int get() = text.count { it == '\n' } + 1

    fun isValid(): Boolean =
        text.length <= MAX_CHARS && lineCount <= MAX_LINES && text.none { isBadChar(it) } &&
            fontFamily.length in 1..64 && FONT_OK.matches(fontFamily) &&
            sizePx.isFinite() && sizePx in MIN_SIZE..MAX_SIZE &&
            strokeWidth.isFinite() && strokeWidth in 0f..MAX_STROKE &&
            lineSpacing.isFinite() && lineSpacing in MIN_LINE_SPACING..MAX_LINE_SPACING &&
            letterSpacing.isFinite() && letterSpacing in MIN_LETTER_SPACING..MAX_LETTER_SPACING &&
            boxWidth.isFinite() && (boxWidth == 0f || boxWidth in MIN_BOX..MAX_BOX)

    /** Nama bawaan layer: baris pertama yang tidak kosong (maks 24 karakter), atau "Teks". */
    fun autoName(): String =
        text.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }?.take(NAME_MAX)?.trimEnd() ?: DEFAULT_NAME

    /**
     * Kotak gambar [minX, minY, maxX, maxY] dalam ruang lokal untuk blok teks berukuran [blockW] x [blockH] (hasil ukur
     * tata letak): blok berpusat di (0,0) ditambah separuh garis tepi, ruang untuk miring/ujung huruf yang menjorok,
     * dan 1 piksel untuk antialias.
     */
    fun renderBounds(blockW: Float, blockH: Float): FloatArray {
        val stroke = if (hasStroke) strokeWidth / 2f else 0f
        val padX = stroke + 1f + sizePx * (if (italic) OVERHANG_ITALIC else OVERHANG)
        val padY = stroke + 1f + sizePx * OVERHANG
        return floatArrayOf(-blockW / 2f - padX, -blockH / 2f - padY, blockW / 2f + padX, blockH / 2f + padY)
    }

    companion object {
        const val DEFAULT_TEXT = "Teks baru"
        const val DEFAULT_NAME = "Teks"
        const val NAME_MAX = 24
        const val MAX_CHARS = 2000
        const val MAX_LINES = 100
        const val MIN_SIZE = 1f
        const val MAX_SIZE = 2000f
        const val MAX_STROKE = 200f
        const val MIN_LINE_SPACING = 0.5f
        const val MAX_LINE_SPACING = 3f
        const val MIN_LETTER_SPACING = -0.5f
        const val MAX_LETTER_SPACING = 2f
        const val MIN_BOX = 20f
        const val MAX_BOX = 8192f
        const val DEFAULT_FILL: Int = 0xFFFFFFFF.toInt()
        const val DEFAULT_STROKE: Int = 0xFF000000.toInt()
        private const val OVERHANG = 0.05f
        private const val OVERHANG_ITALIC = 0.15f
        private val FONT_OK = Regex("^[A-Za-z0-9._ -]+$")

        /** Karakter kendali selain baris baru tidak boleh ada di teks. */
        private fun isBadChar(c: Char) = c != '\n' && (c < ' ' || c == '\u007F')

        /**
         * Membersihkan teks mentah dari kolom input: CRLF/CR menjadi baris baru, tab menjadi empat spasi, karakter kendali
         * dibuang, lalu dipotong ke [MAX_CHARS] karakter dan [MAX_LINES] baris. Hasilnya selalu lolos pemeriksaan teks.
         */
        fun sanitize(raw: String): String {
            val sb = StringBuilder(minOf(raw.length, MAX_CHARS))
            var lines = 1
            var i = 0
            while (i < raw.length && sb.length < MAX_CHARS) {
                val c = raw[i]
                when {
                    c == '\r' -> {
                        if (i + 1 < raw.length && raw[i + 1] == '\n') i++
                        if (lines >= MAX_LINES) break
                        lines++; sb.append('\n')
                    }
                    c == '\n' -> {
                        if (lines >= MAX_LINES) break
                        lines++; sb.append('\n')
                    }
                    c == '\t' -> repeat(4) { if (sb.length < MAX_CHARS) sb.append(' ') }
                    isBadChar(c) -> Unit
                    else -> sb.append(c)
                }
                i++
            }
            return sb.toString()
        }
    }
}
