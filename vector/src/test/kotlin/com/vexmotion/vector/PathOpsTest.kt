package com.vexmotion.vector

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class PathOpsTest {
    private fun line3() = VectorPath(listOf(PathNode(0f, 0f), PathNode(100f, 0f), PathNode(100f, 100f)))

    @Test fun addCornerAppendsAndIgnoresClosed() {
        val p = PathOps.addCorner(VectorPath(), 5f, 6f)
        assertEquals(1, p.nodes.size)
        assertEquals(5f, p.nodes[0].x, 0f)
        val closed = PathOps.close(line3())
        assertEquals(closed, PathOps.addCorner(closed, 1f, 1f))
    }

    @Test fun addPulledMakesSymmetricSmoothNode() {
        val p = PathOps.addPulled(VectorPath(), 10f, 10f, 30f, 10f)
        val n = p.nodes.single()
        assertTrue(n.smooth)
        assertEquals(20f, n.outDx, 1e-4f)
        assertEquals(-20f, n.inDx, 1e-4f)
        assertEquals(0f, n.outDy, 1e-4f)
    }

    @Test fun tinyPullBecomesCorner() {
        val n = PathOps.addPulled(VectorPath(), 10f, 10f, 10.0001f, 10f).nodes.single()
        assertFalse(n.smooth)
        assertFalse(n.hasOut)
    }

    @Test fun closeNeedsThreeNodes() {
        val two = VectorPath(listOf(PathNode(0f, 0f), PathNode(1f, 1f)))
        assertFalse(PathOps.close(two).closed)
        assertTrue(PathOps.close(line3()).closed)
    }

    @Test fun segmentCounts() {
        assertEquals(0, VectorPath().segmentCount)
        assertEquals(0, VectorPath(listOf(PathNode(0f, 0f))).segmentCount)
        assertEquals(2, line3().segmentCount)
        assertEquals(3, PathOps.close(line3()).segmentCount)
    }

    @Test fun moveNodeKeepsHandlesRelative() {
        val p = PathOps.addPulled(VectorPath(), 10f, 10f, 30f, 10f)
        val m = PathOps.moveNode(p, 0, 50f, 60f).nodes.single()
        assertEquals(70f, m.outX, 1e-4f)
        assertEquals(60f, m.outY, 1e-4f)
    }

    @Test fun moveHandleOnSmoothNodeKeepsOppositeCollinear() {
        val p = PathOps.addPulled(VectorPath(), 0f, 0f, 20f, 0f) // out=(20,0), in=(-20,0)
        val m = PathOps.moveHandle(p, 0, out = true, hx = 0f, hy = 40f).nodes.single()
        assertEquals(40f, m.outDy, 1e-3f)
        assertEquals(0f, m.inDx, 1e-3f)
        assertEquals(-20f, m.inDy, 1e-3f) // panjang sisi masuk tetap 20, arah berlawanan
    }

    @Test fun moveHandleOnCornerNodeIsIndependent() {
        val p = VectorPath(listOf(PathNode(0f, 0f, inDx = -10f, outDx = 10f)))
        val m = PathOps.moveHandle(p, 0, out = true, hx = 0f, hy = 30f).nodes.single()
        assertEquals(-10f, m.inDx, 0f)
        assertEquals(30f, m.outDy, 1e-4f)
    }

    @Test fun smoothCreatesHandlesFromNeighbors() {
        val p = PathOps.setSmooth(line3(), 1, true)
        val n = p.nodes[1]
        assertTrue(n.smooth)
        assertTrue(n.hasIn && n.hasOut)
        assertEquals(-n.inDx, n.outDx, 1e-4f)
        assertEquals(-n.inDy, n.outDy, 1e-4f)
        // tangen searah garis dari titik 0 ke titik 2
        assertEquals(n.outDx / n.outDy, 1f, 1e-3f)
    }

    @Test fun cornerRemovesHandles() {
        val p = PathOps.setSmooth(PathOps.setSmooth(line3(), 1, true), 1, false)
        val n = p.nodes[1]
        assertFalse(n.smooth)
        assertFalse(n.hasIn || n.hasOut)
    }

    @Test fun deleteNodeReopensWhenTooFew() {
        val sq = ShapeFactory.rect(100f, 100f)
        assertTrue(PathOps.deleteNode(sq, 0).closed) // sisa 3
        assertFalse(PathOps.deleteNode(PathOps.deleteNode(sq, 0), 0).closed) // sisa 2
        assertEquals(sq, PathOps.deleteNode(sq, 9))
    }

    @Test fun insertOnSegmentPreservesShape() {
        val p = VectorPath(listOf(
            PathNode(0f, 0f, outDx = 40f, outDy = 80f),
            PathNode(100f, 0f, inDx = -40f, inDy = 80f),
        ))
        val q = PathOps.insertOnSegment(p, 0, 0.3f)
        assertEquals(3, q.nodes.size)
        // titik-titik pada kurva lama harus tetap terletak pada kurva baru
        for (t in listOf(0.1f, 0.5f, 0.77f, 0.95f)) {
            val old = PathOps.eval(p.segment(0), t)
            val hit = PathOps.nearest(q, old.first, old.second)
            assertNotNull(hit)
            assertTrue("jarak ${hit!!.distance}", hit.distance < 0.05f)
        }
    }

    @Test fun insertOnClosingSegmentAppendsAtEnd() {
        val sq = ShapeFactory.rect(100f, 100f)
        val q = PathOps.insertOnSegment(sq, 3, 0.5f) // segmen penutup: node 3 -> node 0
        assertEquals(5, q.nodes.size)
        assertEquals(-50f, q.nodes[4].x, 1e-3f)
        assertEquals(0f, q.nodes[4].y, 1e-3f)
        assertTrue(q.closed)
    }

    @Test fun boundsOfCircleAreExactNotControlPoints() {
        val b = PathOps.bounds(ShapeFactory.ellipse(50f, 30f))!!
        assertEquals(-50f, b[0], 0.1f)
        assertEquals(-30f, b[1], 0.1f)
        assertEquals(50f, b[2], 0.1f)
        assertEquals(30f, b[3], 0.1f)
    }

    @Test fun boundsOfCurveBulgeBeyondEndpoints() {
        // busur yang melengkung ke atas melewati titik ujungnya
        val p = VectorPath(listOf(PathNode(0f, 0f, outDx = 0f, outDy = -100f), PathNode(100f, 0f, inDx = 0f, inDy = -100f)))
        val b = PathOps.bounds(p)!!
        assertEquals(-75f, b[1], 0.1f) // puncak kubik = 0.75 * 100
        assertEquals(0f, b[3], 1e-4f)
    }

    @Test fun boundsOfEmptyIsNull() = assertNull(PathOps.bounds(VectorPath()))

    @Test fun hitNodePicksClosestWithinRadius() {
        val p = line3()
        assertEquals(1, PathOps.hitNode(p, 98f, 3f, 10f))
        assertEquals(-1, PathOps.hitNode(p, 50f, 50f, 10f))
    }

    @Test fun nearestFindsSegmentAndParameter() {
        val hit = PathOps.nearest(line3(), 50f, 7f)!!
        assertEquals(0, hit.seg)
        assertEquals(0.5f, hit.t, 0.02f)
        assertEquals(7f, hit.distance, 0.1f)
        assertNull(PathOps.nearest(VectorPath(listOf(PathNode(0f, 0f))), 0f, 0f))
    }

    @Test fun samplesCoverEndpoints() {
        val s = PathOps.samples(line3(), 4)
        assertEquals(10, s.size) // 2 segmen * 5 titik
        assertEquals(0f, s.first().x, 1e-4f)
        assertEquals(100f, s.last().y, 1e-4f)
    }

    @Test fun deleteAndInsertNeverExceedLimits() {
        var p = VectorPath()
        repeat(VectorPath.MAX_NODES + 10) { p = PathOps.addCorner(p, it.toFloat(), 0f) }
        assertEquals(VectorPath.MAX_NODES, p.nodes.size)
        assertEquals(p, PathOps.insertOnSegment(p, 0, 0.5f))
    }
}

class ShapeFactoryTest {
    @Test fun rectHasFourCornersWhenSharp() {
        val r = ShapeFactory.rect(200f, 100f)
        assertEquals(4, r.nodes.size)
        assertTrue(r.closed)
        val b = PathOps.bounds(r)!!
        assertEquals(-100f, b[0], 1e-3f); assertEquals(100f, b[2], 1e-3f)
        assertEquals(-50f, b[1], 1e-3f); assertEquals(50f, b[3], 1e-3f)
    }

    @Test fun roundedRectStaysInsideItsBox() {
        val r = ShapeFactory.rect(200f, 100f, 30f)
        assertEquals(8, r.nodes.size)
        val b = PathOps.bounds(r)!!
        assertEquals(-100f, b[0], 0.2f); assertEquals(100f, b[2], 0.2f)
        assertEquals(-50f, b[1], 0.2f); assertEquals(50f, b[3], 0.2f)
    }

    @Test fun roundedRectRadiusIsClamped() {
        val r = ShapeFactory.rect(100f, 40f, 999f)
        val b = PathOps.bounds(r)!!
        assertEquals(-20f, b[1], 0.2f)
        assertEquals(20f, b[3], 0.2f)
    }

    @Test fun ellipseLooksRound() {
        val e = ShapeFactory.ellipse(100f, 100f)
        for (s in PathOps.samples(e, 12)) assertEquals(100f, hypot(s.x, s.y), 0.6f)
    }

    @Test fun polygonVerticesOnRadiusAndPointUp() {
        val p = ShapeFactory.polygon(5, 80f)
        assertEquals(5, p.nodes.size)
        p.nodes.forEach { assertEquals(80f, hypot(it.x, it.y), 1e-2f) }
        assertEquals(0f, p.nodes[0].x, 1e-3f)
        assertEquals(-80f, p.nodes[0].y, 1e-3f)
    }

    @Test fun starAlternatesRadii() {
        val s = ShapeFactory.star(5, 100f, 0.5f)
        assertEquals(10, s.nodes.size)
        assertEquals(100f, hypot(s.nodes[0].x, s.nodes[0].y), 1e-2f)
        assertEquals(50f, hypot(s.nodes[1].x, s.nodes[1].y), 1e-2f)
    }

    @Test fun createGivesEditableShapes() {
        for (k in listOf(ShapeDoc.KIND_RECT, ShapeDoc.KIND_ELLIPSE, ShapeDoc.KIND_POLYGON, ShapeDoc.KIND_STAR)) {
            val s = ShapeFactory.create(k, 400f)
            assertTrue(s.isValid() && s.fill && s.path.closed)
            assertEquals(k, s.kind)
        }
        val p = ShapeFactory.create("path", 400f)
        assertTrue(p.path.nodes.isEmpty() && !p.fill && p.hasStroke)
    }
}

class ShapeDocTest {
    @Test fun renderBoundsAddStrokePadding() {
        val s = ShapeDoc(ShapeFactory.rect(100f, 100f), strokeWidth = 10f, join = StrokeJoin.ROUND)
        val b = s.renderBounds()!!
        assertEquals(-56f, b[0], 1e-3f) // 50 + 5 + 1
        assertEquals(56f, b[2], 1e-3f)
    }

    @Test fun miterJoinPadsMore() {
        val round = ShapeDoc(ShapeFactory.rect(100f, 100f), strokeWidth = 10f, join = StrokeJoin.ROUND).renderBounds()!!
        val miter = ShapeDoc(ShapeFactory.rect(100f, 100f), strokeWidth = 10f, join = StrokeJoin.MITER).renderBounds()!!
        assertTrue(miter[2] > round[2])
    }

    @Test fun nothingToDrawBelowTwoNodes() {
        assertNull(ShapeDoc(VectorPath()).renderBounds())
        assertNull(ShapeDoc(VectorPath(listOf(PathNode(0f, 0f)))).renderBounds())
    }

    @Test fun validityChecks() {
        assertTrue(ShapeDoc().isValid())
        assertFalse(ShapeDoc(strokeWidth = -1f).isValid())
        assertFalse(ShapeDoc(strokeWidth = Float.NaN).isValid())
        assertFalse(ShapeDoc(VectorPath(listOf(PathNode(Float.POSITIVE_INFINITY, 0f)))).isValid())
        assertFalse(ShapeDoc(strokeWidth = 99999f).isValid())
    }
}
