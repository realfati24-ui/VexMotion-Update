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
