package com.vexmotion.media

import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.os.Build
import java.io.File
import kotlin.math.abs

object MediaProbe {
    private val IMAGE_EXT = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif")
    private val VIDEO_EXT = setOf("mp4", "m4v", "mov", "3gp", "mkv", "webm")
    private val AUDIO_EXT = setOf("mp3", "m4a", "aac", "wav", "ogg", "opus", "flac")

    fun probe(file: File, mime: String?): MediaInfo {
        val ext = file.extension.lowercase()
        return when {
            mime?.startsWith("audio/") == true || ext in AUDIO_EXT ->
                throw UnsupportedMedia("Berkas audio belum didukung. Audio tersedia di Tahap 13.")
            mime?.startsWith("image/") == true || ext in IMAGE_EXT -> probeImage(file)
            mime?.startsWith("video/") == true || ext in VIDEO_EXT -> probeVideo(file)
            ImageLoader.rawBounds(file) != null -> probeImage(file)
            else -> probeVideo(file)
        }
    }

    private fun probeImage(file: File): MediaInfo {
        val (w, h) = ImageLoader.rawBounds(file) ?: throw UnsupportedMedia("Gambar tidak bisa dibaca.")
        val swap = ImageLoader.exifRotation(file) % 180 != 0
        return MediaInfo(MediaKind.IMAGE, 0, if (swap) h else w, if (swap) w else h, 30, 1, false)
    }

    private fun probeVideo(file: File): MediaInfo {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(file.path)
            val w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()
            val h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
            val rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            val durUs = (r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L) * 1000
            if (w == null || h == null || durUs <= 0) throw UnsupportedMedia("Berkas ini tidak berisi video yang bisa dibaca.")
            val hasAudio = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes"
            val (num, den) = toRational(frameRate(file, durUs, r))
            val swap = rot % 180 != 0
            return MediaInfo(MediaKind.VIDEO, durUs, if (swap) h else w, if (swap) w else h, num, den, hasAudio)
        } catch (e: UnsupportedMedia) {
            throw e
        } catch (e: RuntimeException) {
            throw UnsupportedMedia("Berkas video tidak bisa dibuka (${e.message ?: "format tidak didukung"}).")
        } finally {
            r.release()
        }
    }

    private fun frameRate(file: File, durUs: Long, r: MediaMetadataRetriever): Double {
        var fps = 0.0
        val ex = MediaExtractor()
        try {
            ex.setDataSource(file.path)
            for (i in 0 until ex.trackCount) {
                val f = ex.getTrackFormat(i)
                if (f.getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true) {
                    if (f.containsKey(MediaFormat.KEY_FRAME_RATE)) {
                        fps = runCatching { f.getInteger(MediaFormat.KEY_FRAME_RATE).toDouble() }
                            .getOrElse { runCatching { f.getFloat(MediaFormat.KEY_FRAME_RATE).toDouble() }.getOrDefault(0.0) }
                    }
                    break
                }
            }
        } catch (e: Exception) {
            // lanjut ke cadangan
        } finally {
            ex.release()
        }
        if (fps <= 0 && Build.VERSION.SDK_INT >= 28) {
            val frames = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)?.toLongOrNull()
            if (frames != null && durUs > 0) fps = frames * 1_000_000.0 / durUs
        }
        return if (fps in 1.0..240.0) fps else 30.0
    }

    private fun toRational(fps: Double): Pair<Int, Int> = when {
        abs(fps - 23.976) < 0.05 -> 24000 to 1001
        abs(fps - 29.97) < 0.05 -> 30000 to 1001
        abs(fps - 59.94) < 0.1 -> 60000 to 1001
        else -> Math.round(fps).toInt().coerceAtLeast(1) to 1
    }
}
