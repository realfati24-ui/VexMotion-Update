package com.vexmotion.project

import com.vexmotion.effects.EffectDoc
import com.vexmotion.text.TextDoc
import com.vexmotion.vector.MaskDoc
import com.vexmotion.vector.MaskMode
import com.vexmotion.vector.PathNode
import com.vexmotion.vector.ShapeDoc
import com.vexmotion.vector.ShapeFactory
import com.vexmotion.vector.VectorPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DocValidatorTest {
    private fun shapeLayer(id: String = "s-1", shape: ShapeDoc = ShapeFactory.create(ShapeDoc.KIND_STAR, 300f)) =
        LayerDoc(id = id, name = "Bintang", startUs = 0, durationUs = 5_000_000, shape = shape)

    private fun fails(doc: ProjectDoc) = runCatching { DocValidator.check(doc) }.exceptionOrNull() is InvalidVexFile

    @Test fun shapeLayerWithoutMediaIsValid() {
        DocValidator.check(testDoc().copy(layers = listOf(shapeLayer())))
    }

    @Test fun emptyPathLayerIsValidWhileItIsBeingDrawn() {
        DocValidator.check(testDoc().copy(layers = listOf(shapeLayer(shape = ShapeFactory.create("path", 100f)))))
    }

    @Test fun mediaLayerStillNeedsExistingMedia() {
        val orphan = LayerDoc(id = "l-1", mediaId = "tidak-ada", name = "x", startUs = 0, durationUs = 1_000_000)
        assertTrue(fails(testDoc().copy(layers = listOf(orphan))))
        val ref = MediaRef("m-1", "Klip", MediaRef.VIDEO, "a.mp4", 1_000_000, 1920, 1080)
        DocValidator.check(testDoc().copy(media = listOf(ref), layers = listOf(orphan.copy(mediaId = "m-1"))))
    }

    @Test fun shapeLayerMustNotAlsoPointAtMediaOrHaveOffset() {
        assertTrue(fails(testDoc().copy(layers = listOf(shapeLayer().copy(mediaId = "m-1")))))
        assertTrue(fails(testDoc().copy(layers = listOf(shapeLayer().copy(inUs = 500)))))
    }

    @Test fun rejectsCorruptShapes() {
        val bad = ShapeDoc(VectorPath(listOf(PathNode(Float.NaN, 0f))))
        assertTrue(fails(testDoc().copy(layers = listOf(shapeLayer(shape = bad)))))
        assertTrue(fails(testDoc().copy(layers = listOf(shapeLayer(shape = ShapeDoc(strokeWidth = -3f))))))
        val tooMany = ShapeDoc(VectorPath(List(VectorPath.MAX_NODES + 1) { PathNode(it.toFloat(), 0f) }))
        assertTrue(fails(testDoc().copy(layers = listOf(shapeLayer(shape = tooMany)))))
    }

    @Test fun versionEightIsCurrentAndNewerIsRejected() {
        assertEquals(8, ProjectDoc.CURRENT_VERSION)
        assertTrue(fails(testDoc().copy(formatVersion = 9)))
        DocValidator.check(testDoc().copy(formatVersion = 7)) // berkas lama tetap diterima
        DocValidator.check(testDoc().copy(formatVersion = 6))
        DocValidator.check(testDoc().copy(formatVersion = 5))
        DocValidator.check(testDoc().copy(formatVersion = 4))
    }

    private fun textLayer(id: String = "t-1", text: TextDoc = TextDoc(text = "Halo")) =
        LayerDoc(id = id, name = "Halo", startUs = 0, durationUs = 5_000_000, text = text)

    @Test fun textLayerWithoutMediaIsValid() {
        DocValidator.check(testDoc().copy(layers = listOf(textLayer())))
        assertTrue(textLayer().isText && textLayer().isGenerated && !textLayer().isShape)
    }

    @Test fun blankTextLayerIsValid() {
        DocValidator.check(testDoc().copy(layers = listOf(textLayer(text = TextDoc(text = "")))))
    }

    @Test fun textLayerMustNotAlsoPointAtMediaOrHaveOffset() {
        assertTrue(fails(testDoc().copy(layers = listOf(textLayer().copy(mediaId = "m-1")))))
        assertTrue(fails(testDoc().copy(layers = listOf(textLayer().copy(inUs = 500)))))
    }

    @Test fun layerCannotBeShapeAndTextAtOnce() {
        assertTrue(fails(testDoc().copy(layers = listOf(textLayer().copy(shape = ShapeFactory.create(ShapeDoc.KIND_STAR, 100f))))))
    }

    @Test fun rejectsCorruptText() {
        assertTrue(fails(testDoc().copy(layers = listOf(textLayer(text = TextDoc(sizePx = Float.NaN))))))
        assertTrue(fails(testDoc().copy(layers = listOf(textLayer(text = TextDoc(text = "x".repeat(TextDoc.MAX_CHARS + 1)))))))
        assertTrue(fails(testDoc().copy(layers = listOf(textLayer(text = TextDoc(fontFamily = "../x"))))))
        assertTrue(fails(testDoc().copy(layers = listOf(textLayer(text = TextDoc(strokeWidth = -2f))))))
    }

    private fun tri() = VectorPath(listOf(PathNode(0f, 0f), PathNode(10f, 0f), PathNode(5f, 8f)), closed = true)
    private fun m(id: String = "m-1") = MaskDoc(id = id, path = tri(), feather = 4f, mode = MaskMode.SUBTRACT)

    @Test fun masksAreValidOnEveryLayerKind() {
        val media = MediaRef("m-1", "Klip", MediaRef.VIDEO, "a.mp4", 1_000_000, 1920, 1080)
        val video = LayerDoc("l-1", "m-1", "Klip", 0, 0, 1_000_000, masks = listOf(m()))
        DocValidator.check(testDoc().copy(media = listOf(media), layers = listOf(video, textLayer().copy(masks = listOf(m())), shapeLayer().copy(masks = listOf(m())))))
    }

    @Test fun incompleteMaskWhileDrawingIsValid() {
        DocValidator.check(testDoc().copy(layers = listOf(textLayer().copy(masks = listOf(MaskDoc("m-1"))))))
    }

    @Test fun rejectsBadMasks() {
        assertTrue(fails(testDoc().copy(layers = listOf(textLayer().copy(masks = listOf(m().copy(feather = -3f)))))))
        assertTrue(fails(testDoc().copy(layers = listOf(textLayer().copy(masks = listOf(m().copy(opacity = 2f)))))))
        assertTrue(fails(testDoc().copy(layers = listOf(textLayer().copy(masks = listOf(m("../x")))))))
        assertTrue(fails(testDoc().copy(layers = listOf(textLayer().copy(masks = listOf(m("a"), m("a")))))))
        assertTrue(fails(testDoc().copy(layers = listOf(textLayer().copy(masks = List(MaskDoc.MAX_MASKS + 1) { m("m$it") })))))
    }

    @Test fun effectsAreValidOnEveryLayerKind() {
        val media = MediaRef("m-1", "Klip", MediaRef.VIDEO, "a.mp4", 1_000_000, 1920, 1080)
        val fx = listOf(EffectDoc("fx-1", "box_blur"), EffectDoc("fx-2", "efek_masa_depan"))
        val video = LayerDoc("l-1", "m-1", "Klip", 0, 0, 1_000_000, effects = fx)
        DocValidator.check(testDoc().copy(media = listOf(media), layers = listOf(video, textLayer().copy(effects = fx), shapeLayer().copy(effects = fx))))
    }

    @Test fun rejectsBadEffects() {
        assertTrue(fails(testDoc().copy(layers = listOf(textLayer().copy(effects = listOf(EffectDoc("../x", "invert")))))))
        assertTrue(fails(testDoc().copy(layers = listOf(textLayer().copy(effects = listOf(EffectDoc("a", "invert"), EffectDoc("a", "invert")))))))
        assertTrue(fails(testDoc().copy(layers = listOf(textLayer().copy(effects = List(EffectDoc.MAX_EFFECTS + 1) { EffectDoc("f$it", "invert") })))))
        val nan = com.vexmotion.animation.AnimatedFloat(Float.NaN)
        assertTrue(fails(testDoc().copy(layers = listOf(textLayer().copy(effects = listOf(EffectDoc("a", "box_blur", params = mapOf("radius" to nan))))))))
    }
}
