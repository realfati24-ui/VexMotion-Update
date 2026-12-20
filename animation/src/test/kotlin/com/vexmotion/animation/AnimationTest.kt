package com.vexmotion.animation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CubicBezierTest {
    @Test fun identityCurveReturnsInput() {
        for (x in listOf(0.1f, 0.25f, 0.5f, 0.8f)) assertEquals(x, CubicBezier.solve(x, 0f, 0f, 1f, 1f), 1e-4f)
    }

    @Test fun endpointsAreFixed() {
        assertEquals(0f, CubicBezier.solve(0f, 0.42f, 0f, 0.58f, 1f), 0f)
        assertEquals(1f, CubicBezier.solve(1f, 0.42f, 0f, 0.58f, 1f), 0f)
    }

    @Test fun easeInOutIsSymmetricAndMonotonic() {
        assertEquals(0.5f, CubicBezier.solve(0.5f, 0.42f, 0f, 0.58f, 1f), 1e-4f)
        var prev = 0f
        var x = 0.01f
        while (x < 1f) {
            val y = CubicBezier.solve(x, 0.42f, 0f, 0.58f, 1f)
            assertTrue("tidak monoton di $x", y >= prev - 1e-5f)
            prev = y
            x += 0.01f
        }
    }

    @Test fun easeInStartsSlowAndEaseOutStartsFast() {
        assertTrue(CubicBezier.solve(0.25f, 0.42f, 0f, 1f, 1f) < 0.25f)
        assertTrue(CubicBezier.solve(0.25f, 0f, 0f, 0.58f, 1f) > 0.25f)
    }
}

class AnimatedFloatTest {
    private fun kf(t: Long, v: Float, i: Interp = Interp.LINEAR) = Keyframe(t, v, i)

    @Test fun staticReturnsBase() = assertEquals(7f, AnimatedFloat(7f).valueAt(123), 0f)

    @Test fun holdsEdgeValuesOutsideKeys() {
        val a = AnimatedFloat(0f, listOf(kf(1_000_000, 2f), kf(2_000_000, 6f)))
        assertEquals(2f, a.valueAt(0), 0f)
        assertEquals(6f, a.valueAt(9_000_000), 0f)
    }

    @Test fun linearInterpolates() {
        val a = AnimatedFloat(0f, listOf(kf(0, 0f), kf(1_000_000, 10f)))
        assertEquals(5f, a.valueAt(500_000), 1e-4f)
        assertEquals(2.5f, a.valueAt(250_000), 1e-4f)
    }

    @Test fun holdStaysUntilNextKey() {
        val a = AnimatedFloat(0f, listOf(kf(0, 1f, Interp.HOLD), kf(1_000_000, 9f)))
        assertEquals(1f, a.valueAt(999_999), 0f)
        assertEquals(9f, a.valueAt(1_000_000), 0f)
    }

    @Test fun easeInOutMidpointAndEaseInShape() {
        val io = AnimatedFloat(0f, listOf(kf(0, 0f, Interp.EASE_IN_OUT), kf(1_000_000, 10f)))
        assertEquals(5f, io.valueAt(500_000), 1e-2f)
        val ei = AnimatedFloat(0f, listOf(kf(0, 0f, Interp.EASE_IN), kf(1_000_000, 10f)))
        assertTrue(ei.valueAt(250_000) < 2.5f)
    }

    @Test fun setValueOnStaticChangesBase() =
        assertEquals(AnimatedFloat(4f), AnimatedFloat(1f).withValueAt(500, 4f, 10))

    @Test fun setValueNearKeyUpdatesIt_farInsertsSorted() {
        val a = AnimatedFloat(0f, listOf(kf(0, 0f), kf(2_000_000, 10f)))
        val upd = a.withValueAt(5, 3f, 10)
        assertEquals(2, upd.keys.size); assertEquals(3f, upd.keys[0].value, 0f)
        val ins = a.withValueAt(1_000_000, 7f, 10)
        assertEquals(listOf(0L, 1_000_000L, 2_000_000L), ins.keys.map { it.timeUs })
        assertEquals(7f, ins.keys[1].value, 0f)
    }

    @Test fun insertedKeyInheritsPreviousInterp() {
        val a = AnimatedFloat(0f, listOf(kf(0, 0f, Interp.HOLD), kf(2_000_000, 10f)))
        assertEquals(Interp.HOLD, a.withValueAt(1_000_000, 5f, 10).keys[1].interp)
    }

    @Test fun addKeyUsesCurrentValueAndIsIdempotent() {
        val s = AnimatedFloat(3f).withKeyAt(1_000, 10)
        assertEquals(3f, s.keys.single().value, 0f)
        assertEquals(s, s.withKeyAt(1_005, 10))
    }

    @Test fun removingLastKeyMakesItStaticWithThatValue() {
        val a = AnimatedFloat(0f, listOf(kf(0, 8f))).withoutKeyAt(0, 10)
        assertEquals(AnimatedFloat(8f), a)
    }

    @Test fun shiftMovesAllKeys() {
        val a = AnimatedFloat(0f, listOf(kf(0, 0f), kf(1_000, 1f))).shifted(500)
        assertEquals(listOf(500L, 1_500L), a.keys.map { it.timeUs })
    }

    @Test fun prevAndNextKeyTimes() {
        val a = AnimatedFloat(0f, listOf(kf(0, 0f), kf(1_000, 1f), kf(2_000, 2f)))
        assertEquals(0L, a.prevKeyTime(1_000, 10)); assertEquals(2_000L, a.nextKeyTime(1_000, 10))
        assertNull(a.prevKeyTime(0, 10)); assertNull(a.nextKeyTime(2_000, 10))
    }

    @Test fun validityChecksOrderAndFiniteness() {
        assertTrue(AnimatedFloat(0f, listOf(kf(0, 0f), kf(1, 1f))).isValid())
        assertFalse(AnimatedFloat(0f, listOf(kf(5, 0f), kf(1, 1f))).isValid())
        assertFalse(AnimatedFloat(Float.NaN).isValid())
    }
}

class TransformTest {
    @Test fun identityAtDefaults() = assertEquals(TransformValues(), Transform().at(0))

    @Test fun evaluatesAnimatedAndStaticProperties() {
        val t = Transform(
            posX = AnimatedFloat(0f, listOf(Keyframe(0, 0f, Interp.LINEAR), Keyframe(1_000_000, 100f))),
            rotation = AnimatedFloat(45f),
        )
        val v = t.at(500_000)
        assertEquals(50f, v.posX, 1e-3f); assertEquals(45f, v.rotation, 0f); assertEquals(1f, v.scaleX, 0f)
    }

    @Test fun opacityIsClamped() =
        assertEquals(1f, Transform(opacity = AnimatedFloat(5f)).at(0).opacity, 0f)

    @Test fun keyTimesAreMergedSortedAndDistinct() {
        val t = Transform(
            posX = AnimatedFloat(0f, listOf(Keyframe(0, 0f), Keyframe(2_000, 1f))),
            opacity = AnimatedFloat(0f, listOf(Keyframe(1_000, 0f), Keyframe(2_000, 1f))),
        )
        assertEquals(listOf(0L, 1_000L, 2_000L), t.keyTimes())
    }

    @Test fun shiftedMovesEveryProperty() {
        val t = Transform(posY = AnimatedFloat(0f, listOf(Keyframe(0, 1f)))).shifted(300)
        assertEquals(300L, t.posY.keys.single().timeUs)
    }
}

class BezierEditingTest {
    private val lin = Interp.LINEAR
    private fun keys3() = AnimatedFloat(0f, listOf(Keyframe(0, 0f, lin), Keyframe(1_000_000, 5f, lin), Keyframe(2_000_000, 10f, lin)))

    @Test fun withBezierSetsInterpAndClampsX() {
        val k = keys3().withBezierAt(0, 10, 1.7f, 1.56f, -0.3f, 1f).keys[0]
        assertEquals(Interp.BEZIER, k.interp)
        assertEquals(1f, k.bx1, 0f); assertEquals(0f, k.bx2, 0f); assertEquals(1.56f, k.by1, 1e-6f)
    }

    @Test fun withBezierIgnoresMissingKey() = assertEquals(keys3(), keys3().withBezierAt(500_000, 10, .2f, .2f, .8f, .8f))

    @Test fun overshootCurveExceedsTargetValue() {
        val a = AnimatedFloat(0f, listOf(Keyframe(0, 0f, Interp.BEZIER, 0.34f, 1.56f, 0.64f, 1f), Keyframe(1_000_000, 10f)))
        val peak = (1..99).maxOf { a.valueAt(it * 10_000L) }
        assertTrue("puncak $peak", peak > 10.5f)
        assertEquals(10f, a.valueAt(1_000_000), 0f)
    }

    @Test fun customCurveDiffersFromLinear() {
        val c = AnimatedFloat(0f, listOf(Keyframe(0, 0f, Interp.BEZIER, 0.9f, 0f, 1f, 0.5f), Keyframe(1_000_000, 10f)))
        assertTrue(c.valueAt(500_000) < 4f) // lambat di awal
    }

    @Test fun moveKeyClampsBetweenNeighbours() {
        val gap = 100_000L
        assertEquals(1_900_000L, keys3().withKeyMoved(1, 9_000_000, 7f, gap).keys[1].timeUs)
        assertEquals(100_000L, keys3().withKeyMoved(1, -5, 7f, gap).keys[1].timeUs)
        assertEquals(7f, keys3().withKeyMoved(1, 1_200_000, 7f, gap).keys[1].value, 0f)
    }

    @Test fun moveKeyKeepsOrderAndEnds() {
        val m = keys3().withKeyMoved(0, -3_000_000, 1f, 100_000)
        assertEquals(-3_000_000L, m.keys[0].timeUs) // keyframe pertama bebas ke kiri
        assertTrue(m.isValid())
    }

    @Test fun moveKeyOnlyChangesValueWhenNeighboursTooClose() {
        val tight = AnimatedFloat(0f, listOf(Keyframe(0, 0f), Keyframe(50_000, 1f), Keyframe(100_000, 2f)))
        val m = tight.withKeyMoved(1, 70_000, 9f, 100_000)
        assertEquals(50_000L, m.keys[1].timeUs); assertEquals(9f, m.keys[1].value, 0f)
    }

    @Test fun controlPointsMatchNamedInterpolations() {
        assertEquals(null, Keyframe(0, 0f, Interp.HOLD).controlPoints())
        assertEquals(listOf(0f, 0f, 1f, 1f), Keyframe(0, 0f, Interp.LINEAR).controlPoints()!!.toList())
        assertEquals(listOf(0.42f, 0f, 0.58f, 1f), Keyframe(0, 0f, Interp.EASE_IN_OUT).controlPoints()!!.toList())
        assertEquals(listOf(0.1f, 0.2f, 0.3f, 0.4f), Keyframe(0, 0f, Interp.BEZIER, 0.1f, 0.2f, 0.3f, 0.4f).controlPoints()!!.toList())
    }

    @Test fun invalidBezierXRejected() =
        assertFalse(AnimatedFloat(0f, listOf(Keyframe(0, 0f, Interp.BEZIER, 1.5f, 0f, 0.5f, 1f))).isValid())

    @Test fun pointOnCurveHitsEndpointsAndMidpointOfLinear() {
        assertEquals(0f, CubicBezier.point(0f, 0.2f, 0.3f, 0.7f, 0.8f).first, 1e-6f)
        val end = CubicBezier.point(1f, 0.2f, 0.3f, 0.7f, 0.8f)
        assertEquals(1f, end.first, 1e-6f); assertEquals(1f, end.second, 1e-6f)
        val mid = CubicBezier.point(0.5f, 0f, 0f, 1f, 1f)
        assertEquals(0.5f, mid.first, 1e-5f); assertEquals(0.5f, mid.second, 1e-5f)
    }

    @Test fun everyPresetIsValidAndAnchoredAtEnds() {
        for (p in EasePresets.all) {
            assertTrue(p.name, p.x1 in 0f..1f && p.x2 in 0f..1f)
            assertEquals(p.name, 0f, CubicBezier.solve(0f, p.x1, p.y1, p.x2, p.y2), 0f)
            assertEquals(p.name, 1f, CubicBezier.solve(1f, p.x1, p.y1, p.x2, p.y2), 0f)
        }
    }
}

class GraphScaleTest {
    private val s = GraphScale(0, 1_000_000, 0f, 10f, 100f, 50f)

    @Test fun mapsTimeAndValueToPixels() {
        assertEquals(50f, s.x(500_000), 1e-4f)
        assertEquals(0f, s.y(10f), 1e-4f)
        assertEquals(50f, s.y(0f), 1e-4f)
    }

    @Test fun inverseMappingRoundTrips() {
        assertEquals(250_000L, s.timeAt(25f))
        assertEquals(5f, s.valueAt(25f), 1e-4f)
        assertEquals(7.3f, s.valueAt(s.y(7.3f)), 1e-4f)
    }

    @Test fun fitRangePadsAndEnforcesMinimumSpan() {
        val (lo, hi) = GraphScale.fitRange(0f, 10f)
        assertEquals(-1f, lo, 1e-5f); assertEquals(11f, hi, 1e-5f)
        val (a, b) = GraphScale.fitRange(5f, 5f)
        assertEquals(4.5f, a, 1e-5f); assertEquals(5.5f, b, 1e-5f)
    }
}
