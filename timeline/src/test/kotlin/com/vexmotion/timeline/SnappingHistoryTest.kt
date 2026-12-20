package com.vexmotion.timeline

import com.vexmotion.project.LayerDoc
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SnappingTest {
    @Test fun snapsWithinThresholdOnly() {
        val c = listOf(0L, 1_000_000L, 2_000_000L)
        assertEquals(1_000_000, Snapping.snap(1_050_000, c, 100_000))
        assertEquals(1_300_000, Snapping.snap(1_300_000, c, 100_000))
    }

    @Test fun moveSnapsEndToCandidate() {
        // klip 1 detik: awalnya mulai di 1.95s (akhir 2.95s); kandidat di 3s -> awal menjadi 2s
        assertEquals(2_000_000, Snapping.snapMove(1_950_000, 1_000_000, listOf(3_000_000L), 100_000))
    }

    @Test fun moveSnapsStartToCandidate() =
        assertEquals(5_000_000, Snapping.snapMove(5_040_000, 1_000_000, listOf(5_000_000L), 100_000))

    @Test fun moveUnchangedWhenFar() =
        assertEquals(4_000_000, Snapping.snapMove(4_000_000, 1_000_000, listOf(9_000_000L), 100_000))

    @Test fun candidatesExcludeOwnLayerAndIncludePlayhead() {
        val ls = listOf(LayerDoc("a", "m", "A", 0, 0, 1_000_000), LayerDoc("b", "m", "B", 2_000_000, 0, 1_000_000))
        val c = Snapping.candidates(ls, "a", 777)
        assertTrue(777L in c); assertTrue(2_000_000L in c); assertTrue(3_000_000L in c)
        assertFalse(1_000_000L in c)
    }
}

class HistoryTest {
    @Test fun undoRedoRoundTrip() {
        val h = History<Int>()
        h.record(1); h.record(2)         // sekarang 3
        assertEquals(2, h.undo(3))
        assertEquals(1, h.undo(2))
        assertNull(h.undo(1))
        assertEquals(2, h.redo(1))
        assertEquals(3, h.redo(2))
        assertNull(h.redo(3))
    }

    @Test fun newEditClearsRedo() {
        val h = History<Int>()
        h.record(1); h.undo(2)
        assertTrue(h.canRedo)
        h.record(5)
        assertFalse(h.canRedo)
    }

    @Test fun limitDropsOldest() {
        val h = History<Int>(limit = 2)
        h.record(1); h.record(2); h.record(3)
        assertEquals(3, h.undo(4)); assertEquals(2, h.undo(3)); assertNull(h.undo(2))
    }
}
