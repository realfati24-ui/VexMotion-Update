package com.vexmotion.animation

import org.junit.Assert.assertEquals
import org.junit.Test

class LayerSpaceTest {
    @Test fun identityKeepsPoint() {
        val v = TransformValues()
        val c = LayerSpace.toCanvas(v, 10f, -20f)
        assertEquals(10f, c.first, 1e-4f)
        assertEquals(-20f, c.second, 1e-4f)
    }

    @Test fun roundTripWithEverything() {
        val v = TransformValues(posX = 120f, posY = -45f, scaleX = 1.5f, scaleY = 0.6f, rotation = 37f, anchorX = 12f, anchorY = -8f)
        for ((x, y) in listOf(0f to 0f, 100f to 50f, -33f to 71f)) {
            val c = LayerSpace.toCanvas(v, x, y)
            val l = LayerSpace.toLocal(v, c.first, c.second)
            assertEquals(x, l.first, 1e-2f)
            assertEquals(y, l.second, 1e-2f)
        }
    }

    @Test fun rotationIsClockwiseOnScreen() {
        // titik di kanan pusat (+X), putar 90 derajat searah jarum jam (Y ke bawah) -> jatuh di bawah pusat (+Y)
        val c = LayerSpace.toCanvas(TransformValues(rotation = 90f), 100f, 0f)
        assertEquals(0f, c.first, 1e-3f)
        assertEquals(100f, c.second, 1e-3f)
    }

    @Test fun anchorIsThePivot() {
        // titik di anchor tidak bergerak oleh skala/rotasi; hanya posisi yang memindahkannya
        val v = TransformValues(posX = 50f, posY = 60f, scaleX = 3f, scaleY = 3f, rotation = 45f, anchorX = 10f, anchorY = 20f)
        val c = LayerSpace.toCanvas(v, 10f, 20f)
        assertEquals(50f, c.first, 1e-3f)
        assertEquals(60f, c.second, 1e-3f)
    }

    @Test fun zeroScaleDoesNotProduceNaN() {
        val l = LayerSpace.toLocal(TransformValues(scaleX = 0f, scaleY = 0f), 5f, 5f)
        assertEquals(true, l.first.isFinite() && l.second.isFinite())
    }
}
