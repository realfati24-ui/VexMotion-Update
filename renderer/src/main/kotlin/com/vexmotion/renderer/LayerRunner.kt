package com.vexmotion.renderer

import android.os.Handler
import android.os.HandlerThread
import android.view.Surface

/**
 * Menjalankan satu decoder video untuk satu layer di thread sendiri. Waktu tampil tiap frame mengikuti jam
 * komposisi: pts sumber P jatuh tempo pada baseNs + (P - baseSrc) * 1000.
 */
internal class LayerRunner(
    private val layer: CompLayer,
    private val surface: Surface,
    private val gate: FrameGate,
    private val onError: (String) -> Unit,
) {
    private val file = requireNotNull(layer.file) { "LayerRunner hanya untuk layer video" }
    private val thread = HandlerThread("vex-l-" + layer.id.take(6)).also { it.start() }
    private val h = Handler(thread.looper)
    private var decoder: VideoDecoder? = null
    private var playing = false
    private var baseNs = 0L
    private var baseSrc = 0L
    private val endSrc = layer.inUs + layer.durationUs
    private val frameUs = (1_000_000L * layer.frameRate.den / layer.frameRate.num).coerceAtLeast(1)
    @Volatile private var seekTarget = 0L
    @Volatile private var closed = false

    fun open(srcUs: Long) {
        seekTarget = srcUs
        h.post {
            if (closed) return@post
            try {
                decoder = VideoDecoder(file.path, surface, gate)
                seekNow(seekTarget)
            } catch (e: Exception) {
                onError("Video \"${file.name}\" tidak bisa diputar di perangkat ini (${e.message}).")
            }
        }
    }

    /** Lompat ke waktu sumber. Permintaan beruntun digabung: hanya yang terakhir diproses. */
    fun seek(srcUs: Long) {
        seekTarget = srcUs
        h.removeCallbacks(seekRunnable)
        h.post(seekRunnable)
    }

    fun play(baseNs: Long, baseSrc: Long) {
        h.post {
            if (closed || decoder == null) return@post
            this.baseNs = baseNs
            this.baseSrc = baseSrc
            playing = true
            h.post(step)
        }
    }

    fun pause() { h.post { playing = false } }

    fun close() {
        closed = true
        h.post {
            playing = false
            decoder?.release()
            decoder = null
            thread.quitSafely()
        }
    }

    private val seekRunnable = Runnable {
        playing = false
        seekNow(seekTarget)
    }

    private fun seekNow(srcUs: Long) {
        val d = decoder ?: return
        if (closed) return
        val t = srcUs.coerceIn(layer.inUs, maxOf(layer.inUs, endSrc - 1))
        try {
            d.seek(t, frameUs / 2)
        } catch (e: Exception) {
            onError("Gagal melompat di video \"${file.name}\": ${e.message}")
        }
    }

    private val step = object : Runnable {
        override fun run() {
            if (!playing || closed) return
            val d = decoder ?: return
            val pts = try {
                d.next { pace(it) }
            } catch (e: Exception) {
                playing = false
                onError("Pemutaran video \"${file.name}\" gagal: ${e.message}")
                return
            }
            if (pts < 0 || pts >= endSrc) { playing = false; return }
            val expected = baseSrc + (System.nanoTime() - baseNs) / 1000
            if (expected - pts > 150_000) {
                if (expected >= endSrc) { playing = false; return }
                seekNow(expected) // tertinggal jauh: lompat ke posisi yang seharusnya
            }
            if (playing) h.post(this)
        }
    }

    private fun pace(pts: Long) {
        val wait = baseNs + (pts - baseSrc) * 1000 - System.nanoTime()
        if (wait > 0) try { Thread.sleep(minOf(wait / 1_000_000L, 1000L)) } catch (e: InterruptedException) { }
    }
}
