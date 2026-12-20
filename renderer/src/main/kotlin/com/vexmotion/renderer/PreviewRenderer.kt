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
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/**
 * Menggambar banyak layer (tekstur OES untuk video, tekstur 2D untuk gambar) ke kanvas proyek, belakang ke depan,
 * masing-masing aspect-fit. Seluruh state hanya disentuh dari thread GL; fungsi publik memakai queueEvent.
 * Catatan: queueEvent bisa berjalan sebelum konteks GL ada, jadi pekerjaan GL hanya dilakukan bila [glReady].
 */
internal class PreviewRenderer(
    private val glView: GLSurfaceView,
    private val main: Handler,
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
    }

    // ---- thread GL ----
    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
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
            val mt = if (s.maskBmp != null) s.maskTex else 0 // 0 = tanpa mask (atau belum terunggah)
            if (s.isVideo) {
                if (s.hasFrame && s.oesTex != 0) {
                    val fit = minOf(canvasW.toFloat() / s.w, canvasH.toFloat() / s.h)
                    draw(if (mt != 0) progOesMask else progOes, GLES11Ext.GL_TEXTURE_EXTERNAL_OES, s.oesTex, s.texMat, s.w * fit, s.h * fit, 0f, 0f, item.v, mt)
                }
            } else if (s.shape) {
                if (s.bitmap != null && s.imgTex != 0) draw(if (mt != 0) prog2dMask else prog2d, GLES20.GL_TEXTURE_2D, s.imgTex, flipMat, s.qw, s.qh, s.offX, s.offY, item.v, mt)
            } else if (s.imgTex != 0) {
                val fit = minOf(canvasW.toFloat() / s.w, canvasH.toFloat() / s.h)
                draw(if (mt != 0) prog2dMask else prog2d, GLES20.GL_TEXTURE_2D, s.imgTex, flipMat, s.w * fit, s.h * fit, 0f, 0f, item.v, mt)
            }
        }
        GLES20.glDisable(GLES20.GL_SCISSOR_TEST)
    }

    /**
     * [quadW]/[quadH] = ukuran persegi yang digambar dalam piksel kanvas (sebelum transform layer); ([offX],[offY]) = pusat persegi
     * pada ruang lokal layer (0,0 untuk media). Anchor dan posisi berlaku pada ruang lokal itu.
     */
    private fun draw(prog: Int, target: Int, tex: Int, mat: FloatArray, quadW: Float, quadH: Float, offX: Float, offY: Float, v: TransformValues, maskTex: Int = 0) {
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
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(prog, "uTexMat"), 1, false, mat, 0)
        // Urutan: NDC * posisi * rotasi * skala * (-anchor) * (pusat persegi) * ukuran. Media: persegi = aspect-fit di kanvas.
        Matrix.setIdentityM(mvp, 0)
        Matrix.scaleM(mvp, 0, 2f / canvasW, -2f / canvasH, 1f) // sumbu Y ke bawah, asal di tengah
        Matrix.translateM(mvp, 0, v.posX, v.posY, 0f)
        Matrix.rotateM(mvp, 0, v.rotation, 0f, 0f, 1f)
        Matrix.scaleM(mvp, 0, v.scaleX, v.scaleY, 1f)
        Matrix.translateM(mvp, 0, -v.anchorX + offX, -v.anchorY + offY, 0f)
        Matrix.scaleM(mvp, 0, quadW / 2f, quadH / 2f, 1f)
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(prog, "uMvp"), 1, false, mvp, 0)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(prog, "uAlpha"), v.opacity.coerceIn(0f, 1f))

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

    private companion object {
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

/** Satu layer yang digambar: id slot dan transform yang sudah dievaluasi pada waktu saat ini. */
internal data class DrawItem(val id: String, val v: TransformValues)
