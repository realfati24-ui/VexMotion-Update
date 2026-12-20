package com.vexmotion.timeline

import com.vexmotion.animation.Prop
import com.vexmotion.project.LayerDoc
import com.vexmotion.project.MediaRef
import com.vexmotion.vector.PathNode
import com.vexmotion.vector.PathOps
import com.vexmotion.vector.ShapeDoc
import com.vexmotion.vector.ShapeFactory
import com.vexmotion.vector.VectorPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShapeOpsTest {
    private fun shapeLayers(): List<LayerDoc> =
        TimelineOps.addShape(emptyList(), "s1", "Persegi", ShapeFactory.create(ShapeDoc.KIND_RECT, 400f), 1_000_000L)

    @Test fun addShapeCreatesLayerWithoutMedia() {
        val l = shapeLayers().single()
        assertTrue(l.isShape)
        assertEquals("", l.mediaId)
        assertEquals(1_000_000L, l.startUs)
        assertEquals(TimelineOps.DEFAULT_IMAGE_US, l.durationUs)
        assertEquals(6_000_000L, TimelineOps.totalDuration(listOf(l)))
    }

    @Test fun shapeLayerTrimsFreelyLikeAnImage() {
        val extended = TimelineOps.trimEnd(shapeLayers(), "s1", 60_000_000L, 0L)
        assertEquals(59_000_000L, extended.single().durationUs)
        val trimmed = TimelineOps.trimStart(shapeLayers(), "s1", 2_000_000L, 0L)
        assertEquals(0L, trimmed.single().inUs) // layer bentuk tidak punya offset media
        assertEquals(2_000_000L, trimmed.single().startUs)
        assertEquals(4_000_000L, trimmed.single().durationUs)
    }

    @Test fun splitAndDuplicateCopyTheShape() {
        val l = shapeLayers()
        val split = TimelineOps.split(l, "s1", 3_000_000L, "s2")!!
        assertEquals(2, split.size)
        assertEquals(split[0].shape, split[1].shape)
        val dup = TimelineOps.duplicate(l, "s1", "s3")!!
        assertEquals(l[0].shape, dup[1].shape)
    }

    @Test fun moveShiftsKeyframesButKeepsShape() {
        var l = shapeLayers()
        l = TransformOps.setProp(l, "s1", Prop.POS_X, 1_000_000L, 0f, 1000)
        l = l.map { it.copy(transform = it.transform.with(Prop.POS_X, it.transform.posX.withKeyAt(1_000_000L, 1000))) }
        val moved = TimelineOps.move(l, "s1", 3_000_000L)
        assertEquals(3_000_000L, moved.single().transform.posX.keys.single().timeUs)
        assertEquals(l.single().shape, moved.single().shape)
    }

    @Test fun editOnlyTouchesTheTargetShapeLayer() {
        val media = MediaRef("m1", "klip", MediaRef.VIDEO, "a.mp4", 1_000_000, 100, 100)
        val mediaLayer = TimelineOps.add(emptyList(), "v1", media, 0L)
        val both = mediaLayer + shapeLayers()
        val out = ShapeOps.setFill(both, "v1", false) // layer media: tidak terpengaruh
        assertEquals(both, out)
        val out2 = ShapeOps.setFill(both, "s1", true, 0xFFFF0000.toInt())
        assertEquals(0xFFFF0000.toInt(), out2[1].shape!!.fillColor)
        assertEquals(both[0], out2[0])
    }

    @Test fun strokeWidthIsClamped() {
        val l = ShapeOps.setStroke(shapeLayers(), "s1", 99999f, 0xFF00FF00.toInt())
        assertEquals(ShapeDoc.MAX_STROKE, l.single().shape!!.strokeWidth, 0f)
        assertEquals(0f, ShapeOps.setStroke(shapeLayers(), "s1", -5f).single().shape!!.strokeWidth, 0f)
    }

    @Test fun penEditsAreIdempotentOnTheBaseSoOneGestureIsOneHistoryEntry() {
        val base = TimelineOps.addShape(emptyList(), "p", "Path", ShapeFactory.create("path", 400f), 0L)
        // simulasi seret pen: operasi yang sama diterapkan berulang ke daftar dasar dengan pegangan yang terus bergeser
        var last = base
        for (hx in listOf(110f, 120f, 150f)) last = ShapeOps.editPath(base, "p") { p -> PathOps.addPulled(p, 100f, 100f, hx, 100f) }
        assertEquals(1, last.single().shape!!.path.nodes.size)
        assertEquals(50f, last.single().shape!!.path.nodes[0].outDx, 1e-3f)
    }

    @Test fun closePathTurnsFillOnOnlyWhenItActuallyCloses() {
        val open = ShapeOps.editPath(TimelineOps.addShape(emptyList(), "p", "Path", ShapeFactory.create("path", 400f), 0L), "p") {
            VectorPath(listOf(PathNode(0f, 0f), PathNode(10f, 0f), PathNode(10f, 10f)))
        }
        assertFalse(open.single().shape!!.fill)
        val closed = ShapeOps.closePath(open, "p").single().shape!!
        assertTrue(closed.path.closed)
        assertTrue(closed.fill)
        // dua titik saja: tidak bisa ditutup, fill tetap mati
        val two = ShapeOps.editPath(open, "p") { it.copy(nodes = it.nodes.take(2)) }
        assertFalse(ShapeOps.closePath(two, "p").single().shape!!.fill)
    }

    @Test fun defaultNames() {
        assertEquals("Bintang", ShapeOps.defaultName(ShapeDoc.KIND_STAR))
        assertEquals("Path", ShapeOps.defaultName("apa saja"))
        assertNull(null)
    }
}
