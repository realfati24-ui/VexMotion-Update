package com.vexmotion.renderer

import android.content.Context
import android.graphics.Bitmap
import android.opengl.GLSurfaceView
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.view.Surface
import android.view.View
import com.vexmotion.animation.Transform
import com.vexmotion.core.FrameRate
import com.vexmotion.effects.EffectDoc
import com.vexmotion.effects.EffectRuntime
import com.vexmotion.core.TimeUs
import com.vexmotion.media.ImageLoader
import com.vexmotion.text.TextDoc
import com.vexmotion.vector.MaskDoc
import com.vexmotion.vector.ShapeDoc

/**
 * Preview komposisi multi-layer. Mesin (thread "vex-engine") menjaga jam komposisi, membuka decoder hanya untuk
 * layer yang terlihat (atau akan terlihat dalam 0,8 detik saat memutar), mengevaluasi transform/keyframe tiap layer
 * pada waktu saat ini, dan memberi tahu renderer apa yang digambar. Semua fungsi publik dipanggil dari main thread;
 * callback Listener juga di main thread. Pemutaran belum menyertakan audio (Tahap 13).
 */
class CompositionPlayer(context: Context) {
    interface Listener {
        fun onPosition(us: Long)
        fun onPlayingChanged(isPlaying: Boolean)
        fun onError(message: String)
    }

    var listener: Listener? = null

    private val main = Handler(Looper.getMainLooper())
    private val thread = HandlerThread("vex-engine").also { it.start() }
    private val h = Handler(thread.looper)
    private val glView = GLSurfaceView(context)
    private val renderer = PreviewRenderer(
        glView, main,
        onError = { msg -> main.post { if (!released) listener?.onError(msg) } },
    ) { id, surface, gate ->
        h.post { surfaces[id] = surface; gates[id] = gate; reconcile(resync = false) }
    }

    val view: View get() = glView

    // ---- state thread mesin ----
    private var layers: List<CompLayer> = emptyList()
    private var fps = FrameRate.FPS_30
    private var positionUs = 0L
    private var playing = false
    private var baseNs = 0L
    private var basePos = 0L
    private var lastReportedUs = Long.MIN_VALUE
    private var lastDraw: List<DrawItem> = emptyList()
    private var warnedLimit = false
    private val surfaces = HashMap<String, Surface>()
    private val gates = HashMap<String, FrameGate>()
    private val runners = HashMap<String, LayerRunner>()
    private val started = HashSet<String>()
    private val bitmaps = HashMap<String, Bitmap>()
    @Volatile private var seekTarget = 0L
    @Volatile private var released = false
    @Volatile private var latestShapes: Map<String, ShapeDoc>? = null
    @Volatile private var latestTexts: Map<String, TextDoc>? = null
    @Volatile private var latestMasks: Map<String, List<MaskDoc>>? = null
    private var canvasW = 1920
    private var canvasH = 1080
    // persegi gambar tiap layer bentuk/teks di ruang lokal: [pusatX, pusatY, lebar, tinggi]; mask dirasterisasi pada persegi ini
    private val quadRects = HashMap<String, FloatArray>()

    init {
        glView.setEGLContextClientVersion(3)
        glView.setRenderer(renderer)
        glView.renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY
    }

    fun setCanvas(width: Int, height: Int) {
        renderer.setCanvas(width, height)
        h.post {
            canvasW = width; canvasH = height // persegi gambar layer media bergantung pada ukuran kanvas
            for (l in layers) if (l.masks.isNotEmpty()) rebuildMask(l.id)
        }
    }

    fun setFrameRate(rate: FrameRate) { h.post { fps = rate } }

    /** Mengganti isi komposisi (urutan: indeks 0 = paling belakang). Menghentikan pemutaran. */
    fun setComposition(newLayers: List<CompLayer>) { h.post { applyComposition(newLayers) } }

    /** Memperbarui transform/keyframe saja (tanpa menghentikan pemutaran atau membuka ulang decoder). Aman dipanggil saat drag. */
    fun updateTransforms(transforms: Map<String, Transform>) {
        h.post {
            layers = layers.map { l -> transforms[l.id]?.let { l.copy(transform = it) } ?: l }
            reconcile(resync = false)
        }
    }

    /**
     * Memperbarui efek layer (parameter, keyframe, urutan, aktif/mati) tanpa menghentikan pemutaran. Efek hanya dievaluasi per
     * frame di [reconcile]; tidak ada rasterisasi, jadi aman dipanggil terus saat slider digeser.
     */
    fun updateEffects(effects: Map<String, List<EffectDoc>>) {
        h.post {
            layers = layers.map { l -> effects[l.id]?.let { l.copy(effects = it) } ?: l }
            reconcile(resync = false)
        }
    }

    /**
     * Memperbarui isi layer bentuk (path, warna, garis) tanpa membuka ulang apa pun. Dipanggil terus saat pen tool menyeret
     * titik; permintaan beruntun digabung sehingga rasterisasi hanya mengerjakan yang terbaru.
     */
    fun updateShapes(shapes: Map<String, ShapeDoc>) {
        latestShapes = shapes
        h.removeCallbacks(shapeRunnable)
        h.post(shapeRunnable)
    }

    /**
     * Memperbarui isi layer teks (kata, font, ukuran, warna, ...) tanpa membuka ulang apa pun. Dipanggil terus saat pengguna
     * mengetik atau menyeret slider; permintaan beruntun digabung sehingga rasterisasi hanya mengerjakan yang terbaru.
     */
    fun updateTexts(texts: Map<String, TextDoc>) {
        latestTexts = texts
        h.removeCallbacks(textRunnable)
        h.post(textRunnable)
    }

    /**
     * Memperbarui mask layer (path, mode, feather, ...) tanpa membuka ulang apa pun. Dipanggil terus saat pen tool menyeret
     * titik mask atau slider digeser; permintaan beruntun digabung sehingga rasterisasi hanya mengerjakan yang terbaru.
     */
    fun updateMasks(masks: Map<String, List<MaskDoc>>) {
        latestMasks = masks
        h.removeCallbacks(maskRunnable)
        h.post(maskRunnable)
    }

    /** Lompat ke waktu komposisi (menghentikan pemutaran). Permintaan beruntun digabung. */
    fun seek(us: Long) {
        seekTarget = us
        h.removeCallbacks(seekRunnable)
        h.post(seekRunnable)
    }

    /** Maju (+1) atau mundur (-1) satu frame proyek. */
    fun step(direction: Int) {
        h.post {
            stopPlayback()
            val f = fps.timeToFrame(TimeUs(positionUs)) + direction
            positionUs = clampPos(fps.frameToTime(f).us)
            reconcile(resync = true)
            report(positionUs, force = true)
        }
    }

    fun play() {
        h.post {
            if (playing || layers.isEmpty()) return@post
            if (positionUs >= duration()) positionUs = 0
            reconcile(resync = true) // sinkronkan posisi dulu (mode jeda)
            started.clear()
            playing = true
            basePos = positionUs
            baseNs = System.nanoTime()
            notifyPlaying(true)
            h.post(tick)
        }
    }

    fun pause() { h.post { stopPlayback() } }

    fun onHostPause() {
        h.post {
            stopPlayback()
            closeRunners()
            surfaces.clear(); gates.clear()
        }
        renderer.markGlLost()
        glView.onPause()
    }

    fun onHostResume() = glView.onResume()

    fun release() {
        if (released) return
        released = true
        listener = null
        h.post {
            playing = false
            closeRunners()
            thread.quitSafely()
        }
        renderer.releaseAll()
        glView.onPause()
    }

    // ---------------- thread mesin ----------------
    private val seekRunnable = Runnable {
        stopPlayback()
        positionUs = clampPos(seekTarget)
        reconcile(resync = true)
        report(positionUs, force = true)
    }

    private val shapeRunnable = Runnable {
        val m = latestShapes ?: return@Runnable
        latestShapes = null
        layers = layers.map { l ->
            val ns = m[l.id]
            if (l.shape != null && ns != null && ns != l.shape) { rasterize(l.id, ns); l.copy(shape = ns) } else l
        }
    }

    private val textRunnable = Runnable {
        val m = latestTexts ?: return@Runnable
        latestTexts = null
        layers = layers.map { l ->
            val nt = m[l.id]
            if (l.text != null && nt != null && nt != l.text) { rasterizeText(l.id, nt); l.copy(text = nt) } else l
        }
    }

    private val maskRunnable = Runnable {
        val m = latestMasks ?: return@Runnable
        latestMasks = null
        val changed = ArrayList<String>()
        layers = layers.map { l ->
            val nm = m[l.id]
            if (nm != null && nm != l.masks) { changed += l.id; l.copy(masks = nm) } else l
        }
        changed.forEach { rebuildMask(it) }
    }

    private fun rasterize(id: String, s: ShapeDoc) = publishRaster(id, ShapeRasterizer.render(s))

    // layer teks memakai slot yang sama dengan layer bentuk (bitmap + posisi di ruang lokal)
    private fun rasterizeText(id: String, t: TextDoc) = publishRaster(id, TextRasterizer.render(t))

    private fun publishRaster(id: String, r: ShapeRaster?) {
        if (r == null) quadRects.remove(id) else quadRects[id] = floatArrayOf(r.offX, r.offY, r.wUnits, r.hUnits)
        renderer.setShapeRaster(id, r)
        rebuildMask(id) // ukuran persegi gambar bisa berubah (path/teks diedit), jadi mask ikut dirasterisasi ulang
    }

    /** Persegi gambar layer di ruang lokal [pusatX, pusatY, lebar, tinggi]: media = aspect-fit di kanvas, bentuk/teks = hasil raster. */
    private fun quadRect(l: CompLayer): FloatArray? {
        if (l.isShape || l.isText) return quadRects[l.id]
        if (l.width <= 0 || l.height <= 0) return null
        val fit = minOf(canvasW.toFloat() / l.width, canvasH.toFloat() / l.height)
        return floatArrayOf(0f, 0f, l.width * fit, l.height * fit)
    }

    private fun rebuildMask(id: String) {
        val l = layers.firstOrNull { it.id == id } ?: return
        val q = if (l.masks.any { it.isActive }) quadRect(l) else null
        renderer.setMaskRaster(id, if (q == null) null else MaskRasterizer.render(l.masks, q[0], q[1], q[2], q[3]))
    }

    private val tick = object : Runnable {
        override fun run() {
            if (!playing) return
            val dur = duration()
            val t = basePos + (System.nanoTime() - baseNs) / 1000
            if (t >= dur) {
                stopPlayback()
                positionUs = maxOf(0L, dur - 1) // tampilkan frame terakhir
                reconcile(resync = true)
                positionUs = dur
                report(dur, force = true)
                return
            }
            positionUs = t
            reconcile(resync = false)
            report(t, force = false)
            h.postDelayed(this, 8)
        }
    }

    private fun duration(): Long = layers.maxOfOrNull { it.endUs } ?: 0L

    private fun clampPos(us: Long): Long {
        val d = duration()
        return if (d > 0) us.coerceIn(0, d) else us.coerceAtLeast(0)
    }

    /** Waktu/trim/media berubah sehingga decoder yang sedang terbuka tidak valid lagi. */
    private fun timingChanged(old: CompLayer, new: CompLayer) =
        old.startUs != new.startUs || old.inUs != new.inUs || old.durationUs != new.durationUs ||
            old.file != new.file || old.isVideo != new.isVideo

    private fun applyComposition(newLayers: List<CompLayer>) {
        stopPlayback()
        val newIds = newLayers.map { it.id }.toSet()
        for (old in layers) if (old.id !in newIds) {
            renderer.removeSlot(old.id)
            quadRects.remove(old.id)
            surfaces.remove(old.id); gates.remove(old.id)
            runners.remove(old.id)?.close()
            started.remove(old.id)
        }
        val oldById = layers.associateBy { it.id }
        // decoder hanya dibuka ulang bila ada layer yang waktunya berubah; perubahan transform/urutan tidak menyentuhnya
        if (newLayers.any { n -> oldById[n.id]?.let { o -> timingChanged(o, n) } == true }) closeRunners()
        layers = newLayers
        for (l in newLayers) if (l.id !in oldById) {
            if (l.isShape || l.isText) renderer.declareShape(l.id) else renderer.declare(l.id, l.isVideo, l.width, l.height)
            if (!l.isVideo && !l.isShape && !l.isText) loadImage(l)
        }
        // bentuk baru, atau bentuk yang isinya berubah (mis. undo/redo, impor ulang), digambar ulang
        for (l in newLayers) l.shape?.let { sh -> if (oldById[l.id]?.shape != sh) rasterize(l.id, sh) }
        for (l in newLayers) l.text?.let { tx -> if (oldById[l.id]?.text != tx) rasterizeText(l.id, tx) }
        // mask baru atau berubah (mis. urungkan/ulangi); layer bentuk/teks yang baru dirasterisasi sudah ikut membangun mask-nya
        for (l in newLayers) { val o = oldById[l.id]; if (if (o == null) l.masks.isNotEmpty() else o.masks != l.masks) rebuildMask(l.id) }
        bitmaps.keys.retainAll(newLayers.filter { !it.isVideo && !it.isShape && !it.isText }.mapNotNull { it.file?.path }.toSet())
        positionUs = clampPos(positionUs)
        lastDraw = emptyList()
        reconcile(resync = true)
        report(positionUs, force = true)
    }

    private fun loadImage(l: CompLayer) {
        val f = l.file ?: return
        val bmp = bitmaps[f.path] ?: ImageLoader.load(f, 2560)?.also { bitmaps[f.path] = it }
        if (bmp == null) fail("Gambar \"${f.name}\" tidak bisa dibuka.") else renderer.setBitmap(l.id, bmp)
    }

    /**
     * Menyelaraskan decoder dan daftar gambar dengan [positionUs]. [resync] = posisi berubah, jadi decoder yang
     * sedang jeda harus melompat ulang (tidak perlu bila hanya transform yang berubah).
     */
    private fun reconcile(resync: Boolean) {
        val t = positionUs
        val visible = ArrayList<CompLayer>()
        val wanted = LinkedHashSet<String>()
        for (l in layers) {
            val vis = t >= l.startUs && t < l.endUs
            if (vis) visible += l
            if (l.isVideo && (vis || (playing && l.startUs > t && l.startUs - t <= PREROLL_US))) wanted += l.id
        }
        if (wanted.size > MAX_DECODERS) {
            // pertahankan layer yang paling depan; yang di belakang dilewati
            val keep = layers.map { it.id }.filter { it in wanted }.takeLast(MAX_DECODERS).toSet()
            wanted.retainAll(keep)
            if (!warnedLimit) {
                warnedLimit = true
                main.post { if (!released) listener?.onError("Preview hanya memutar $MAX_DECODERS video bersamaan; layer video di belakang dilewati.") }
            }
        }
        for (id in runners.keys.toList()) if (id !in wanted) {
            runners.remove(id)?.close()
            started.remove(id)
        }
        for (l in layers) {
            if (l.id !in wanted) continue
            val surface = surfaces[l.id] ?: continue
            val gate = gates[l.id] ?: continue
            val srcNow = l.inUs + (t - l.startUs).coerceAtLeast(0L)
            var r = runners[l.id]
            if (r == null) {
                r = LayerRunner(l, surface, gate) { msg -> h.post { fail(msg) } }
                runners[l.id] = r
                renderer.resetFrame(l.id)
                r.open(srcNow)
            } else if (!playing && resync) {
                r.seek(srcNow)
            }
            if (playing && t >= l.startUs && started.add(l.id)) {
                r.play(baseNs + (l.startUs - basePos) * 1000, l.inUs)
            }
        }
        val draw = visible.filter { !it.isVideo || it.id in runners }.map { DrawItem(it.id, it.transform.at(t), EffectRuntime.evaluateAll(it.effects, t, it.startUs)) }
        if (draw != lastDraw) {
            lastDraw = draw
            renderer.setDrawList(draw)
        }
    }

    private fun stopPlayback() {
        if (!playing) return
        playing = false
        runners.values.forEach { it.pause() }
        started.clear()
        notifyPlaying(false)
    }

    private fun closeRunners() {
        runners.values.forEach { it.close() }
        runners.clear()
        started.clear()
    }

    private fun notifyPlaying(p: Boolean) = main.post { if (!released) listener?.onPlayingChanged(p) }

    private fun report(us: Long, force: Boolean) {
        if (!force && us - lastReportedUs < 16_000) return
        lastReportedUs = us
        main.post { if (!released) listener?.onPosition(us) }
    }

    private fun fail(msg: String) {
        stopPlayback()
        main.post { if (!released) listener?.onError(msg) }
    }

    private companion object {
        const val MAX_DECODERS = 3
        const val PREROLL_US = 800_000L
    }
}
