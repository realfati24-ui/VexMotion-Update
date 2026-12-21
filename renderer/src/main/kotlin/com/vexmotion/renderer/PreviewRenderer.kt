package com.vexmotion.renderer

import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import android.opengl.Matrix
import android.os.Handler
import android.view.Surface
import com.vexmotion.animation.TransformValues
import com.vexmotion.effects.EffectRegistry
import com.vexmotion.effects.EffectRun
import com.vexmotion.effects.EffectRuntime
import com.vexmotion.effects.EffectShaders
import com.vexmotion.effects.PassPlanner
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.ceil
import kotlin.math.max

/**
 * Menggambar banyak layer (tekstur OES untuk video, tekstur 2D untuk gambar) ke kanvas proyek, belakang ke depan,
 * masing-masing aspect-fit. Seluruh state hanya disentuh dari thread GL; fungsi publik memakai queueEvent.
 * Catatan: queueEvent bisa berjalan sebelum konteks GL ada, jadi pekerjaan GL hanya dilakukan bila [glReady].
 */
internal class PreviewRenderer(
    private val glView: GLSurfaceView,
    private val main: Handler,
    private val onError: (String) -> Unit,
    private val onSurface: (id: String, surface: Surface, gate: FrameGate) -> Unit,
) : GLSurfaceView.Renderer {

    private class Slot(val id: String, val isVideo: Boolean, var w: Int, var h: Int) {
        val gate = FrameGate()
        var oesTex = 0
        var imgTex = 0
        var st: SurfaceTexture? = null
        var surface: Surface? = null
        val texMat = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
        var hasFrame = false
        var bitmap: Bitmap? = null
        // layer bentuk dan teks (hasil rasterisasi): bitmap menutupi persegi (qw x qh piksel kanvas) berpusat di (offX, offY) pada ruang lokal layer
        var shape = false
        var offX = 0f
        var offY = 0f
        var qw = 1f
        var qh = 1f
        // mask: bitmap cakupan (alfa) yang menutupi persegi gambar layer; diunggah sebagai tekstur kedua
        var maskBmp: Bitmap? = null
        var maskTex = 0
    }

    private val slots = LinkedHashMap<String, Slot>()
    private var drawList: List<DrawItem> = emptyList()
    private val mvp = FloatArray(16)
    private var glReady = false
    private var progOes = 0
    private var prog2d = 0
    private var progOesMask = 0
    private var prog2dMask = 0
    private var surfW = 1
    private var surfH = 1
    private var canvasW = 1920
    private var canvasH = 1080
    private val flipMat = FloatArray(16)
    private val fxMat = FloatArray(16)
    private val identityMat = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
    // efek (Tahap 11): program per jenis efek (satu per lintasan), pasangan target render (ping-pong) per ukuran
    private val fxPrograms = HashMap<String, IntArray>()
    private val failedFx = HashSet<String>()
    private val targetPool = LinkedHashMap<String, ArrayList<Target>>(8, 0.75f, true)
    private var fxUnavailable = false
    private val verts: FloatBuffer = ByteBuffer.allocateDirect(16 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
        put(floatArrayOf(-1f, -1f, 0f, 0f, 1f, -1f, 1f, 0f, -1f, 1f, 0f, 1f, 1f, 1f, 1f, 1f))
        position(0)
    }

    init {
        Matrix.setIdentityM(flipMat, 0)
        Matrix.translateM(flipMat, 0, 0f, 1f, 0f)
        Matrix.scaleM(flipMat, 0, 1f, -1f, 1f) // bitmap: baris pertama = atas
    }

    // ---- dipanggil dari thread mana pun ----
    fun setCanvas(w: Int, h: Int) = glView.queueEvent {
        canvasW = w.coerceAtLeast(1); canvasH = h.coerceAtLeast(1); glView.requestRender()
    }

    fun declare(id: String, isVideo: Boolean, w: Int, h: Int) = glView.queueEvent {
        val s = slots[id]
        if (s == null) {
            val n = Slot(id, isVideo, w.coerceAtLeast(1), h.coerceAtLeast(1))
            slots[id] = n
            if (glReady) initSlotGl(n)
        } else { s.w = w.coerceAtLeast(1); s.h = h.coerceAtLeast(1) }
    }

    fun declareShape(id: String) = glView.queueEvent {
        if (slots[id] != null) return@queueEvent
        val n = Slot(id, false, 1, 1).also { it.shape = true }
        slots[id] = n
        if (glReady) initSlotGl(n)
    }

    /** Mengganti bitmap bentuk. [r] null = tidak ada yang digambar (path belum punya segmen). */
    fun setShapeRaster(id: String, r: ShapeRaster?) = glView.queueEvent {
        val s = slots[id] ?: return@queueEvent
        if (r == null) {
            s.bitmap = null
        } else {
            s.bitmap = r.bitmap
            s.offX = r.offX; s.offY = r.offY; s.qw = r.wUnits; s.qh = r.hUnits
            if (glReady) uploadBitmap(s)
        }
        glView.requestRender()
    }

    /** Mengganti bitmap mask layer. [b] null = tanpa mask. Bitmap lama langsung didaur ulang (hanya dipakai thread GL). */
    fun setMaskRaster(id: String, b: Bitmap?) = glView.queueEvent {
        val s = slots[id] ?: return@queueEvent
        val old = s.maskBmp
        s.maskBmp = b
        if (b != null && glReady) uploadMask(s)
        if (old != null && old !== b) old.recycle()
        glView.requestRender()
    }

    fun setBitmap(id: String, b: Bitmap) = glView.queueEvent {
        val s = slots[id] ?: return@queueEvent
        s.bitmap = b
        if (glReady) uploadBitmap(s)
        glView.requestRender()
    }

    fun resetFrame(id: String) = glView.queueEvent { slots[id]?.hasFrame = false }

    fun setDrawList(items: List<DrawItem>) = glView.queueEvent { drawList = items; glView.requestRender() }

    fun removeSlot(id: String) = glView.queueEvent {
        slots.remove(id)?.let { releaseSlot(it) }
        drawList = drawList.filter { it.id != id }
        glView.requestRender()
    }

    fun markGlLost() = glView.queueEvent { glReady = false }

    fun releaseAll() = glView.queueEvent {
        slots.values.forEach { releaseSlot(it) }
        slots.clear()
        clearFxTargets(deleteGl = glReady)
    }

    // ---- thread GL ----
    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        // objek GL efek milik konteks lama (sudah mati); dibuat ulang saat dibutuhkan
        fxPrograms.clear(); failedFx.clear(); targetPool.clear(); fxUnavailable = false
        progOes = GlUtil.program(VERTEX, FRAGMENT_OES)
        prog2d = GlUtil.program(VERTEX, FRAGMENT_2D)
        progOesMask = GlUtil.program(VERTEX, FRAGMENT_OES_MASK)
        prog2dMask = GlUtil.program(VERTEX, FRAGMENT_2D_MASK)
        glReady = true
        for (s in slots.values) {
            // objek GL lama milik konteks yang sudah mati; buat ulang
            s.st?.release(); s.surface?.release(); s.st = null; s.surface = null
            s.oesTex = 0; s.imgTex = 0; s.maskTex = 0
            initSlotGl(s)
        }
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        surfW = width.coerceAtLeast(1); surfH = height.coerceAtLeast(1)
    }

    private fun initSlotGl(s: Slot) {
        s.hasFrame = false
        if (s.isVideo) {
            s.oesTex = GlUtil.texture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES)
            val t = SurfaceTexture(s.oesTex)
            t.setOnFrameAvailableListener({ glView.queueEvent { consumeFrame(s) } }, main)
            s.st = t
            val sf = Surface(t)
            s.surface = sf
            onSurface(s.id, sf, s.gate)
        } else {
            if (s.bitmap != null) uploadBitmap(s)
        }
        if (s.maskBmp != null) uploadMask(s)
    }

    private fun consumeFrame(s: Slot) {
        try {
            s.st?.updateTexImage()
            s.st?.getTransformMatrix(s.texMat)
            s.hasFrame = true
        } catch (e: RuntimeException) {
            // SurfaceTexture sudah dilepas
        } finally {
            s.gate.signal()
        }
        glView.requestRender()
    }

    private fun uploadBitmap(s: Slot) {
        val b = s.bitmap ?: return
        if (s.imgTex == 0) s.imgTex = GlUtil.texture(GLES20.GL_TEXTURE_2D)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, s.imgTex)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, b, 0)
        if (!s.shape) { s.w = b.width; s.h = b.height }
    }

    private fun uploadMask(s: Slot) {
        val b = s.maskBmp ?: return
        if (s.maskTex == 0) s.maskTex = GlUtil.texture(GLES20.GL_TEXTURE_2D)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, s.maskTex)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, b, 0)
    }

    private fun releaseSlot(s: Slot) {
        s.st?.release(); s.surface?.release(); s.st = null; s.surface = null
        if (glReady) {
            val t = intArrayOf(s.oesTex, s.imgTex, s.maskTex).filter { it != 0 }.toIntArray()
            if (t.isNotEmpty()) GLES20.glDeleteTextures(t.size, t, 0)
        }
    }

    override fun onDrawFrame(gl: GL10?) {
        val a = canvasW.toFloat() / canvasH
        var vw = surfW
        var vh = (surfW / a).toInt().coerceAtLeast(1)
        if (vh > surfH) { vh = surfH; vw = (surfH * a).toInt().coerceAtLeast(1) }
        val vx = (surfW - vw) / 2
        val vy = (surfH - vh) / 2

        GLES20.glViewport(0, 0, surfW, surfH)
        GLES20.glClearColor(0.04f, 0.04f, 0.05f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        GLES20.glEnable(GLES20.GL_SCISSOR_TEST)
        GLES20.glScissor(vx, vy, vw, vh)
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        GLES20.glViewport(vx, vy, vw, vh) // scissor tetap aktif: layer yang keluar kanvas terpotong

        for (item in drawList) {
            val s = slots[item.id] ?: continue
            val src = sourceOf(s) ?: continue
            if (item.fx.isNotEmpty() && drawWithFx(src, item, vx, vy, vw, vh)) continue
            draw(src.prog, src.target, src.tex, src.mat, src.qw, src.qh, src.ox, src.oy, item.v, src.maskTex)
        }
        GLES20.glDisable(GLES20.GL_SCISSOR_TEST)
    }

    /**
     * [quadW]/[quadH] = ukuran persegi yang digambar dalam piksel kanvas (sebelum transform layer); ([offX],[offY]) = pusat persegi
     * pada ruang lokal layer (0,0 untuk media). Anchor dan posisi berlaku pada ruang lokal itu.
     */
    private fun draw(prog: Int, target: Int, tex: Int, mat: FloatArray, quadW: Float, quadH: Float, offX: Float, offY: Float, v: TransformValues, maskTex: Int = 0) {
        // Urutan: NDC * posisi * rotasi * skala * (-anchor) * (pusat persegi) * ukuran. Media: persegi = aspect-fit di kanvas.
        Matrix.setIdentityM(mvp, 0)
        Matrix.scaleM(mvp, 0, 2f / canvasW, -2f / canvasH, 1f) // sumbu Y ke bawah, asal di tengah
        Matrix.translateM(mvp, 0, v.posX, v.posY, 0f)
        Matrix.rotateM(mvp, 0, v.rotation, 0f, 0f, 1f)
        Matrix.scaleM(mvp, 0, v.scaleX, v.scaleY, 1f)
        Matrix.translateM(mvp, 0, -v.anchorX + offX, -v.anchorY + offY, 0f)
        Matrix.scaleM(mvp, 0, quadW / 2f, quadH / 2f, 1f)
        drawQuad(prog, target, tex, mat, mvp, v.opacity.coerceIn(0f, 1f), maskTex)
    }

    /** Menggambar kuad (-1..1) dengan matriks [mvpM] ke framebuffer yang sedang aktif, dicampur premultiplied alpha. */
    private fun drawQuad(prog: Int, target: Int, tex: Int, texMat: FloatArray, mvpM: FloatArray, alpha: Float, maskTex: Int) {
        GLES20.glUseProgram(prog)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(target, tex)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(prog, "uTex"), 0)
        if (maskTex != 0) {
            GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, maskTex)
            GLES20.glUniform1i(GLES20.glGetUniformLocation(prog, "uMask"), 1)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        }
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(prog, "uTexMat"), 1, false, texMat, 0)
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(prog, "uMvp"), 1, false, mvpM, 0)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(prog, "uAlpha"), alpha)

        val pos = GLES20.glGetAttribLocation(prog, "aPos")
        val tc = GLES20.glGetAttribLocation(prog, "aTex")
        verts.position(0)
        GLES20.glVertexAttribPointer(pos, 2, GLES20.GL_FLOAT, false, 16, verts)
        GLES20.glEnableVertexAttribArray(pos)
        verts.position(2)
        GLES20.glVertexAttribPointer(tc, 2, GLES20.GL_FLOAT, false, 16, verts)
        GLES20.glEnableVertexAttribArray(tc)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glDisableVertexAttribArray(pos)
        GLES20.glDisableVertexAttribArray(tc)
    }

    // ---------------- efek (Tahap 11) ----------------

    /** Sumber gambar sebuah layer: program, tekstur, dan persegi gambarnya di ruang lokal (sudah termasuk mask bila ada). */
    private class Src(
        val prog: Int, val target: Int, val tex: Int, val mat: FloatArray,
        val qw: Float, val qh: Float, val ox: Float, val oy: Float, val maskTex: Int,
    )

    /** Satu target render: tekstur RGBA + framebuffer. */
    private class Target(val w: Int, val h: Int) {
        var fbo = 0
        var tex = 0
    }

    private fun sourceOf(s: Slot): Src? {
        val mt = if (s.maskBmp != null) s.maskTex else 0 // 0 = tanpa mask (atau belum terunggah)
        return when {
            s.isVideo -> if (s.hasFrame && s.oesTex != 0) {
                val fit = minOf(canvasW.toFloat() / s.w, canvasH.toFloat() / s.h)
                Src(if (mt != 0) progOesMask else progOes, GLES11Ext.GL_TEXTURE_EXTERNAL_OES, s.oesTex, s.texMat, s.w * fit, s.h * fit, 0f, 0f, mt)
            } else null
            s.shape -> if (s.bitmap != null && s.imgTex != 0)
                Src(if (mt != 0) prog2dMask else prog2d, GLES20.GL_TEXTURE_2D, s.imgTex, flipMat, s.qw, s.qh, s.offX, s.offY, mt)
            else null
            s.imgTex != 0 -> {
                val fit = minOf(canvasW.toFloat() / s.w, canvasH.toFloat() / s.h)
                Src(if (mt != 0) prog2dMask else prog2d, GLES20.GL_TEXTURE_2D, s.imgTex, flipMat, s.w * fit, s.h * fit, 0f, 0f, mt)
            }
            else -> null
        }
    }

    /**
     * Menggambar layer dengan rantai efeknya, urutan: sumber (+ mask) -> efek 1 -> efek 2 -> ... -> transform dan opasitas.
     * Isi layer dirender ke tekstur kerja berukuran persegi gambar ditambah ruang tambahan (padding) di sekelilingnya, tiap
     * lintasan efek membaca satu tekstur dan menulis ke yang lain (ping-pong), lalu hasilnya digambar ke layar lewat
     * transform layer seperti layer biasa. Tekstur kerja berorientasi ruang lokal: baris pertama = tepi atas persegi.
     * Mengembalikan false bila tidak ada efek yang bisa dijalankan; pemanggil lalu menggambar layer tanpa efek.
     */
    private fun drawWithFx(src: Src, item: DrawItem, vx: Int, vy: Int, vw: Int, vh: Int): Boolean {
        if (fxUnavailable) return false
        val active = ArrayList<Pair<EffectRun, IntArray>>()
        for (r in item.fx) {
            val progs = programsFor(r.type) ?: continue
            active += r to progs
        }
        if (active.isEmpty()) return false

        val pad = EffectRuntime.totalPadding(active.map { it.first })
        val fw = src.qw + 2f * pad
        val fh = src.qh + 2f * pad
        // piksel tekstur kerja per satuan kanvas: mengikuti skala preview, dibatasi ukuran maksimum
        var ppu = (vw.toFloat() / canvasW).coerceIn(0.05f, 4f)
        var bw = ceil(fw * ppu).toInt().coerceAtLeast(1)
        var bh = ceil(fh * ppu).toInt().coerceAtLeast(1)
        val big = max(bw, bh)
        if (big > MAX_FX_DIM) {
            ppu *= MAX_FX_DIM.toFloat() / big
            bw = ceil(fw * ppu).toInt().coerceIn(1, MAX_FX_DIM)
            bh = ceil(fh * ppu).toInt().coerceIn(1, MAX_FX_DIM)
        }
        val defs = active.map { checkNotNull(EffectRegistry.get(it.first.type)) { "efek ${it.first.type} hilang dari registri" } }
        val steps = PassPlanner.plan(active.map { it.second.size }, defs.map { it.needsOriginal })
        val pair = targetsFor(bw, bh, PassPlanner.buffersNeeded(steps)) ?: return false

        // 1) sumber (dengan mask) -> buffer 0, di tengah ruang tambahan
        GLES20.glDisable(GLES20.GL_SCISSOR_TEST) // scissor kanvas berlaku juga untuk FBO; matikan selama render ke tekstur
        GLES20.glViewport(0, 0, bw, bh)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, pair[0].fbo)
        GLES20.glClearColor(0f, 0f, 0f, 0f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        Matrix.setIdentityM(fxMat, 0)
        Matrix.scaleM(fxMat, 0, src.qw / fw, src.qh / fh, 1f) // tanpa pembalikan sumbu: y lokal terkecil = baris pertama tekstur
        drawQuad(src.prog, src.target, src.tex, src.mat, fxMat, 1f, src.maskTex)

        // 2) lintasan efek, bergantian antar dua buffer
        for (st in steps) {
            val (run, progs) = active[st.effectIndex]
            val def = defs[st.effectIndex]
            val prog = progs[st.passIndex]
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, pair[st.dst].fbo)
            GLES20.glUseProgram(prog)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, pair[st.src].tex)
            GLES20.glUniform1i(GLES20.glGetUniformLocation(prog, "uTex"), 0)
            if (st.orig >= 0) {
                // gambar asli efek ini (belum tertimpa lintasannya) di unit 1, untuk efek seperti glow dan bayangan
                GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, pair[st.orig].tex)
                GLES20.glUniform1i(GLES20.glGetUniformLocation(prog, "uOrig"), 1)
                GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            }
            GLES20.glUniform2f(GLES20.glGetUniformLocation(prog, "uSize"), bw.toFloat(), bh.toFloat())
            GLES20.glUniform2f(GLES20.glGetUniformLocation(prog, "uTexel"), 1f / bw, 1f / bh)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(prog, "uPxPerUnit"), ppu)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(prog, "uTime"), run.timeSec)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(prog, "uPass"), st.passIndex.toFloat())
            for (p in def.params) {
                GLES20.glUniform1f(GLES20.glGetUniformLocation(prog, EffectShaders.uniformName(p.id)), run.values[p.id] ?: p.default)
            }
            for (c in def.colors) {
                val argb = run.colors[c.id] ?: c.default
                GLES20.glUniform4f(
                    GLES20.glGetUniformLocation(prog, EffectShaders.uniformName(c.id)),
                    ((argb shr 16) and 0xFF) / 255f, ((argb shr 8) and 0xFF) / 255f, (argb and 0xFF) / 255f, ((argb shr 24) and 0xFF) / 255f,
                )
            }
            val pos = GLES20.glGetAttribLocation(prog, "aPos")
            verts.position(0)
            GLES20.glVertexAttribPointer(pos, 2, GLES20.GL_FLOAT, false, 16, verts)
            GLES20.glEnableVertexAttribArray(pos)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            GLES20.glDisableVertexAttribArray(pos)
        }

        // 3) hasil akhir ke layar lewat transform layer; persegi gambar kini selebar sumber + ruang tambahan
        val last = pair[PassPlanner.finalBuffer(steps)]
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        GLES20.glViewport(vx, vy, vw, vh)
        GLES20.glEnable(GLES20.GL_SCISSOR_TEST)
        draw(prog2d, GLES20.GL_TEXTURE_2D, last.tex, identityMat, fw, fh, src.ox, src.oy, item.v)
        return true
    }

    /** Program tiap lintasan sebuah efek; dibuat saat pertama dipakai. Null bila efek tidak dikenal atau gagal dikompilasi. */
    private fun programsFor(type: String): IntArray? {
        if (type in failedFx) return null
        fxPrograms[type]?.let { return it }
        val def = EffectRegistry.get(type)
        if (def == null) { failedFx += type; return null }
        return try {
            val ps = IntArray(def.passes.size) { i -> GlUtil.program(EffectShaders.PASS_VERTEX, EffectShaders.fragment(def, i)) }
            fxPrograms[type] = ps
            ps
        } catch (e: RuntimeException) {
            failedFx += type
            main.post { onError("Efek \"${def.name}\" tidak bisa dijalankan di perangkat ini dan dilewati.") }
            null
        }
    }

    /**
     * Target render berukuran [w] x [h] (dipakai ulang antar layer), sedikitnya [count] (2, atau 3 bila ada efek yang butuh
     * gambar aslinya). Buffer ketiga baru dibuat saat dibutuhkan pertama kali. Null bila gagal dibuat.
     */
    private fun targetsFor(w: Int, h: Int, count: Int): List<Target>? {
        val need = count.coerceIn(2, PassPlanner.MAX_BUFFERS)
        val key = "${w}x$h"
        val have = targetPool[key]
        if (have != null && have.size >= need) return have
        if (have == null) {
            while (targetPool.size >= MAX_FX_POOL) {
                val oldest = targetPool.entries.first()
                oldest.value.forEach { deleteTarget(it) }
                targetPool.remove(oldest.key)
            }
        }
        val list = have ?: ArrayList()
        while (list.size < need) {
            val t = createTarget(w, h)
            if (t == null) {
                // gagal (memori GPU habis atau FBO tidak didukung): lepas yang sudah dibuat untuk ukuran ini dan matikan efek
                list.forEach { deleteTarget(it) }
                targetPool.remove(key)
                fxUnavailable = true
                main.post { onError("Perangkat ini tidak mendukung render ke tekstur atau memorinya kurang; efek dinonaktifkan di preview.") }
                return null
            }
            list += t
        }
        targetPool[key] = list
        return list
    }

    private fun createTarget(w: Int, h: Int): Target? {
        val t = Target(w, h)
        t.tex = GlUtil.texture(GLES20.GL_TEXTURE_2D)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, t.tex)
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)
        val ids = IntArray(1)
        GLES20.glGenFramebuffers(1, ids, 0)
        t.fbo = ids[0]
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, t.fbo)
        GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, t.tex, 0)
        val ok = GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER) == GLES20.GL_FRAMEBUFFER_COMPLETE
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        if (!ok) { deleteTarget(t); return null }
        return t
    }

    private fun deleteTarget(t: Target) {
        if (t.fbo != 0) GLES20.glDeleteFramebuffers(1, intArrayOf(t.fbo), 0)
        if (t.tex != 0) GLES20.glDeleteTextures(1, intArrayOf(t.tex), 0)
        t.fbo = 0; t.tex = 0
    }

    private fun clearFxTargets(deleteGl: Boolean) {
        if (deleteGl) targetPool.values.forEach { pair -> pair.forEach { deleteTarget(it) } }
        targetPool.clear()
    }

    private companion object {
        const val MAX_FX_DIM = 2048
        const val MAX_FX_POOL = 6
        const val VERTEX = """
            attribute vec4 aPos;
            attribute vec2 aTex;
            uniform mat4 uMvp;
            uniform mat4 uTexMat;
            varying vec2 vTex;
            varying vec2 vMask;
            void main() {
                vMask = aPos.xy * 0.5 + 0.5; // 0..1 pada persegi gambar layer; baris pertama bitmap mask = tepi atas (aPos.y = -1)
                gl_Position = uMvp * vec4(aPos.xy, 0.0, 1.0);
                vTex = (uTexMat * vec4(aTex, 0.0, 1.0)).xy;
            }
        """
        const val FRAGMENT_OES = """
            #extension GL_OES_EGL_image_external : require
            precision mediump float;
            varying vec2 vTex;
            uniform samplerExternalOES uTex;
            uniform float uAlpha;
            void main() { gl_FragColor = texture2D(uTex, vTex) * uAlpha; }
        """
        const val FRAGMENT_OES_MASK = """
            #extension GL_OES_EGL_image_external : require
            precision mediump float;
            varying vec2 vTex;
            varying vec2 vMask;
            uniform samplerExternalOES uTex;
            uniform sampler2D uMask;
            uniform float uAlpha;
            void main() { gl_FragColor = texture2D(uTex, vTex) * (uAlpha * texture2D(uMask, vMask).a); }
        """
        const val FRAGMENT_2D_MASK = """
            precision mediump float;
            varying vec2 vTex;
            varying vec2 vMask;
            uniform sampler2D uTex;
            uniform sampler2D uMask;
            uniform float uAlpha;
            void main() { gl_FragColor = texture2D(uTex, vTex) * (uAlpha * texture2D(uMask, vMask).a); }
        """
        const val FRAGMENT_2D = """
            precision mediump float;
            varying vec2 vTex;
            uniform sampler2D uTex;
            uniform float uAlpha;
            void main() { gl_FragColor = texture2D(uTex, vTex) * uAlpha; }
        """
    }
}

/** Satu layer yang digambar: id slot, transform, dan efek aktif yang sudah dievaluasi pada waktu saat ini. */
internal data class DrawItem(val id: String, val v: TransformValues, val fx: List<EffectRun> = emptyList())
