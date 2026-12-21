package com.vexmotion.project

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VexCodecTest {
    @Test fun roundTrip() {
        val doc = testDoc("Proyek Saya")
        assertEquals(doc, VexCodec.decode(VexCodec.encode(doc)))
    }

    @Test fun rejectsGarbage() {
        assertTrue(runCatching { VexCodec.decode("bukan json") }.exceptionOrNull() is InvalidVexFile)
        assertTrue(runCatching { VexCodec.decode("{}") }.exceptionOrNull() is InvalidVexFile)
    }

    @Test fun rejectsNewerVersion() {
        val text = VexCodec.encode(testDoc().copy(formatVersion = 99))
        assertTrue(runCatching { VexCodec.decode(text) }.exceptionOrNull() is InvalidVexFile)
    }

    @Test fun rejectsInvalidSettingsAndUnsafeId() {
        val bad1 = VexCodec.encode(testDoc().copy(width = 0))
        val bad2 = VexCodec.encode(testDoc(id = "../etc"))
        assertTrue(runCatching { VexCodec.decode(bad1) }.exceptionOrNull() is InvalidVexFile)
        assertTrue(runCatching { VexCodec.decode(bad2) }.exceptionOrNull() is InvalidVexFile)
    }

    @Test fun ignoresUnknownFields() {
        val text = VexCodec.encode(testDoc()).replaceFirst("{", "{\"fieldMasaDepan\": 123,")
        assertEquals(testDoc(), VexCodec.decode(text))
    }
}

class VexCodecShapeTest {
    @Test fun shapeLayerSurvivesRoundTrip() {
        val shape = com.vexmotion.vector.ShapeFactory.create(com.vexmotion.vector.ShapeDoc.KIND_ELLIPSE, 300f)
            .copy(strokeWidth = 6f, strokeColor = 0xFF112233.toInt())
        val doc = testDoc().copy(layers = listOf(LayerDoc(id = "s-1", name = "Elips", startUs = 0, durationUs = 5_000_000, shape = shape)))
        assertEquals(doc, VexCodec.decode(VexCodec.encode(doc)))
    }

    @Test fun oldVersionFourLayerJsonStillLoads() {
        // layer v4: mediaId ada, tanpa field "shape"
        val ref = MediaRef("m-1", "Klip", MediaRef.VIDEO, "a.mp4", 1_000_000, 1920, 1080)
        val old = testDoc().copy(formatVersion = 4, media = listOf(ref), layers = listOf(LayerDoc("l-1", "m-1", "Klip", 0, 0, 1_000_000)))
        val text = VexCodec.encode(old).replace(Regex("\\s*\"shape\": null,?"), "")
        val back = VexCodec.decode(text)
        assertEquals(null, back.layers.single().shape)
        assertEquals("m-1", back.layers.single().mediaId)
    }
}

class VexCodecTextTest {
    @Test fun textLayerSurvivesRoundTrip() {
        val t = com.vexmotion.text.TextDoc(
            text = "Baris satu\nBaris \"dua\" \uD83D\uDE00", fontFamily = "serif", bold = true, italic = true, sizePx = 120f,
            fillColor = 0xFF112233.toInt(), strokeWidth = 4f, strokeColor = 0xFFFFFFFF.toInt(),
            align = com.vexmotion.text.TextAlign.RIGHT, lineSpacing = 1.2f, letterSpacing = 0.05f, boxWidth = 800f,
        )
        val doc = testDoc().copy(layers = listOf(LayerDoc(id = "t-1", name = "Baris satu", startUs = 0, durationUs = 5_000_000, text = t)))
        val back = VexCodec.decode(VexCodec.encode(doc))
        assertEquals(doc, back)
        assertEquals(t, back.layers.single().text)
    }

    @Test fun versionFiveLayerWithoutTextFieldStillLoads() {
        val shape = com.vexmotion.vector.ShapeFactory.create(com.vexmotion.vector.ShapeDoc.KIND_RECT, 200f)
        val old = testDoc().copy(formatVersion = 5, layers = listOf(LayerDoc(id = "s-1", name = "Persegi", startUs = 0, durationUs = 1_000_000, shape = shape)))
        val text = VexCodec.encode(old).replace(Regex(",?\\s*\"text\": null"), "")
        assertTrue(!text.contains("\"text\""))
        val back = VexCodec.decode(text)
        assertEquals(null, back.layers.single().text)
        assertEquals(shape, back.layers.single().shape)
    }
}

class VexCodecMaskTest {
    private fun tri() = com.vexmotion.vector.VectorPath(
        listOf(com.vexmotion.vector.PathNode(0f, 0f, outDx = 3f), com.vexmotion.vector.PathNode(10f, 0f, smooth = true), com.vexmotion.vector.PathNode(5f, 8f)), closed = true,
    )

    @Test fun masksSurviveRoundTrip() {
        val masks = listOf(
            com.vexmotion.vector.MaskDoc("m-1", "Mask 1", tri(), com.vexmotion.vector.MaskMode.SUBTRACT, inverted = true, feather = 12f, opacity = 0.8f, expansion = -5f),
            com.vexmotion.vector.MaskDoc("m-2", "Mask 2", tri(), enabled = false),
        )
        val doc = testDoc().copy(layers = listOf(LayerDoc("t-1", name = "Halo", startUs = 0, durationUs = 1_000_000, text = com.vexmotion.text.TextDoc(text = "Halo"), masks = masks)))
        assertEquals(doc, VexCodec.decode(VexCodec.encode(doc)))
    }

    @Test fun versionSixLayerWithoutMasksFieldStillLoads() {
        val old = testDoc().copy(formatVersion = 6, layers = listOf(LayerDoc("t-1", name = "Halo", startUs = 0, durationUs = 1_000_000, text = com.vexmotion.text.TextDoc(text = "Halo"))))
        val text = VexCodec.encode(old).replace(Regex(",?\\s*\"masks\": \\[\\s*\\]"), "")
        assertTrue(!text.contains("\"masks\""))
        assertEquals(emptyList<com.vexmotion.vector.MaskDoc>(), VexCodec.decode(text).layers.single().masks)
    }
}

class VexCodecEffectTest {
    @Test fun effectsSurviveRoundTrip() {
        val blur = com.vexmotion.animation.AnimatedFloat(5f, listOf(
            com.vexmotion.animation.Keyframe(1_000_000, 0f, com.vexmotion.animation.Interp.LINEAR),
            com.vexmotion.animation.Keyframe(2_000_000, 30f, com.vexmotion.animation.Interp.EASE_OUT),
        ))
        val fx = listOf(
            com.vexmotion.effects.EffectDoc("fx-1", "box_blur", params = mapOf("radius" to blur)),
            com.vexmotion.effects.EffectDoc("fx-2", "invert", enabled = false, colors = mapOf("warna" to 0xFF336699.toInt())),
        )
        val doc = testDoc().copy(layers = listOf(LayerDoc("t-1", name = "Halo", startUs = 0, durationUs = 1_000_000, text = com.vexmotion.text.TextDoc(text = "Halo"), effects = fx)))
        assertEquals(doc, VexCodec.decode(VexCodec.encode(doc)))
    }

    @Test fun versionSevenLayerWithoutEffectsFieldStillLoads() {
        val old = testDoc().copy(formatVersion = 7, layers = listOf(LayerDoc("t-1", name = "Halo", startUs = 0, durationUs = 1_000_000, text = com.vexmotion.text.TextDoc(text = "Halo"))))
        val text = VexCodec.encode(old).replace(Regex(",?\\s*\"effects\": \\[\\s*\\]"), "")
        assertTrue(!text.contains("\"effects\""))
        assertEquals(emptyList<com.vexmotion.effects.EffectDoc>(), VexCodec.decode(text).layers.single().effects)
    }
}
