package com.vexmotion.project

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class VexArchiveTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun ref(file: String = "a.mp4") = MediaRef("m-1", "Klip", MediaRef.VIDEO, file, 1_000_000, 1920, 1080)

    @Test fun roundTripWithMedia() {
        val src = tmp.newFolder("src")
        val bytes = ByteArray(5000) { (it * 7).toByte() }
        File(src, "a.mp4").writeBytes(bytes)
        val doc = testDoc().copy(media = listOf(ref()))
        val z = tmp.newFile("x.vex")
        z.outputStream().use { VexArchive.write(doc, src, it) }

        assertTrue(VexArchive.isZip(z))
        val read = VexArchive.readDoc(z)
        assertEquals(doc, read)
        val dest = tmp.newFolder("dst")
        val out = VexArchive.extractMedia(z, read, dest)
        assertEquals(1, out.media.size)
        assertArrayEquals(bytes, File(dest, "a.mp4").readBytes())
    }

    @Test fun missingMediaIsDroppedOnExtract() {
        val doc = testDoc().copy(media = listOf(ref()))
        val z = tmp.newFile("x.vex")
        z.outputStream().use { VexArchive.write(doc, tmp.newFolder("kosong"), it) }
        val out = VexArchive.extractMedia(z, VexArchive.readDoc(z), tmp.newFolder("dst"))
        assertTrue(out.media.isEmpty())
    }

    @Test fun textAndShapeLayersSurviveExtractWithoutMedia() {
        val text = LayerDoc("t-1", name = "Halo", startUs = 0, durationUs = 1_000_000, text = com.vexmotion.text.TextDoc(text = "Halo"))
        val orphan = LayerDoc("l-1", "m-1", "Klip", 0, 0, 1_000_000)
        val doc = testDoc().copy(media = listOf(ref()), layers = listOf(orphan, text))
        val z = tmp.newFile("x.vex")
        z.outputStream().use { VexArchive.write(doc, tmp.newFolder("kosong"), it) } // berkas media tidak ada di arsip
        val out = VexArchive.extractMedia(z, VexArchive.readDoc(z), tmp.newFolder("dst"))
        assertEquals(listOf("t-1"), out.layers.map { it.id }) // layer media yatim dibuang, layer teks tetap
    }

    @Test fun legacyJsonIsNotZip() {
        val f = tmp.newFile("lama.vex")
        f.writeText(VexCodec.encode(testDoc()))
        assertFalse(VexArchive.isZip(f))
    }

    @Test fun zipWithoutProjectJsonIsRejected() {
        val f = tmp.newFile("salah.vex")
        ZipOutputStream(f.outputStream()).use { it.putNextEntry(ZipEntry("lain.txt")); it.write(1); it.closeEntry() }
        assertTrue(runCatching { VexArchive.readDoc(f) }.exceptionOrNull() is InvalidVexFile)
    }

    @Test fun unsafeMediaFileNameIsRejectedByCodec() {
        val text = VexCodec.encode(testDoc().copy(media = listOf(ref("../evil.mp4"))))
        assertTrue(runCatching { VexCodec.decode(text) }.exceptionOrNull() is InvalidVexFile)
    }
}

class LayerValidationTest {
    private val media = MediaRef("m-1", "Klip", MediaRef.VIDEO, "a.mp4", 5_000_000, 1920, 1080)
    private fun layer(media: String = "m-1", dur: Long = 1_000_000) = LayerDoc("l-1", media, "Klip", 0, 0, dur)

    @org.junit.Test fun roundTripWithLayers() {
        val doc = testDoc().copy(media = listOf(media), layers = listOf(layer()))
        org.junit.Assert.assertEquals(doc, VexCodec.decode(VexCodec.encode(doc)))
    }

    @org.junit.Test fun layerWithUnknownMediaIsRejected() {
        val text = VexCodec.encode(testDoc().copy(media = listOf(media), layers = listOf(layer(media = "tidak-ada"))))
        org.junit.Assert.assertTrue(runCatching { VexCodec.decode(text) }.exceptionOrNull() is InvalidVexFile)
    }

    @org.junit.Test fun layerWithZeroDurationIsRejected() {
        val text = VexCodec.encode(testDoc().copy(media = listOf(media), layers = listOf(layer(dur = 0))))
        org.junit.Assert.assertTrue(runCatching { VexCodec.decode(text) }.exceptionOrNull() is InvalidVexFile)
    }

    @org.junit.Test fun extractDropsLayersWhoseMediaIsMissing() {
        val tmp = java.nio.file.Files.createTempDirectory("vex").toFile()
        val doc = testDoc().copy(media = listOf(media), layers = listOf(layer()))
        val z = java.io.File(tmp, "x.vex")
        z.outputStream().use { VexArchive.write(doc, java.io.File(tmp, "kosong").apply { mkdirs() }, it) }
        val out = VexArchive.extractMedia(z, VexArchive.readDoc(z), java.io.File(tmp, "dst"))
        org.junit.Assert.assertTrue(out.layers.isEmpty())
        tmp.deleteRecursively()
    }
}

class TransformPersistenceTest {
    private val media = MediaRef("m-1", "Klip", MediaRef.VIDEO, "a.mp4", 5_000_000, 1920, 1080)
    private fun doc(t: com.vexmotion.animation.Transform) = testDoc().copy(
        media = listOf(media), layers = listOf(LayerDoc("l-1", "m-1", "Klip", 0, 0, 1_000_000, t)),
    )

    @org.junit.Test fun animatedTransformRoundTrips() {
        val t = com.vexmotion.animation.Transform(
            posX = com.vexmotion.animation.AnimatedFloat(
                0f, listOf(
                    com.vexmotion.animation.Keyframe(0, 0f, com.vexmotion.animation.Interp.LINEAR),
                    com.vexmotion.animation.Keyframe(500_000, 90f, com.vexmotion.animation.Interp.BEZIER, 0.1f, 0.2f, 0.3f, 0.9f),
                ),
            ),
            opacity = com.vexmotion.animation.AnimatedFloat(0.5f),
        )
        val d = doc(t)
        org.junit.Assert.assertEquals(d, VexCodec.decode(VexCodec.encode(d)))
    }

    @org.junit.Test fun unsortedKeyframesAreRejected() {
        val bad = com.vexmotion.animation.Transform(
            posX = com.vexmotion.animation.AnimatedFloat(0f, listOf(com.vexmotion.animation.Keyframe(9, 0f), com.vexmotion.animation.Keyframe(1, 1f))),
        )
        org.junit.Assert.assertTrue(runCatching { VexCodec.decode(VexCodec.encode(doc(bad))) }.exceptionOrNull() is InvalidVexFile)
    }

    @org.junit.Test fun layerFromEarlierVersionWithoutTransformStillLoads() {
        val json = """{"format":"vexmotion","formatVersion":3,"id":"id-1","name":"A","width":1920,"height":1080,
            "fpsNum":30,"createdAt":1,"modifiedAt":2,
            "media":[{"id":"m-1","name":"K","kind":"video","fileName":"a.mp4","durationUs":5000000,"width":1920,"height":1080}],
            "layers":[{"id":"l-1","mediaId":"m-1","name":"K","startUs":0,"durationUs":1000000}]}"""
        val d = VexCodec.decode(json)
        org.junit.Assert.assertEquals(com.vexmotion.animation.Transform(), d.layers.single().transform)
    }
}
