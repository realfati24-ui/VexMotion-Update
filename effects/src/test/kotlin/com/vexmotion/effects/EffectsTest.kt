package com.vexmotion.effects

import com.vexmotion.animation.AnimatedFloat
import com.vexmotion.animation.Interp
import com.vexmotion.animation.Keyframe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EffectRegistryTest {
    private val idRe = Regex("^[a-z0-9_]{1,32}$")

    @Test fun catalogIsNotEmptyAndIdsAreUniqueAndSafe() {
        assertTrue(EffectRegistry.all.isNotEmpty())
        assertEquals(EffectRegistry.all.size, EffectRegistry.all.map { it.id }.toSet().size)
        assertTrue(EffectRegistry.all.all { Regex("^[a-z0-9_]{1,64}$").matches(it.id) })
    }

    @Test fun everyDefIsWellFormed() {
        for (d in EffectRegistry.all) {
            assertTrue("${d.id} tanpa lintasan", d.passes.isNotEmpty())
            val ids = d.params.map { it.id } + d.colors.map { it.id }
            assertEquals("${d.id}: id parameter ganda", ids.size, ids.toSet().size)
            assertTrue("${d.id}: id parameter tidak aman", ids.all { idRe.matches(it) })
            assertTrue(d.params.size + d.colors.size <= EffectDoc.MAX_PARAMS)
            for (p in d.params) {
                assertTrue("${d.id}.${p.id}: min < max", p.min < p.max)
                assertTrue("${d.id}.${p.id}: bawaan di luar rentang", p.default in p.min..p.max)
            }
        }
    }

    @Test fun createGivesValidDefaultInstance() {
        for (d in EffectRegistry.all) {
            val e = EffectRegistry.create(d.id, "fx-1")!!
            assertTrue(e.isValid())
            assertTrue(e.params.isEmpty() && e.enabled)
        }
        assertNull(EffectRegistry.create("tidak_ada", "fx-1"))
        assertNull(EffectRegistry.get("tidak_ada"))
    }

    @Test fun everyShaderHasHeaderUniformsAndExactlyOneMain() {
        for (d in EffectRegistry.all) for (i in d.passes.indices) {
            val src = EffectShaders.fragment(d, i)
            assertEquals("${d.id}[$i]: jumlah main", 1, Regex("void\\s+main\\s*\\(").findAll(src).count())
            assertTrue(src.contains("uniform sampler2D uTex;"))
            assertTrue(src.contains("vec4 unpremul("))
            for (p in d.params) assertEquals("${d.id}: deklarasi u_${p.id}", 1, Regex("uniform float u_${p.id};").findAll(src).count())
            for (c in d.colors) assertEquals(1, Regex("uniform vec4 u_${c.id};").findAll(src).count())
            // header harus lebih dulu dari isi lintasan
            assertTrue(src.indexOf("uniform sampler2D uTex;") < src.indexOf("void main"))
        }
    }

    @Test fun noUniformIsDeclaredTwiceAndOrigIsOnlyDeclaredWhenNeeded() {
        val decl = Regex("uniform\\s+\\w+\\s+(\\w+);")
        for (d in EffectRegistry.all) for (i in d.passes.indices) {
            val src = EffectShaders.fragment(d, i)
            val names = decl.findAll(src).map { it.groupValues[1] }.toList()
            assertEquals("${d.id}[$i]: uniform ganda", names.size, names.toSet().size)
            assertEquals("${d.id}[$i]: deklarasi uOrig", d.needsOriginal, "uOrig" in names)
            if (!d.needsOriginal) assertFalse("${d.id}[$i]: memakai uOrig tanpa needsOriginal", src.contains("texture2D(uOrig"))
        }
    }

    @Test fun effectsThatNeedTheOriginalActuallyReadItInTheirLastPass() {
        val needing = EffectRegistry.all.filter { it.needsOriginal }
        assertTrue(needing.map { it.id }.containsAll(listOf("glow", "drop_shadow")))
        for (d in needing) {
            assertTrue("${d.id}: butuh minimal 2 lintasan", d.passes.size >= 2)
            assertTrue("${d.id}: lintasan terakhir tidak membaca uOrig", d.passes.last().body.contains("texture2D(uOrig"))
            // hanya lintasan terakhir yang menumpuk ke gambar asli; lintasan antara bekerja pada hasil sebelumnya
            assertTrue("${d.id}: lintasan antara membaca uOrig", d.passes.dropLast(1).none { it.body.contains("uOrig") })
        }
    }

    @Test fun everyEffectBelongsToAListedCategoryAndCategoriesAreNotEmpty() {
        assertTrue(EffectRegistry.categories.isNotEmpty())
        assertTrue(EffectRegistry.all.all { it.category in EffectRegistry.categories })
        for (c in EffectRegistry.categories) assertTrue(EffectRegistry.inCategory(c).isNotEmpty())
        assertEquals(EffectRegistry.all.size, EffectRegistry.categories.sumOf { EffectRegistry.inCategory(it).size })
    }

    @Test fun choiceParametersAreWholeNumbersMatchingTheirOptions() {
        val choices = EffectRegistry.all.flatMap { d -> d.params.filter { it.isChoice }.map { d to it } }
        assertTrue(choices.isNotEmpty())
        for ((d, p) in choices) {
            assertEquals("${d.id}.${p.id}: min", 0f, p.min, 0f)
            assertEquals("${d.id}.${p.id}: max", (p.options.size - 1).toFloat(), p.max, 0f)
            assertEquals("${d.id}.${p.id}: bawaan bulat", Math.round(p.default).toFloat(), p.default, 0f)
        }
    }

    @Test fun choiceClampRoundsAndLabelsFollowTheValue() {
        val p = EffectRegistry.get("luma_key")!!.params.first { it.id == "mode" }
        assertEquals(0f, p.clamp(0.4f), 0f)
        assertEquals(1f, p.clamp(0.6f), 0f)
        assertEquals(1f, p.clamp(7f), 0f)
        assertEquals(0f, p.clamp(-3f), 0f)
        assertEquals("Gelap", p.optionLabel(0.2f))
        assertEquals("Terang", p.optionLabel(0.9f))
        assertEquals("", EffectRegistry.get("invert")!!.params.first().optionLabel(1f))
    }

    @Test fun gaussianBlurIsSeparableTwoStagesPerAxisAndItsPaddingIsTheLargerRadius() {
        val g = EffectRegistry.get("gaussian_blur")!!
        assertEquals(ShaderLib.GAUSS_PASSES, g.passes.size)
        assertEquals(4, g.passes.size)
        assertEquals(30f, g.padding(mapOf("radius_x" to 30f, "radius_y" to 5f)), 0f)
        assertEquals(30f, g.padding(mapOf("radius_x" to 5f, "radius_y" to 30f)), 0f)
        assertEquals(0f, g.padding(mapOf("radius_x" to 0f, "radius_y" to 0f)), 0f)
        // lintasan 0 dan 2 mendatar (radius_x), 1 dan 3 tegak (radius_y): urutan H, V, H, V
        for (i in 0..3) {
            val body = g.passes[i].body
            val horizontal = i % 2 == 0
            assertTrue("lintasan $i", body.contains(if (horizontal) "u_radius_x" else "u_radius_y"))
            assertFalse("lintasan $i", body.contains(if (horizontal) "u_radius_y" else "u_radius_x"))
            assertTrue("lintasan $i arah", body.contains(if (horizontal) "vec2(1.0, 0.0)" else "vec2(0.0, 1.0)"))
        }
    }

    @Test fun glowAndShadowPaddingCoverTheirSpread() {
        assertEquals(40f, EffectRegistry.get("glow")!!.padding(mapOf("radius" to 40f)), 0f)
        val sh = EffectRegistry.get("drop_shadow")!!
        assertEquals(ShaderLib.GAUSS_PASSES + 1, sh.passes.size) // 4 lintasan blur alfa + penumpukan
        assertEquals(ShaderLib.GAUSS_PASSES + 1, EffectRegistry.get("glow")!!.passes.size)
        assertEquals(30f, sh.padding(mapOf("offset_x" to -20f, "offset_y" to 5f, "blur" to 10f)), 0f)
        assertEquals(10f, sh.padding(mapOf("offset_x" to 0f, "offset_y" to 0f, "blur" to 10f)), 0f)
        assertEquals(25f, EffectRegistry.get("directional_blur")!!.padding(mapOf("length" to 50f)), 0f)
        assertEquals(8f, EffectRegistry.get("wave_warp")!!.padding(mapOf("amplitude" to 8f)), 0f)
        assertEquals(6f, EffectRegistry.get("chromatic_aberration")!!.padding(mapOf("amount" to 6f)), 0f)
    }

    @Test fun shadowOffsetIsAppliedOnlyInTheFirstPass() {
        val sh = EffectRegistry.get("drop_shadow")!!
        assertTrue(sh.passes[0].body.contains("u_offset_x") && sh.passes[0].body.contains("u_offset_y"))
        for (i in 1 until sh.passes.size) assertFalse("lintasan $i", sh.passes[i].body.contains("u_offset_"))
    }

    @Test fun keyingDefaultsAreSensible() {
        val ck = EffectRegistry.get("chroma_key")!!
        assertEquals(0xFF00FF00.toInt(), ck.colors.single { it.id == "key" }.default)
        assertEquals(1, ck.passes.size)
        assertEquals(0f, ck.padding(emptyMap()), 0f)
        assertEquals("Keying", ck.category)
        assertEquals("Keying", EffectRegistry.get("luma_key")!!.category)
    }

    @Test fun timeDependentEffectsAreMarked() {
        assertEquals(setOf("film_grain", "wave_warp"), EffectRegistry.all.filter { it.usesTime }.map { it.id }.toSet())
    }

    /** Menulis semua sumber shader ke folder build/shaders (berkas .frag, diawali `#version 100`) agar CI bisa memeriksanya dengan glslangValidator. */
    @Test fun dumpShadersForExternalValidation() {
        val dir = java.io.File("build/shaders").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        var n = 0
        for (d in EffectRegistry.all) for (i in d.passes.indices) {
            java.io.File(dir, "${d.id}_$i.frag").writeText("#version 100\n" + EffectShaders.fragment(d, i))
            n++
        }
        java.io.File(dir, "pass.vert").writeText("#version 100\n" + EffectShaders.PASS_VERTEX)
        assertTrue(n >= EffectRegistry.all.size)
    }

    @Test fun blurHasTwoPassesAndPaddingFollowsRadius() {
        val blur = EffectRegistry.get("box_blur")!!
        assertEquals(2, blur.passes.size)
        assertEquals(25f, blur.padding(mapOf("radius" to 25f)), 0f)
        assertEquals(0f, EffectRegistry.get("invert")!!.padding(mapOf("amount" to 1f)), 0f)
    }
}

class EffectRuntimeTest {
    private fun doc(type: String, vararg p: Pair<String, AnimatedFloat>, enabled: Boolean = true) =
        EffectDoc("fx-1", type, enabled, p.toMap())

    @Test fun defaultsAreUsedWhenNothingWasChanged() {
        val r = EffectRuntime.evaluate(doc("brightness_contrast"), 0L, 0L)!!
        assertEquals(0f, r.values.getValue("brightness"), 0f)
        assertEquals(0f, r.values.getValue("contrast"), 0f)
        assertEquals(0f, r.padding, 0f)
    }

    @Test fun staticValuesAreClampedToTheRange() {
        val r = EffectRuntime.evaluate(doc("brightness_contrast", "brightness" to AnimatedFloat(9f), "contrast" to AnimatedFloat(-9f)), 0L, 0L)!!
        assertEquals(1f, r.values.getValue("brightness"), 0f)
        assertEquals(-1f, r.values.getValue("contrast"), 0f)
    }

    @Test fun nonFiniteValuesFallBackToTheDefault() {
        val r = EffectRuntime.evaluate(doc("box_blur", "radius" to AnimatedFloat(Float.NaN)), 0L, 0L)!!
        assertEquals(10f, r.values.getValue("radius"), 0f)
    }

    @Test fun keyframesAreInterpolatedAtTheGivenTime() {
        val a = AnimatedFloat(0f, listOf(Keyframe(1_000_000, 0f, Interp.LINEAR), Keyframe(3_000_000, 40f, Interp.LINEAR)))
        val d = doc("box_blur", "radius" to a)
        assertEquals(0f, EffectRuntime.evaluate(d, 0L, 0L)!!.values.getValue("radius"), 1e-4f)
        assertEquals(20f, EffectRuntime.evaluate(d, 2_000_000L, 0L)!!.values.getValue("radius"), 1e-3f)
        assertEquals(40f, EffectRuntime.evaluate(d, 9_000_000L, 0L)!!.values.getValue("radius"), 1e-4f)
    }

    @Test fun animatedPaddingFollowsTheAnimatedRadius() {
        val a = AnimatedFloat(0f, listOf(Keyframe(0, 0f, Interp.LINEAR), Keyframe(1_000_000, 30f, Interp.LINEAR)))
        assertEquals(15f, EffectRuntime.evaluate(doc("box_blur", "radius" to a), 500_000L, 0L)!!.padding, 1e-3f)
    }

    @Test fun disabledAndUnknownEffectsAreSkipped() {
        assertNull(EffectRuntime.evaluate(doc("box_blur", enabled = false), 0L, 0L))
        assertNull(EffectRuntime.evaluate(doc("efek_masa_depan"), 0L, 0L))
        val all = EffectRuntime.evaluateAll(listOf(doc("invert"), doc("efek_masa_depan"), doc("box_blur", enabled = false), doc("box_blur")), 0L, 0L)
        assertEquals(listOf("invert", "box_blur"), all.map { it.type })
    }

    @Test fun timeIsOnlyReportedForTimeDependentEffects() {
        assertEquals(0f, EffectRuntime.evaluate(doc("invert"), 5_000_000L, 1_000_000L)!!.timeSec, 0f)
        assertEquals(4f, EffectRuntime.evaluate(doc("film_grain"), 5_000_000L, 1_000_000L)!!.timeSec, 1e-4f)
        assertEquals(0f, EffectRuntime.evaluate(doc("wave_warp"), 500_000L, 1_000_000L)!!.timeSec, 0f) // sebelum layer mulai: 0
    }

    @Test fun choiceParametersAreRoundedWhenEvaluatedEvenBetweenKeyframes() {
        val a = AnimatedFloat(0f, listOf(Keyframe(0, 0f, Interp.LINEAR), Keyframe(1_000_000, 1f, Interp.LINEAR)))
        val d = doc("luma_key", "mode" to a)
        assertEquals(0f, EffectRuntime.evaluate(d, 300_000L, 0L)!!.values.getValue("mode"), 0f)
        assertEquals(1f, EffectRuntime.evaluate(d, 700_000L, 0L)!!.values.getValue("mode"), 0f)
    }

    @Test fun colorParametersDefaultAndOverride() {
        assertEquals(0xFF00FF00.toInt(), EffectRuntime.evaluate(doc("chroma_key"), 0L, 0L)!!.colors.getValue("key"))
        val custom = EffectDoc("fx-1", "chroma_key", colors = mapOf("key" to 0xFF0000FF.toInt()))
        assertEquals(0xFF0000FF.toInt(), EffectRuntime.evaluate(custom, 0L, 0L)!!.colors.getValue("key"))
    }

    @Test fun shadowPaddingIsAnimatedWithItsParameters() {
        val a = AnimatedFloat(0f, listOf(Keyframe(0, 0f, Interp.LINEAR), Keyframe(1_000_000, 40f, Interp.LINEAR)))
        val d = doc("drop_shadow", "offset_x" to a, "blur" to AnimatedFloat(10f))
        assertEquals(10f + 20f, EffectRuntime.evaluate(d, 500_000L, 0L)!!.padding, 1e-3f)
    }

    @Test fun totalPaddingAddsUpAndIsCapped() {
        fun run(p: Float) = EffectRun("box_blur", emptyMap(), emptyMap(), p, 0f)
        assertEquals(30f, EffectRuntime.totalPadding(listOf(run(10f), run(20f))), 1e-4f)
        assertEquals(EffectRuntime.MAX_PADDING, EffectRuntime.totalPadding(listOf(run(300f), run(300f))), 0f)
        assertEquals(0f, EffectRuntime.totalPadding(emptyList()), 0f)
    }

    @Test fun equalRunsCompareEqualSoUnchangedFramesAreNotRedrawn() {
        val a = EffectRuntime.evaluate(doc("box_blur", "radius" to AnimatedFloat(12f)), 0L, 0L)
        val b = EffectRuntime.evaluate(doc("box_blur", "radius" to AnimatedFloat(12f)), 777L, 0L)
        assertEquals(a, b)
    }
}

class EffectDocTest {
    @Test fun validatorChecksIdsTypesAndKeys() {
        assertTrue(EffectDoc("fx-1", "box_blur").isValid())
        assertFalse(EffectDoc("../x", "box_blur").isValid())
        assertFalse(EffectDoc("fx-1", "Box Blur").isValid())
        assertFalse(EffectDoc("fx-1", "box_blur", params = mapOf("Radius!" to AnimatedFloat(1f))).isValid())
        assertFalse(EffectDoc("fx-1", "box_blur", params = mapOf("radius" to AnimatedFloat(Float.NaN))).isValid())
        assertFalse(EffectDoc("fx-1", "box_blur", colors = mapOf("BAD KEY" to 0)).isValid())
    }

    @Test fun unknownTypeIsStillValidSoNewerFilesKeepTheirEffects() {
        assertTrue(EffectDoc("fx-1", "efek_masa_depan", params = mapOf("kekuatan" to AnimatedFloat(3f))).isValid())
    }

    @Test fun listValidationCapsCountAndRejectsDuplicateIds() {
        assertTrue(EffectDoc.listIsValid(emptyList()))
        assertTrue(EffectDoc.listIsValid(List(EffectDoc.MAX_EFFECTS) { EffectDoc("fx-$it", "invert") }))
        assertFalse(EffectDoc.listIsValid(List(EffectDoc.MAX_EFFECTS + 1) { EffectDoc("fx-$it", "invert") }))
        assertFalse(EffectDoc.listIsValid(listOf(EffectDoc("a", "invert"), EffectDoc("a", "box_blur"))))
    }

    @Test fun shiftedMovesEveryParameterKeyframe() {
        val a = AnimatedFloat(0f, listOf(Keyframe(1_000_000, 0f), Keyframe(2_000_000, 5f)))
        val e = EffectDoc("fx-1", "box_blur", params = mapOf("radius" to a)).shifted(500_000L)
        assertEquals(listOf(1_500_000L, 2_500_000L), e.params.getValue("radius").keys.map { it.timeUs })
        val same = EffectDoc("fx-1", "invert")
        assertEquals(same, same.shifted(1_000L)) // tanpa keyframe: tidak berubah
        assertNotNull(e.shifted(0L))
    }
}

class PassPlannerTest {
    @Test fun noPassesMeansNothingToDo() {
        assertTrue(PassPlanner.plan(emptyList()).isEmpty())
        assertTrue(PassPlanner.plan(listOf(0, 0)).isEmpty())
        assertEquals(0, PassPlanner.finalBuffer(emptyList()))
    }

    @Test fun singlePassReadsBufferZeroAndWritesBufferOne() {
        val s = PassPlanner.plan(listOf(1))
        assertEquals(listOf(PassStep(0, 0, 0, 1)), s)
        assertEquals(1, PassPlanner.finalBuffer(s))
    }

    @Test fun passesAlternateBuffersAcrossEffects() {
        val s = PassPlanner.plan(listOf(2, 1))
        assertEquals(
            listOf(PassStep(0, 0, 0, 1), PassStep(0, 1, 1, 0), PassStep(1, 0, 0, 1)), s,
        )
        assertEquals(1, PassPlanner.finalBuffer(s))
    }

    @Test fun neverReadsAndWritesTheSameBuffer() {
        val s = PassPlanner.plan(listOf(1, 2, 3, 1, 2))
        assertTrue(s.all { it.src != it.dst })
        assertTrue(s.zipWithNext().all { (a, b) -> a.dst == b.src }) // tiap lintasan membaca hasil lintasan sebelumnya
        assertEquals(9, s.size)
        assertEquals(0, s.first().src) // isi layer awal ada di buffer 0
    }

    @Test fun effectsWithoutPassesAreSkippedButKeepIndices() {
        val s = PassPlanner.plan(listOf(0, 1))
        assertEquals(listOf(PassStep(1, 0, 0, 1)), s)
    }

    @Test fun effectNeedingTheOriginalKeepsItsInputBufferUntouched() {
        // glow (3 lintasan) langsung dari isi layer: buffer 0 harus tetap utuh sampai lintasan terakhir
        val s = PassPlanner.plan(listOf(3), listOf(true))
        assertEquals(
            listOf(PassStep(0, 0, 0, 1, 0), PassStep(0, 1, 1, 2, 0), PassStep(0, 2, 2, 1, 0)), s,
        )
        assertTrue(s.none { it.dst == 0 })
        assertEquals(1, PassPlanner.finalBuffer(s))
        assertEquals(3, PassPlanner.buffersNeeded(s))
    }

    @Test fun originalIsTheBufferHoldingTheEffectInputEvenAfterEarlierEffects() {
        val s = PassPlanner.plan(listOf(1, 3, 1), listOf(false, true, false))
        val glow = s.filter { it.effectIndex == 1 }
        assertEquals(1, glow.first().src) // hasil efek pertama ada di buffer 1
        assertTrue(glow.all { it.orig == 1 && it.dst != 1 && it.src != it.dst })
        assertTrue(s.zipWithNext().all { (a, b) -> a.dst == b.src })
        assertEquals(-1, s.first().orig)
        assertEquals(-1, s.last().orig)
    }

    @Test fun twoNeedyEffectsInARowNeverReadAndWriteTheSameBuffer() {
        val s = PassPlanner.plan(listOf(3, 3, 2), listOf(true, true, true))
        assertEquals(8, s.size)
        assertTrue(s.all { it.src != it.dst && it.dst != it.orig && it.dst in 0 until PassPlanner.MAX_BUFFERS })
        assertTrue(s.zipWithNext().all { (a, b) -> a.dst == b.src })
    }

    @Test fun buffersNeededIsTwoWithoutOriginalAndOneWithoutPasses() {
        assertEquals(1, PassPlanner.buffersNeeded(emptyList()))
        assertEquals(2, PassPlanner.buffersNeeded(PassPlanner.plan(listOf(2, 1))))
        assertEquals(2, PassPlanner.buffersNeeded(PassPlanner.plan(listOf(2), listOf(false))))
        assertEquals(3, PassPlanner.buffersNeeded(PassPlanner.plan(listOf(1, 3), listOf(false, true))))
    }

    @Test fun missingNeedsOrigEntriesDefaultToFalseAndEmptyEffectsAreIgnored() {
        assertEquals(PassPlanner.plan(listOf(2, 1)), PassPlanner.plan(listOf(2, 1), emptyList()))
        assertTrue(PassPlanner.plan(listOf(0), listOf(true)).isEmpty())
    }
}
