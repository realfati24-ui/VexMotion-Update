package com.vexmotion.timeline

import com.vexmotion.project.LayerDoc
import com.vexmotion.text.TextDoc
import com.vexmotion.vector.MaskDoc
import com.vexmotion.vector.MaskMode
import com.vexmotion.vector.PathNode
import com.vexmotion.vector.PathOps
import com.vexmotion.vector.ShapeDoc
import com.vexmotion.vector.VectorPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MaskOpsTest {
    private val frame = floatArrayOf(10f, -20f, 100f, 50f) // pusat (10,-20), 200 x 100
    private fun base(): List<LayerDoc> = TimelineOps.addText(emptyList(), "t1", TextDoc(text = "Halo"), 0L)
    private fun withMask(id: String = "m1", kind: String = ShapeDoc.KIND_RECT): List<LayerDoc> =
        MaskOps.add(base(), "t1", MaskOps.create(id, kind, frame, 0))
    private fun masks(ls: List<LayerDoc>) = ls.first { it.id == "t1" }.masks

    @Test fun createRectIsCenteredOnTheFrameAndScaled() {
        val m = MaskOps.create("m", ShapeDoc.KIND_RECT, frame, 0)
        val b = PathOps.bounds(m.path)!!
        assertEquals(10f, (b[0] + b[2]) / 2f, 1e-3f)
        assertEquals(-20f, (b[1] + b[3]) / 2f, 1e-3f)
        assertEquals(120f, b[2] - b[0], 1e-3f) // 60% dari 200
        assertEquals(60f, b[3] - b[1], 1e-3f)  // 60% dari 100
        assertTrue(m.path.closed && m.isActive && m.isValid())
        assertEquals("Mask 1", m.name)
    }

    @Test fun createEllipseIsCentered() {
        val b = PathOps.bounds(MaskOps.create("m", ShapeDoc.KIND_ELLIPSE, frame, 2).path)!!
        assertEquals(10f, (b[0] + b[2]) / 2f, 1e-2f)
        assertEquals(-20f, (b[1] + b[3]) / 2f, 1e-2f)
        assertEquals("Mask 3", MaskOps.create("m", ShapeDoc.KIND_ELLIPSE, frame, 2).name)
    }

    @Test fun createPathStartsEmptyForPenDrawing() {
        val m = MaskOps.create("m", ShapeDoc.KIND_PATH, frame, 0)
        assertTrue(m.path.nodes.isEmpty())
        assertFalse(m.isActive) // belum menyembunyikan apa pun
        assertTrue(m.isValid())
    }

    @Test fun tinyFrameStillGivesValidMask() {
        assertTrue(MaskOps.create("m", ShapeDoc.KIND_RECT, floatArrayOf(0f, 0f, 0f, 0f), 0).isValid())
    }

    @Test fun addAppendsAndStopsAtTheLimit() {
        var l = base()
        repeat(MaskDoc.MAX_MASKS + 3) { l = MaskOps.add(l, "t1", MaskOps.create("m$it", ShapeDoc.KIND_RECT, frame, it)) }
        assertEquals(MaskDoc.MAX_MASKS, masks(l).size)
        assertEquals("m0", masks(l).first().id)
        assertFalse(MaskOps.canAdd(l.first()))
    }

    @Test fun addIgnoresDuplicateIdAndUnknownLayer() {
        val l = withMask("m1")
        assertEquals(l, MaskOps.add(l, "t1", MaskOps.create("m1", ShapeDoc.KIND_RECT, frame, 1)))
        assertEquals(l, MaskOps.add(l, "tidak-ada", MaskOps.create("x", ShapeDoc.KIND_RECT, frame, 1)))
    }

    @Test fun removeDeletesOnlyThatMask() {
        var l = withMask("a")
        l = MaskOps.add(l, "t1", MaskOps.create("b", ShapeDoc.KIND_ELLIPSE, frame, 1))
        l = MaskOps.remove(l, "t1", "a")
        assertEquals(listOf("b"), masks(l).map { it.id })
        assertEquals(l, MaskOps.remove(l, "t1", "tidak-ada"))
    }

    @Test fun moveReordersAndStaysInRange() {
        var l = withMask("a")
        l = MaskOps.add(l, "t1", MaskOps.create("b", ShapeDoc.KIND_RECT, frame, 1))
        l = MaskOps.add(l, "t1", MaskOps.create("c", ShapeDoc.KIND_RECT, frame, 2))
        assertEquals(listOf("b", "a", "c"), masks(MaskOps.move(l, "t1", "a", +1)).map { it.id })
        assertEquals(listOf("a", "c", "b"), masks(MaskOps.move(l, "t1", "c", -1)).map { it.id })
        assertEquals(l, MaskOps.move(l, "t1", "a", -1)) // sudah paling atas
        assertEquals(l, MaskOps.move(l, "t1", "c", +1)) // sudah paling bawah
    }

    @Test fun duplicateInsertsRightBelowWithNewId() {
        var l = withMask("a")
        l = MaskOps.add(l, "t1", MaskOps.create("b", ShapeDoc.KIND_RECT, frame, 1))
        val d = MaskOps.duplicate(l, "t1", "a", "a2")
        assertEquals(listOf("a", "a2", "b"), masks(d).map { it.id })
        assertEquals(masks(d)[0].path, masks(d)[1].path)
        assertTrue(masks(d)[1].isValid())
        assertEquals(l, MaskOps.duplicate(l, "t1", "a", "b")) // id sudah dipakai
    }

    @Test fun duplicateRefusedWhenFull() {
        var l = base()
        repeat(MaskDoc.MAX_MASKS) { l = MaskOps.add(l, "t1", MaskOps.create("m$it", ShapeDoc.KIND_RECT, frame, it)) }
        assertEquals(l, MaskOps.duplicate(l, "t1", "m0", "baru"))
    }

    @Test fun settersApplyAndClamp() {
        var l = withMask("m1")
        l = MaskOps.setMode(l, "t1", "m1", MaskMode.INTERSECT)
        l = MaskOps.setInverted(l, "t1", "m1", true)
        l = MaskOps.setEnabled(l, "t1", "m1", false)
        l = MaskOps.setFeather(l, "t1", "m1", 25f)
        l = MaskOps.setOpacity(l, "t1", "m1", 0.4f)
        l = MaskOps.setExpansion(l, "t1", "m1", -12f)
        var m = masks(l).single()
        assertEquals(MaskMode.INTERSECT, m.mode)
        assertTrue(m.inverted && !m.enabled)
        assertEquals(25f, m.feather, 0f)
        assertEquals(0.4f, m.opacity, 0f)
        assertEquals(-12f, m.expansion, 0f)
        l = MaskOps.setFeather(l, "t1", "m1", 1e9f)
        l = MaskOps.setOpacity(l, "t1", "m1", 7f)
        l = MaskOps.setExpansion(l, "t1", "m1", -1e9f)
        m = masks(l).single()
        assertEquals(MaskDoc.MAX_FEATHER, m.feather, 0f)
        assertEquals(1f, m.opacity, 0f)
        assertEquals(-MaskDoc.MAX_EXPANSION, m.expansion, 0f)
        assertTrue(m.isValid())
    }

    @Test fun nonFiniteValuesAreIgnored() {
        var l = MaskOps.setFeather(withMask(), "t1", "m1", 30f)
        l = MaskOps.setFeather(l, "t1", "m1", Float.NaN)
        l = MaskOps.setOpacity(l, "t1", "m1", Float.POSITIVE_INFINITY)
        l = MaskOps.setExpansion(l, "t1", "m1", Float.NaN)
        val m = masks(l).single()
        assertEquals(30f, m.feather, 0f)
        assertEquals(1f, m.opacity, 0f)
        assertEquals(0f, m.expansion, 0f)
    }

    @Test fun setNameTrimsAndKeepsOldNameWhenBlank() {
        var l = MaskOps.setName(withMask(), "t1", "m1", "  Jendela  ")
        assertEquals("Jendela", masks(l).single().name)
        l = MaskOps.setName(l, "t1", "m1", "   ")
        assertEquals("Jendela", masks(l).single().name)
        l = MaskOps.setName(l, "t1", "m1", "x".repeat(100))
        assertEquals(MaskDoc.MAX_NAME, masks(l).single().name.length)
    }

    @Test fun pathEditingAndClosing() {
        var l = MaskOps.add(base(), "t1", MaskOps.create("m1", ShapeDoc.KIND_PATH, frame, 0))
        l = MaskOps.editPath(l, "t1", "m1") { PathOps.addCorner(it, 0f, 0f) }
        l = MaskOps.editPath(l, "t1", "m1") { PathOps.addCorner(it, 10f, 0f) }
        assertEquals(l, MaskOps.closePath(l, "t1", "m1")) // 2 titik belum bisa ditutup
        l = MaskOps.editPath(l, "t1", "m1") { PathOps.addCorner(it, 5f, 8f) }
        val closed = MaskOps.closePath(l, "t1", "m1")
        assertTrue(masks(closed).single().path.closed)
        assertTrue(masks(closed).single().isActive)
    }

    @Test fun opsAreIdempotentOnTheBaseList() {
        val b = withMask()
        assertEquals(MaskOps.setFeather(b, "t1", "m1", 40f), MaskOps.setFeather(b, "t1", "m1", 40f))
    }

    @Test fun splitAndDuplicateLayerCopyMasks() {
        val l = withMask()
        val split = TimelineOps.split(l, "t1", 2_000_000L, "t2")!!
        assertEquals(masks(split), split[1].masks)
        assertEquals(masks(l), TimelineOps.duplicate(l, "t1", "t3")!![1].masks)
    }

    @Test fun unknownIdsChangeNothing() {
        val l = withMask()
        assertEquals(l, MaskOps.setFeather(l, "t1", "tidak-ada", 9f))
        assertEquals(l, MaskOps.setFeather(l, "tidak-ada", "m1", 9f))
        assertEquals(l, MaskOps.setMode(l, "t1", "tidak-ada", MaskMode.SUBTRACT))
    }
}
