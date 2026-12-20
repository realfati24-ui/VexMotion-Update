package com.vexmotion.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TextDocTest {
    @Test fun defaultsAreValid() {
        assertTrue(TextDoc().isValid())
        assertEquals("Teks baru", TextDoc().text)
        assertFalse(TextDoc().isBlank)
    }

    @Test fun sanitizeNormalizesLineBreaksAndTabs() {
        assertEquals("a\nb\nc", TextDoc.sanitize("a\r\nb\rc"))
        assertEquals("a    b", TextDoc.sanitize("a\tb"))
        assertEquals("ab", TextDoc.sanitize("a\u0000b\u0007"))
        assertEquals("a\n\nb", TextDoc.sanitize("a\n\nb"))
    }

    @Test fun sanitizeKeepsUnicodeAndEmoji() {
        val s = "Halo dunia \uD83D\uDE00 \u4F60\u597D \u0627\u0644\u0639\u0631\u0628\u064A\u0629"
        assertEquals(s, TextDoc.sanitize(s))
    }

    @Test fun sanitizeCapsCharactersAndLines() {
        val long = "x".repeat(TextDoc.MAX_CHARS + 500)
        assertEquals(TextDoc.MAX_CHARS, TextDoc.sanitize(long).length)
        val manyLines = "a\n".repeat(500)
        val cut = TextDoc.sanitize(manyLines)
        assertEquals(TextDoc.MAX_LINES, cut.count { it == '\n' } + 1)
        assertTrue(TextDoc(text = cut).isValid())
        assertTrue(TextDoc(text = TextDoc.sanitize(long)).isValid())
    }

    @Test fun sanitizedTextIsAlwaysValid() {
        val nasty = "\u0001a\r\n\r\n\tb\u007F" + "\n".repeat(300) + "z".repeat(5000)
        assertTrue(TextDoc(text = TextDoc.sanitize(nasty)).isValid())
    }

    @Test fun validatorRejectsOutOfRangeAndNonFiniteValues() {
        assertFalse(TextDoc(sizePx = 0f).isValid())
        assertFalse(TextDoc(sizePx = 5000f).isValid())
        assertFalse(TextDoc(sizePx = Float.NaN).isValid())
        assertFalse(TextDoc(strokeWidth = -1f).isValid())
        assertFalse(TextDoc(strokeWidth = Float.POSITIVE_INFINITY).isValid())
        assertFalse(TextDoc(lineSpacing = 0.1f).isValid())
        assertFalse(TextDoc(letterSpacing = 5f).isValid())
        assertFalse(TextDoc(boxWidth = 5f).isValid()) // 0 = otomatis, tetapi 5 terlalu sempit
        assertTrue(TextDoc(boxWidth = 0f).isValid())
        assertTrue(TextDoc(boxWidth = 640f).isValid())
        assertFalse(TextDoc(boxWidth = 9000f).isValid())
    }

    @Test fun validatorRejectsBadTextAndFontNames() {
        assertFalse(TextDoc(text = "x".repeat(TextDoc.MAX_CHARS + 1)).isValid())
        assertFalse(TextDoc(text = "a\u0000b").isValid())
        assertFalse(TextDoc(text = "a\tb").isValid())
        assertFalse(TextDoc(text = "\n".repeat(TextDoc.MAX_LINES)).isValid()) // 101 baris
        assertFalse(TextDoc(fontFamily = "").isValid())
        assertFalse(TextDoc(fontFamily = "../../etc/passwd").isValid())
        assertFalse(TextDoc(fontFamily = "a".repeat(65)).isValid())
        assertTrue(TextDoc(fontFamily = "sans-serif-condensed").isValid())
    }

    @Test fun blankTextIsValidButBlank() {
        val t = TextDoc(text = "  \n ")
        assertTrue(t.isValid())
        assertTrue(t.isBlank)
        assertTrue(TextDoc(text = "").isValid())
    }

    @Test fun autoNameUsesFirstNonEmptyLine() {
        assertEquals("Halo", TextDoc(text = "Halo\nDunia").autoName())
        assertEquals("Dunia", TextDoc(text = "\n  \n  Dunia  \nx").autoName())
        assertEquals("Teks", TextDoc(text = "  \n ").autoName())
        assertEquals("a".repeat(24), TextDoc(text = "a".repeat(100)).autoName())
    }

    @Test fun lineCountCountsBreaks() {
        assertEquals(1, TextDoc(text = "satu").lineCount)
        assertEquals(3, TextDoc(text = "a\nb\nc").lineCount)
    }

    @Test fun renderBoundsAreCenteredAndGrowWithStroke() {
        val plain = TextDoc(sizePx = 100f).renderBounds(400f, 120f)
        assertEquals(-plain[0], plain[2], 1e-4f) // simetris terhadap titik asal
        assertEquals(-plain[1], plain[3], 1e-4f)
        assertTrue(plain[2] - plain[0] > 400f && plain[3] - plain[1] > 120f)
        val stroked = TextDoc(sizePx = 100f, strokeWidth = 20f).renderBounds(400f, 120f)
        assertEquals(plain[2] - plain[0] + 20f, stroked[2] - stroked[0], 1e-3f) // separuh garis tepi di tiap sisi
        val italic = TextDoc(sizePx = 100f, italic = true).renderBounds(400f, 120f)
        assertTrue(italic[2] - italic[0] > plain[2] - plain[0]) // miring butuh ruang lebih di sisi
    }

    @Test fun fontLabelFallsBackToId() {
        assertEquals("Sans sempit", TextFonts.label("sans-serif-condensed"))
        assertEquals("fontku", TextFonts.label("fontku"))
        assertTrue(TextFonts.ALL.all { TextDoc(fontFamily = it.id).isValid() })
        assertTrue(TextFonts.ALL.any { it.id == TextFonts.DEFAULT })
    }
}
