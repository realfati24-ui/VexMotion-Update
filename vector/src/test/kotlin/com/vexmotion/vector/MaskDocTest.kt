package com.vexmotion.vector

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MaskDocTest {
    private fun tri() = VectorPath(listOf(PathNode(0f, 0f), PathNode(10f, 0f), PathNode(5f, 8f)), closed = true)
    private fun mask(id: String = "m", mode: MaskMode = MaskMode.ADD, inverted: Boolean = false, opacity: Float = 1f) =
        MaskDoc(id = id, path = tri(), mode = mode, inverted = inverted, opacity = opacity)

    @Test fun maskIsActiveOnlyWithEnoughPointsAndWhenEnabled() {
        assertTrue(mask().isActive)
        assertFalse(mask().copy(enabled = false).isActive)
        assertFalse(MaskDoc("m").isActive) // path kosong: sedang digambar
        assertFalse(MaskDoc("m", path = VectorPath(listOf(PathNode(0f, 0f), PathNode(1f, 1f)))).isActive)
    }

    @Test fun validatorChecksRanges() {
        assertTrue(mask().isValid())
        assertFalse(mask().copy(feather = -1f).isValid())
        assertFalse(mask().copy(feather = MaskDoc.MAX_FEATHER + 1).isValid())
        assertFalse(mask().copy(opacity = 1.5f).isValid())
        assertFalse(mask().copy(opacity = Float.NaN).isValid())
        assertFalse(mask().copy(expansion = 9999f).isValid())
        assertTrue(mask().copy(expansion = -50f).isValid())
        assertFalse(mask().copy(name = "x".repeat(41)).isValid())
        assertFalse(mask().copy(path = VectorPath(listOf(PathNode(Float.NaN, 0f)))).isValid())
    }

    @Test fun listValidationCapsCountAndRejectsDuplicateIds() {
        assertTrue(MaskDoc.listIsValid(emptyList()))
        assertTrue(MaskDoc.listIsValid(List(MaskDoc.MAX_MASKS) { mask("m$it") }))
        assertFalse(MaskDoc.listIsValid(List(MaskDoc.MAX_MASKS + 1) { mask("m$it") }))
        assertFalse(MaskDoc.listIsValid(listOf(mask("a"), mask("a"))))
    }

    // ---- aturan penggabungan ----
    private fun fold(masks: List<MaskDoc>, vararg p: Float): Float {
        val byId = masks.mapIndexed { i, m -> m.id to p[i] }.toMap()
        return MaskMath.fold(masks) { byId.getValue(it.id) }
    }

    @Test fun noActiveMasksMeansFullyVisible() {
        assertEquals(1f, MaskMath.fold(emptyList()) { 0f }, 0f)
        assertEquals(1f, MaskMath.fold(listOf(MaskDoc("m"))) { 0f }, 0f) // path belum jadi: tidak menyembunyikan layer
    }

    @Test fun singleAddShowsOnlyInsideTheShape() {
        val m = listOf(mask())
        assertEquals(1f, fold(m, 1f), 1e-6f)
        assertEquals(0f, fold(m, 0f), 1e-6f)
        assertEquals(0.4f, fold(m, 0.4f), 1e-6f) // tepi berbulu
    }

    @Test fun singleSubtractShowsEverythingExceptTheShape() {
        val m = listOf(mask(mode = MaskMode.SUBTRACT))
        assertEquals(0f, fold(m, 1f), 1e-6f)
        assertEquals(1f, fold(m, 0f), 1e-6f)
    }

    @Test fun singleIntersectShowsOnlyInsideTheShape() {
        val m = listOf(mask(mode = MaskMode.INTERSECT))
        assertEquals(1f, fold(m, 1f), 1e-6f)
        assertEquals(0f, fold(m, 0f), 1e-6f)
    }

    @Test fun invertedAddFlipsTheArea() {
        val m = listOf(mask(inverted = true))
        assertEquals(0f, fold(m, 1f), 1e-6f)
        assertEquals(1f, fold(m, 0f), 1e-6f)
    }

    @Test fun addThenSubtractCutsAHole() {
        val m = listOf(mask("a"), mask("b", MaskMode.SUBTRACT))
        assertEquals(1f, fold(m, 1f, 0f), 1e-6f)  // di dalam A, di luar B
        assertEquals(0f, fold(m, 1f, 1f), 1e-6f)  // di dalam B: lubang
        assertEquals(0f, fold(m, 0f, 0f), 1e-6f)  // di luar A
    }

    @Test fun twoAddsMakeAUnion() {
        val m = listOf(mask("a"), mask("b"))
        assertEquals(1f, fold(m, 1f, 0f), 1e-6f)
        assertEquals(1f, fold(m, 0f, 1f), 1e-6f)
        assertEquals(0f, fold(m, 0f, 0f), 1e-6f)
        assertEquals(0.75f, fold(m, 0.5f, 0.5f), 1e-6f)
    }

    @Test fun addThenIntersectKeepsOnlyTheOverlap() {
        val m = listOf(mask("a"), mask("b", MaskMode.INTERSECT))
        assertEquals(1f, fold(m, 1f, 1f), 1e-6f)
        assertEquals(0f, fold(m, 1f, 0f), 1e-6f)
        assertEquals(0f, fold(m, 0f, 1f), 1e-6f)
    }

    @Test fun opacityFadesTheEffect() {
        assertEquals(0.5f, fold(listOf(mask(opacity = 0.5f)), 1f), 1e-6f)
        // subtract setengah kuat: area mask tinggal separuh terlihat
        assertEquals(0.5f, fold(listOf(mask(mode = MaskMode.SUBTRACT, opacity = 0.5f)), 1f), 1e-6f)
        // intersect dengan opasitas 0 = tidak berpengaruh sama sekali
        assertEquals(1f, fold(listOf(mask("a"), mask("b", MaskMode.INTERSECT, opacity = 0f)), 1f, 0f), 1e-6f)
    }

    @Test fun disabledAndIncompleteMasksAreSkipped() {
        val m = listOf(mask("a"), mask("b", MaskMode.SUBTRACT).copy(enabled = false), MaskDoc("c", mode = MaskMode.SUBTRACT))
        assertEquals(1f, fold(m, 1f, 1f, 1f), 1e-6f)
    }

    @Test fun firstNonAddMaskDecidesTheStartingCoverage() {
        assertEquals(0f, MaskMath.initial(MaskMode.ADD), 0f)
        assertEquals(1f, MaskMath.initial(MaskMode.SUBTRACT), 0f)
        assertEquals(1f, MaskMath.initial(MaskMode.INTERSECT), 0f)
    }
}
