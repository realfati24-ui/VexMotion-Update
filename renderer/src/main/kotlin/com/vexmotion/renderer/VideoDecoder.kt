package com.vexmotion.renderer

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.view.Surface

/**
 * Decoder video MediaCodec yang merender ke Surface. Hanya boleh dipakai dari satu thread (thread decoder).
 * Seek akurat per frame: lompat ke keyframe sebelumnya, decode maju, buang frame sebelum target.
 */
internal class VideoDecoder(path: String, surface: Surface, private val gate: FrameGate) {
    private val extractor = MediaExtractor()
    private var codec: MediaCodec? = null
    private val info = MediaCodec.BufferInfo()
    private var inputDone = false
    private var outputDone = false
    private var held = -1      // buffer output terakhir sebelum target, jaga-jaga target melewati frame terakhir
    private var heldPts = 0L

    val atEnd: Boolean get() = outputDone && held < 0

    init {
        try {
            extractor.setDataSource(path)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
            } ?: error("Berkas tidak punya trek video")
            extractor.selectTrack(track)
            val fmt = extractor.getTrackFormat(track)
            val c = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME)!!)
            codec = c
            c.configure(fmt, surface, null, 0)
            c.start()
        } catch (e: Exception) {
            release()
            throw e
        }
    }

    /** Menampilkan frame pertama dengan pts >= target - toleransi. Mengembalikan pts, atau -1 jika tidak ada. */
    fun seek(targetUs: Long, toleranceUs: Long): Long {
        val c = codec ?: return -1
        held = -1
        extractor.seekTo(targetUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        c.flush()
        inputDone = false
        outputDone = false
        return renderNext(targetUs - toleranceUs) { }
    }

    /** Menampilkan frame berikutnya (untuk pemutaran). [beforeRender] dipanggil dengan pts sebelum frame dirender. */
    fun next(beforeRender: (Long) -> Unit): Long = renderNext(Long.MIN_VALUE, beforeRender)

    private fun renderNext(minPtsUs: Long, beforeRender: (Long) -> Unit): Long {
        val c = codec ?: return -1
        while (true) {
            if (!inputDone) {
                val i = c.dequeueInputBuffer(0)
                if (i >= 0) {
                    val buf = c.getInputBuffer(i)!!
                    val n = extractor.readSampleData(buf, 0)
                    if (n < 0) {
                        c.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        c.queueInputBuffer(i, 0, n, extractor.sampleTime, 0)
                        extractor.advance()
                    }
                }
            }
            if (outputDone) return releaseHeld(beforeRender)
            val o = c.dequeueOutputBuffer(info, 10_000)
            if (o < 0) continue
            val eos = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
            val pts = info.presentationTimeUs
            val usable = info.size > 0
            if (eos) outputDone = true
            if (usable && pts >= minPtsUs) {
                dropHeld()
                render(o, pts, beforeRender)
                return pts
            }
            if (usable) { dropHeld(); held = o; heldPts = pts } else c.releaseOutputBuffer(o, false)
            if (eos) return releaseHeld(beforeRender)
        }
    }

    private fun render(index: Int, pts: Long, beforeRender: (Long) -> Unit) {
        beforeRender(pts)
        gate.arm()
        codec?.releaseOutputBuffer(index, true)
        gate.await()
    }

    private fun releaseHeld(beforeRender: (Long) -> Unit): Long {
        if (held < 0) return -1
        val i = held
        held = -1
        render(i, heldPts, beforeRender)
        return heldPts
    }

    private fun dropHeld() {
        if (held >= 0) { codec?.releaseOutputBuffer(held, false); held = -1 }
    }

    fun release() {
        try { codec?.stop() } catch (e: Exception) { }
        try { codec?.release() } catch (e: Exception) { }
        codec = null
        try { extractor.release() } catch (e: Exception) { }
    }
}
