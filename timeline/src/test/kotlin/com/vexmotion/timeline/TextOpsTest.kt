package com.vexmotion.timeline

import com.vexmotion.animation.Prop
import com.vexmotion.project.LayerDoc
import com.vexmotion.text.TextAlign
import com.vexmotion.text.TextDoc
import com.vexmotion.vector.ShapeDoc
import com.vexmotion.vector.ShapeFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TextOpsTest {
    private fun textLayers(text: String = "Halo dunia"): List<LayerDoc> =
        TimelineOps.addText(emptyList(), "t1", TextDoc(text = text), 1_000_000L)

    private fun doc(ls: List<LayerDoc>, id: String = "t1") = ls.first { it.id == id }.text!!

    @Test fun addTextCreatesLayerWithoutMedia() {
        val l = textLayers().single()
        assertTrue(l.isText)
        assertFalse(l.isShape)
        assertEquals("", l.mediaId)
        assertEquals(0L, l.inUs)
        assertEquals(1_000_000L, l.startUs)
        assertEquals(TimelineOps.DEFAULT_IMAGE_US, l.durationUs)
        assertEquals("Halo dunia", l.name)
        assertEquals(6_000_000L, TimelineOps.totalDuration(listOf(l)))
    }

    @Test fun addTextClampsNegativeStartAndTinyDuration() {
        val l = TimelineOps.addText(emptyList(), "t", TextDoc(), -500L, 10L).single()
        assertEquals(0L, l.startUs)
        assertEquals(TimelineOps.MIN_DURATION_US, l.durationUs)
    }

    @Test fun textLayerTrimsFreelyLikeAnImage() {
        val extended = TimelineOps.trimEnd(textLayers(), "t1", 60_000_000L, 0L)
        assertEquals(59_000_000L, extended.single().durationUs)
        val trimmed = TimelineOps.trimStart(textLayers(), "t1", 2_000_000L, 0L)
        assertEquals(0L, trimmed.single().inUs)
        assertEquals(4_000_000L, trimmed.single().durationUs)
    }

    @Test fun splitAndDuplicateCopyTheText() {
        val l = textLayers()
        val split = TimelineOps.split(l, "t1", 3_000_000L, "t2")!!
        assertEquals(2, split.size)
        assertEquals(split[0].text, split[1].text)
        val dup = TimelineOps.duplicate(l, "t1", "t3")!!
        assertEquals(l[0].text, dup[1].text)
    }

    @Test fun moveShiftsKeyframesButKeepsText() {
        var l = textLayers()
        l = TransformOps.toggleKey(l, "t1", Prop.POS_X, 1_000_000L, 1000) // keyframe pertama di 1 dtk
        l = TransformOps.toggleKey(l, "t1", Prop.POS_X, 2_000_000L, 1000)
        assertEquals(2, l.single().transform.posX.keys.size)
        val moved = TimelineOps.move(l, "t1", 3_000_000L)
        assertEquals(l[0].text, moved[0].text)
        assertEquals(listOf(3_000_000L, 4_000_000L), moved[0].transform.posX.keys.map { it.timeUs })
    }

    @Test fun setTextSanitizesAndRenamesAutoNames() {
        val r = TextOps.setText(textLayers(), "t1", "Selamat\r\npagi")
        assertEquals("Selamat\npagi", doc(r).text)
        assertEquals("Selamat", r.single().name)
        assertTrue(doc(r).isValid())
    }

    @Test fun setTextKeepsNamesTheUserChose() {
        val custom = textLayers().map { it.copy(name = "Judul utama") }
        val r = TextOps.setText(custom, "t1", "Bab dua")
        assertEquals("Judul utama", r.single().name)
        assertEquals("Bab dua", doc(r).text)
    }

    @Test fun setTextToBlankFallsBackToDefaultName() {
        val r = TextOps.setText(textLayers(), "t1", "")
        assertEquals("", doc(r).text)
        assertEquals("Teks", r.single().name)
        assertTrue(doc(r).isValid())
    }

    @Test fun setTextSurvivesHugeInput() {
        val r = TextOps.setText(textLayers(), "t1", "x\n".repeat(5000))
        assertTrue(doc(r).isValid())
    }

    @Test fun styleOpsApplyValues() {
        var l = textLayers()
        l = TextOps.setFont(l, "t1", "serif")
        l = TextOps.setStyle(l, "t1", bold = true, italic = true)
        l = TextOps.setSize(l, "t1", 150f)
        l = TextOps.setFill(l, "t1", true, 0xFFFF0000.toInt())
        l = TextOps.setStroke(l, "t1", 6f, 0xFF00FF00.toInt())
        l = TextOps.setAlign(l, "t1", TextAlign.RIGHT)
        l = TextOps.setLineSpacing(l, "t1", 1.5f)
        l = TextOps.setLetterSpacing(l, "t1", 0.1f)
        l = TextOps.setBoxWidth(l, "t1", 700f)
        val d = doc(l)
        assertEquals("serif", d.fontFamily)
        assertTrue(d.bold && d.italic)
        assertEquals(150f, d.sizePx, 0f)
        assertEquals(0xFFFF0000.toInt(), d.fillColor)
        assertEquals(6f, d.strokeWidth, 0f)
        assertEquals(0xFF00FF00.toInt(), d.strokeColor)
        assertEquals(TextAlign.RIGHT, d.align)
        assertEquals(1.5f, d.lineSpacing, 0f)
        assertEquals(0.1f, d.letterSpacing, 0f)
        assertEquals(700f, d.boxWidth, 0f)
        assertTrue(d.isValid())
    }

    @Test fun nullColorKeepsExistingColors() {
        var l = TextOps.setFill(textLayers(), "t1", true, 0xFF123456.toInt())
        l = TextOps.setStroke(l, "t1", 4f, 0xFF654321.toInt())
        l = TextOps.setFill(l, "t1", false)
        l = TextOps.setStroke(l, "t1", 8f)
        assertEquals(0xFF123456.toInt(), doc(l).fillColor)
        assertEquals(0xFF654321.toInt(), doc(l).strokeColor)
        assertFalse(doc(l).fill)
    }

    @Test fun outOfRangeValuesAreClampedAndKeepDocValid() {
        var l = textLayers()
        l = TextOps.setSize(l, "t1", 99_999f)
        assertEquals(TextDoc.MAX_SIZE, doc(l).sizePx, 0f)
        l = TextOps.setSize(l, "t1", -5f)
        assertEquals(TextDoc.MIN_SIZE, doc(l).sizePx, 0f)
        l = TextOps.setStroke(l, "t1", 1e9f)
        assertEquals(TextDoc.MAX_STROKE, doc(l).strokeWidth, 0f)
        l = TextOps.setLineSpacing(l, "t1", 0f)
        assertEquals(TextDoc.MIN_LINE_SPACING, doc(l).lineSpacing, 0f)
        l = TextOps.setLetterSpacing(l, "t1", 10f)
        assertEquals(TextDoc.MAX_LETTER_SPACING, doc(l).letterSpacing, 0f)
        l = TextOps.setBoxWidth(l, "t1", 3f)
        assertEquals(TextDoc.MIN_BOX, doc(l).boxWidth, 0f)
        l = TextOps.setBoxWidth(l, "t1", 1e9f)
        assertEquals(TextDoc.MAX_BOX, doc(l).boxWidth, 0f)
        assertTrue(doc(l).isValid())
    }

    @Test fun nonFiniteValuesAreIgnored() {
        var l = TextOps.setSize(textLayers(), "t1", 80f)
        l = TextOps.setSize(l, "t1", Float.NaN)
        assertEquals(80f, doc(l).sizePx, 0f)
        l = TextOps.setBoxWidth(l, "t1", 500f)
        l = TextOps.setBoxWidth(l, "t1", Float.POSITIVE_INFINITY)
        assertEquals(500f, doc(l).boxWidth, 0f)
        assertTrue(doc(l).isValid())
    }

    @Test fun boxWidthZeroTurnsWrappingOff() {
        var l = TextOps.setBoxWidth(textLayers(), "t1", 600f)
        assertTrue(doc(l).wrapped)
        l = TextOps.setBoxWidth(l, "t1", 0f)
        assertFalse(doc(l).wrapped)
        l = TextOps.setBoxWidth(l, "t1", -10f)
        assertEquals(0f, doc(l).boxWidth, 0f)
    }

    @Test fun opsAreIdempotentOnTheBaseList() {
        val base = textLayers()
        val once = TextOps.setSize(base, "t1", 200f)
        assertEquals(once, TextOps.setSize(base, "t1", 200f)) // dipakai berulang dalam satu gestur seret
        assertEquals(base, textLayers())
    }

    @Test fun opsLeaveOtherLayersAlone() {
        val shape = ShapeFactory.create(ShapeDoc.KIND_RECT, 200f)
        val mixed = TimelineOps.addShape(textLayers(), "s1", "Persegi", shape, 0L)
        val r = TextOps.setSize(TextOps.setText(mixed, "s1", "bukan teks"), "s1", 10f)
        assertEquals(mixed, r) // layer bentuk tidak berubah
        assertNull(r.first { it.id == "s1" }.text)
        val r2 = TextOps.setSize(mixed, "t1", 10f)
        assertEquals(mixed.first { it.id == "s1" }, r2.first { it.id == "s1" })
    }

    @Test fun unknownIdChangesNothing() {
        val base = textLayers()
        assertEquals(base, TextOps.setText(base, "tidak-ada", "x"))
        assertEquals(base, TextOps.setSize(base, "tidak-ada", 10f))
    }
}
