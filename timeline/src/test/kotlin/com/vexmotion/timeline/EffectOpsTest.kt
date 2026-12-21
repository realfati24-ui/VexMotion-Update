package com.vexmotion.timeline

import com.vexmotion.animation.Interp
import com.vexmotion.effects.EffectDoc
import com.vexmotion.effects.EffectRegistry
import com.vexmotion.project.LayerDoc
import com.vexmotion.text.TextDoc
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EffectOpsTest {
    private fun base(): List<LayerDoc> = TimelineOps.addText(emptyList(), "t1", TextDoc(text = "Halo"), 0L)
    private fun fx(id: String, type: String = "box_blur") = EffectRegistry.create(type, id)!!
    private fun withFx(id: String = "f1", type: String = "box_blur") = EffectOps.add(base(), "t1", fx(id, type))
    private fun effects(ls: List<LayerDoc>) = ls.first { it.id == "t1" }.effects
    private fun radius(ls: List<LayerDoc>, t: Long = 0L) = effects(ls).first().params.getValue("radius").valueAt(t)

    @Test fun addAppendsAndStopsAtTheLimit() {
        var l = base()
        repeat(EffectDoc.MAX_EFFECTS + 2) { l = EffectOps.add(l, "t1", fx("f$it")) }
        assertEquals(EffectDoc.MAX_EFFECTS, effects(l).size)
        assertEquals("f0", effects(l).first().id)
        assertFalse(EffectOps.canAdd(l.first()))
    }

    @Test fun addIgnoresDuplicateIdAndUnknownLayer() {
        val l = withFx("f1")
        assertEquals(l, EffectOps.add(l, "t1", fx("f1", "invert")))
        assertEquals(l, EffectOps.add(l, "tidak-ada", fx("x")))
    }

    @Test fun removeAndMove() {
        var l = withFx("a")
        l = EffectOps.add(l, "t1", fx("b", "invert"))
        l = EffectOps.add(l, "t1", fx("c", "hue_saturation"))
        assertEquals(listOf("b", "a", "c"), effects(EffectOps.move(l, "t1", "a", +1)).map { it.id })
        assertEquals(listOf("a", "c", "b"), effects(EffectOps.move(l, "t1", "b", +1)).map { it.id })
        assertEquals(l, EffectOps.move(l, "t1", "a", -1)) // sudah paling atas
        assertEquals(l, EffectOps.move(l, "t1", "c", +1)) // sudah paling bawah
        assertEquals(listOf("a", "c"), effects(EffectOps.remove(l, "t1", "b")).map { it.id })
        assertEquals(l, EffectOps.remove(l, "t1", "tidak-ada"))
    }

    @Test fun setEnabledToggles() {
        val off = EffectOps.setEnabled(withFx(), "t1", "f1", false)
        assertFalse(effects(off).single().enabled)
        assertTrue(effects(EffectOps.setEnabled(off, "t1", "f1", true)).single().enabled)
    }

    @Test fun staticParamChangesTheBaseValue() {
        val l = EffectOps.setParam(withFx(), "t1", "f1", "radius", 1_000_000L, 25f, 1000L)
        assertEquals(25f, radius(l), 0f)
        assertEquals(25f, radius(l, 9_000_000L), 0f) // statis: sama di semua waktu
        assertTrue(effects(l).single().isValid())
    }

    @Test fun valuesAreClampedToTheParameterRange() {
        assertEquals(60f, radius(EffectOps.setParam(withFx(), "t1", "f1", "radius", 0L, 9999f, 1000L)), 0f)
        assertEquals(0f, radius(EffectOps.setParam(withFx(), "t1", "f1", "radius", 0L, -5f, 1000L)), 0f)
    }

    @Test fun nonFiniteValueKeepsTheCurrentOne() {
        var l = EffectOps.setParam(withFx(), "t1", "f1", "radius", 0L, 20f, 1000L)
        l = EffectOps.setParam(l, "t1", "f1", "radius", 0L, Float.NaN, 1000L)
        assertEquals(20f, radius(l), 0f)
    }

    @Test fun toggleKeyMakesParameterAnimatedAndAutoKeys() {
        var l = EffectOps.setParam(withFx(), "t1", "f1", "radius", 0L, 10f, 1000L)
        l = EffectOps.toggleKey(l, "t1", "f1", "radius", 1_000_000L, 1000L)
        assertEquals(1, effects(l).single().params.getValue("radius").keys.size)
        l = EffectOps.setParam(l, "t1", "f1", "radius", 1_000_000L, 30f, 1000L) // mengubah keyframe yang ada
        l = EffectOps.setParam(l, "t1", "f1", "radius", 3_000_000L, 50f, 1000L) // auto-key di waktu baru
        val a = effects(l).single().params.getValue("radius")
        assertEquals(listOf(1_000_000L, 3_000_000L), a.keys.map { it.timeUs })
        assertEquals(30f, a.valueAt(1_000_000L), 0f)
        assertEquals(50f, a.valueAt(3_000_000L), 0f)
        l = EffectOps.toggleKey(l, "t1", "f1", "radius", 3_000_000L, 1000L) // hapus
        assertEquals(1, effects(l).single().params.getValue("radius").keys.size)
    }

    @Test fun setInterpChangesTheSegmentThatStartsAtTheKey() {
        var l = EffectOps.toggleKey(withFx(), "t1", "f1", "radius", 0L, 1000L)
        l = EffectOps.setInterp(l, "t1", "f1", "radius", 0L, 1000L, Interp.HOLD)
        assertEquals(Interp.HOLD, effects(l).single().params.getValue("radius").keys.single().interp)
    }

    @Test fun resetParamDropsValueAndKeys() {
        var l = EffectOps.toggleKey(withFx(), "t1", "f1", "radius", 0L, 1000L)
        l = EffectOps.resetParam(l, "t1", "f1", "radius")
        assertTrue(effects(l).single().params.isEmpty())
        l = EffectOps.setParam(withFx(), "t1", "f1", "radius", 0L, 33f, 1000L)
        assertTrue(effects(EffectOps.resetAll(l, "t1", "f1")).single().params.isEmpty())
    }

    @Test fun unknownParameterOfAKnownEffectIsIgnored() {
        val l = withFx()
        assertEquals(l, EffectOps.setParam(l, "t1", "f1", "tidak_ada", 0L, 5f, 1000L))
        assertEquals(l, EffectOps.toggleKey(l, "t1", "f1", "tidak_ada", 0L, 1000L))
    }

    @Test fun effectsOfUnknownTypeKeepTheirParametersWhenEdited() {
        val future = EffectDoc("fx9", "efek_masa_depan")
        val l = EffectOps.add(base(), "t1", future)
        val r = EffectOps.setParam(l, "t1", "fx9", "kekuatan", 0L, 4f, 1000L)
        assertEquals(4f, effects(r).single().params.getValue("kekuatan").base, 0f)
        assertTrue(effects(r).single().isValid())
    }

    @Test fun setColorOnlyForKnownColorParameters() {
        val l = withFx()
        assertEquals(l, EffectOps.setColor(l, "t1", "f1", "warna", 0xFF112233.toInt())) // box_blur tidak punya parameter warna
    }

    @Test fun opsAreIdempotentOnTheBaseList() {
        val b = withFx()
        assertEquals(EffectOps.setParam(b, "t1", "f1", "radius", 0L, 40f, 1000L), EffectOps.setParam(b, "t1", "f1", "radius", 0L, 40f, 1000L))
    }

    @Test fun movingALayerShiftsEffectKeyframesWithIt() {
        var l = EffectOps.toggleKey(withFx(), "t1", "f1", "radius", 1_000_000L, 1000L)
        l = EffectOps.setParam(l, "t1", "f1", "radius", 2_000_000L, 20f, 1000L)
        val moved = TimelineOps.move(l, "t1", 3_000_000L)
        assertEquals(listOf(4_000_000L, 5_000_000L), effects(moved).single().params.getValue("radius").keys.map { it.timeUs })
    }

    @Test fun splitAndDuplicateCopyEffects() {
        val l = withFx()
        assertEquals(effects(l), TimelineOps.split(l, "t1", 2_000_000L, "t2")!![1].effects)
        assertEquals(effects(l), TimelineOps.duplicate(l, "t1", "t3")!![1].effects)
    }
}
