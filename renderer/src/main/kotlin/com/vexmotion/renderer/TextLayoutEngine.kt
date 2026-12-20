package com.vexmotion.renderer

import android.graphics.Paint
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.vexmotion.text.TextAlign
import com.vexmotion.text.TextDoc
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.ceil

/** Hasil tata letak satu blok teks: [layout] siap digambar dengan [paint]; [width] x [height] dalam piksel kanvas. */
internal class TextBlock(val layout: StaticLayout, val paint: TextPaint, val width: Int, val height: Int)

/**
 * Tata letak teks (Android [StaticLayout]). Dipakai bersama oleh rasterizer (menggambar) dan editor (bingkai layer terpilih),
 * sehingga yang dibingkai pasti sama dengan yang tergambar. Blok teks berpusat di (0,0) pada ruang lokal layer.
 * Aman dipanggil dari thread mana pun.
 *
 * Perataan Kiri/Kanan mengikuti arah tulisan paragraf (teks kanan-ke-kiri tampil dari kanan).
 */
object TextLayoutEngine {
    private val typefaces = ConcurrentHashMap<String, Typeface>()

    // Hanya bidang yang memengaruhi ukuran blok yang menjadi kunci, supaya menyeret warna/garis tepi tidak menyusun ulang.
    private val frames = object : LinkedHashMap<TextDoc, FloatArray?>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<TextDoc, FloatArray?>?): Boolean = size > FRAME_CACHE
    }

    /** Null bila teks kosong atau hanya spasi. Blok dibangun baru tiap panggilan (StaticLayout tidak untuk dibagi antar thread). */
    internal fun build(t: TextDoc): TextBlock? {
        if (t.isBlank) return null
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG)
        paint.textSize = t.sizePx
        paint.typeface = typeface(t)
        paint.letterSpacing = t.letterSpacing
        val len = t.text.length
        // lebar otomatis = baris terpanjang (+1 px supaya pembulatan tidak memicu pembungkusan tak sengaja)
        val width = if (t.wrapped) ceil(t.boxWidth).toInt().coerceAtLeast(1)
        else (ceil(Layout.getDesiredWidth(t.text, 0, len, paint)).toInt() + 1).coerceAtLeast(1)
        val align = when (t.align) {
            TextAlign.LEFT -> Layout.Alignment.ALIGN_NORMAL
            TextAlign.CENTER -> Layout.Alignment.ALIGN_CENTER
            TextAlign.RIGHT -> Layout.Alignment.ALIGN_OPPOSITE
        }
        val layout = StaticLayout.Builder.obtain(t.text, 0, len, paint, width)
            .setAlignment(align)
            .setLineSpacing(0f, t.lineSpacing)
            .setIncludePad(false)
            .build()
        return TextBlock(layout, paint, width, layout.height.coerceAtLeast(1))
    }

    /** Bingkai blok teks di ruang lokal layer: [pusatX, pusatY, setengahLebar, setengahTinggi]. Null bila tidak ada yang tergambar. */
    fun frame(t: TextDoc): FloatArray? {
        val key = t.copy(fill = true, fillColor = 0, strokeWidth = 0f, strokeColor = 0)
        synchronized(frames) { if (frames.containsKey(key)) return frames[key]?.copyOf() }
        val f = build(t)?.let { floatArrayOf(0f, 0f, it.width / 2f, it.height / 2f) }
        synchronized(frames) { frames[key] = f }
        return f?.copyOf()
    }

    private fun typeface(t: TextDoc): Typeface {
        val style = when {
            t.bold && t.italic -> Typeface.BOLD_ITALIC
            t.bold -> Typeface.BOLD
            t.italic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        // keluarga yang tidak dikenal perangkat otomatis jatuh ke font bawaan
        return typefaces.getOrPut("${t.fontFamily}|$style") { Typeface.create(t.fontFamily, style) }
    }

    private const val FRAME_CACHE = 16
}
