package com.vexmotion.timeline

import com.vexmotion.project.LayerDoc
import com.vexmotion.project.MediaRef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TimelineOpsTest {
    private val video = MediaRef("m1", "Klip", MediaRef.VIDEO, "a.mp4", 10_000_000, 1920, 1080)
    private val image = MediaRef("m2", "Foto", MediaRef.IMAGE, "b.jpg", 0, 1000, 1000)
    private fun layer(id: String = "a", start: Long = 0, inUs: Long = 0, dur: Long = 4_000_000) = LayerDoc(id, "m1", "L", start, inUs, dur)

    @Test fun addVideoUsesMediaDuration() {
        val r = TimelineOps.add(emptyList(), "n", video, 2_000_000)
        assertEquals(LayerDoc("n", "m1", "Klip", 2_000_000, 0, 10_000_000), r.single())
    }

    @Test fun addImageUsesDefaultDuration() =
        assertEquals(TimelineOps.DEFAULT_IMAGE_US, TimelineOps.add(emptyList(), "n", image, 0).single().durationUs)

    @Test fun splitProducesContiguousHalves() {
        val r = TimelineOps.split(listOf(layer(start = 1_000_000, inUs = 500_000, dur = 4_000_000)), "a", 3_000_000, "b")!!
        assertEquals(2, r.size)
        assertEquals(LayerDoc("a", "m1", "L", 1_000_000, 500_000, 2_000_000), r[0])
        assertEquals(LayerDoc("b", "m1", "L", 3_000_000, 2_500_000, 2_000_000), r[1])
    }

    @Test fun splitOutsideOrTooCloseToEdgeIsRejected() {
        val l = listOf(layer())
        assertNull(TimelineOps.split(l, "a", 0, "b"))
        assertNull(TimelineOps.split(l, "a", 4_000_000, "b"))
        assertNull(TimelineOps.split(l, "a", 50_000, "b"))
        assertNull(TimelineOps.split(l, "zzz", 2_000_000, "b"))
    }

    @Test fun trimStartCannotGoBeforeMediaStart() {
        val r = TimelineOps.trimStart(listOf(layer(start = 2_000_000, inUs = 1_000_000, dur = 4_000_000)), "a", 0, 10_000_000).single()
        assertEquals(1_000_000, r.startUs); assertEquals(0, r.inUs); assertEquals(5_000_000, r.durationUs)
    }

    @Test fun trimStartCannotPassEnd() {
        val r = TimelineOps.trimStart(listOf(layer()), "a", 10_000_000, 10_000_000).single()
        assertEquals(4_000_000 - TimelineOps.MIN_DURATION_US, r.startUs)
        assertEquals(TimelineOps.MIN_DURATION_US, r.durationUs)
    }

    @Test fun trimEndLimitedByMediaButNotImages() {
        val v = TimelineOps.trimEnd(listOf(layer(inUs = 1_000_000)), "a", 99_000_000, 10_000_000).single()
        assertEquals(9_000_000, v.durationUs)
        val i = TimelineOps.trimEnd(listOf(layer()), "a", 99_000_000, 0).single()
        assertEquals(99_000_000, i.durationUs)
    }

    @Test fun moveClampsAtZero() =
        assertEquals(0, TimelineOps.move(listOf(layer(start = 1_000_000)), "a", -5).single().startUs)

    @Test fun duplicateGoesAboveWithNewId() {
        val r = TimelineOps.duplicate(listOf(layer("a"), layer("c")), "a", "b")!!
        assertEquals(listOf("a", "b", "c"), r.map { it.id })
        assertEquals(r[0].copy(id = "b"), r[1])
    }

    @Test fun reorderSwapsAndIgnoresEdges() {
        val l = listOf(layer("a"), layer("b"), layer("c"))
        assertEquals(listOf("b", "a", "c"), TimelineOps.moveUp(l, "a").map { it.id })
        assertEquals(listOf("a", "c", "b"), TimelineOps.moveDown(l, "c").map { it.id })
        assertEquals(l, TimelineOps.moveUp(l, "c"))
        assertEquals(l, TimelineOps.moveDown(l, "a"))
    }

    @Test fun totalDurationIsLatestEnd() {
        assertEquals(0, TimelineOps.totalDuration(emptyList()))
        assertEquals(7_000_000, TimelineOps.totalDuration(listOf(layer(start = 0), layer("b", start = 3_000_000))))
    }

    @Test fun deleteRemovesLayer() =
        assertNotEquals(true, TimelineOps.delete(listOf(layer("a"), layer("b")), "a").any { it.id == "a" })
}
