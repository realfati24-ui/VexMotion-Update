package com.vexmotion.timeline

import com.vexmotion.animation.AnimatedFloat
import com.vexmotion.animation.Interp
import com.vexmotion.animation.Keyframe
import com.vexmotion.animation.Prop
import com.vexmotion.animation.Transform
import com.vexmotion.project.LayerDoc
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TransformOpsTest {
    private val tol = 16_000L
    private fun layer(t: Transform = Transform()) = LayerDoc("a", "m", "L", 1_000_000, 0, 4_000_000, t)
    private fun tr(l: List<LayerDoc>) = l.single().transform

    @Test fun staticEditChangesBaseOnly() {
        val r = TransformOps.setProp(listOf(layer()), "a", Prop.POS_X, 2_000_000, 120f, tol)
        assertEquals(AnimatedFloat(120f), tr(r).posX)
    }

    @Test fun editingAnimatedPropertyAutoKeys() {
        val anim = Transform(posX = AnimatedFloat(0f, listOf(Keyframe(1_000_000, 0f), Keyframe(3_000_000, 100f))))
        val r = TransformOps.setProp(listOf(layer(anim)), "a", Prop.POS_X, 2_000_000, 40f, tol)
        assertEquals(listOf(1_000_000L, 2_000_000L, 3_000_000L), tr(r).posX.keys.map { it.timeUs })
        assertEquals(40f, tr(r).posX.valueAt(2_000_000), 0f)
    }

    @Test fun setPropsChangesSeveralAtOnce() {
        val r = TransformOps.setProps(listOf(layer()), "a", 0, mapOf(Prop.SCALE_X to 2f, Prop.SCALE_Y to 2f), tol)
        assertEquals(2f, tr(r).scaleX.base, 0f); assertEquals(2f, tr(r).scaleY.base, 0f)
    }

    @Test fun toggleKeyAddsThenRemoves() {
        val on = TransformOps.toggleKey(listOf(layer()), "a", Prop.OPACITY, 1_500_000, tol)
        assertEquals(1, tr(on).opacity.keys.size)
        val off = TransformOps.toggleKey(on, "a", Prop.OPACITY, 1_500_000, tol)
        assertTrue(tr(off).opacity.keys.isEmpty())
    }

    @Test fun setInterpChangesKeyAtTime() {
        val on = TransformOps.toggleKey(listOf(layer()), "a", Prop.ROTATION, 1_000_000, tol)
        val r = TransformOps.setInterp(on, "a", Prop.ROTATION, 1_000_000, tol, Interp.HOLD)
        assertEquals(Interp.HOLD, tr(r).rotation.keys.single().interp)
    }

    @Test fun resetRestoresDefaultAndDropsKeys() {
        val anim = Transform(scaleX = AnimatedFloat(1f, listOf(Keyframe(0, 3f))))
        val r = TransformOps.reset(listOf(layer(anim)), "a", Prop.SCALE_X)
        assertEquals(AnimatedFloat(1f), tr(r).scaleX)
    }

    @Test fun movingLayerShiftsItsKeyframes() {
        val anim = Transform(posX = AnimatedFloat(0f, listOf(Keyframe(1_000_000, 0f), Keyframe(2_000_000, 9f))))
        val r = TimelineOps.move(listOf(layer(anim)), "a", 3_000_000) // geser +2 detik
        assertEquals(listOf(3_000_000L, 4_000_000L), tr(r).posX.keys.map { it.timeUs })
    }

    @Test fun splitKeepsAnimationContinuousOnBothHalves() {
        val anim = Transform(posX = AnimatedFloat(0f, listOf(Keyframe(1_000_000, 0f, Interp.LINEAR), Keyframe(5_000_000, 100f))))
        val r = TimelineOps.split(listOf(layer(anim)), "a", 3_000_000, "b")!!
        assertEquals(r[0].transform.at(3_000_000).posX, r[1].transform.at(3_000_000).posX, 0f)
    }
}

class GraphOpsTest {
    private val tol = 16_000L
    private fun layer(t: Transform) = LayerDoc("a", "m", "L", 0, 0, 4_000_000, t)
    private val anim = Transform(posX = AnimatedFloat(0f, listOf(Keyframe(0, 0f, Interp.LINEAR), Keyframe(2_000_000, 100f))))

    @Test fun setBezierUpdatesOnlyThatKey() {
        val r = TransformOps.setBezier(listOf(layer(anim)), "a", Prop.POS_X, 0, tol, 0.3f, 1.4f, 0.7f, 1f).single().transform.posX
        assertEquals(Interp.BEZIER, r.keys[0].interp); assertEquals(1.4f, r.keys[0].by1, 0f)
        assertEquals(Interp.EASE_IN_OUT, r.keys[1].interp)
    }

    @Test fun moveKeyChangesTimeAndValue() {
        val r = TransformOps.moveKey(listOf(layer(anim)), "a", Prop.POS_X, 1, 1_500_000, 40f, 100_000).single().transform.posX
        assertEquals(1_500_000L, r.keys[1].timeUs); assertEquals(40f, r.keys[1].value, 0f)
    }

    @Test fun movedKeyAffectsEvaluation() {
        val r = TransformOps.moveKey(listOf(layer(anim)), "a", Prop.POS_X, 1, 1_000_000, 100f, 100_000).single().transform
        assertEquals(50f, r.at(500_000).posX, 1e-3f) // linear 0..100 dalam 1 detik
    }
}
