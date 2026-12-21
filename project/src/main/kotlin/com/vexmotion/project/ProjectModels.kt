package com.vexmotion.project

import com.vexmotion.animation.Transform
import com.vexmotion.core.FrameRate
import com.vexmotion.effects.EffectDoc
import com.vexmotion.text.TextDoc
import com.vexmotion.vector.MaskDoc
import com.vexmotion.vector.ShapeDoc
import kotlinx.serialization.Serializable
import java.util.Locale

enum class Resolution(val label: String, val width: Int, val height: Int) {
    HD("720p", 1280, 720),
    FHD("1080p", 1920, 1080),
    QHD("1440p", 2560, 1440),
    UHD("4K", 3840, 2160),
}

/** Media yang diimpor ke proyek. File disalin ke folder proyek: {id}.media/{fileName}. */
@Serializable
data class MediaRef(
    val id: String,
    val name: String,
    val kind: String, // "video" | "image"
    val fileName: String,
    val durationUs: Long = 0,
    val width: Int,
    val height: Int,
    val fpsNum: Int = 30,
    val fpsDen: Int = 1,
    val sizeBytes: Long = 0,
    val hasAudio: Boolean = false,
) {
    companion object {
        const val VIDEO = "video"
        const val IMAGE = "image"
        private val NAME_OK = Regex("^[A-Za-z0-9._-]{1,100}$")
        fun isSafeFileName(n: String) = NAME_OK.matches(n) && !n.startsWith(".")
    }
}

/**
 * Satu layer di timeline. Layer media: potongan media [inUs, inUs+durationUs) yang ditempatkan di [startUs].
 * Layer bentuk (Tahap 8): [shape] terisi dan [mediaId] kosong; tidak punya media sumber, jadi [inUs] selalu 0 dan durasinya bebas.
 * Layer teks (Tahap 9): [text] terisi, aturan yang sama dengan layer bentuk. [shape] dan [text] tidak boleh terisi bersamaan.
 * Mask (Tahap 10): [masks] berlaku untuk semua jenis layer (media, bentuk, teks), digabung berurutan dari atas ke bawah daftar.
 * Efek (Tahap 11): [effects] berlaku untuk semua jenis layer, diterapkan berurutan setelah mask dan sebelum transform.
 * Urutan di ProjectDoc.layers: indeks 0 = paling belakang, terakhir = paling depan.
 */
@Serializable
data class LayerDoc(
    val id: String,
    val mediaId: String = "",
    val name: String,
    val startUs: Long,
    val inUs: Long = 0,
    val durationUs: Long,
    val transform: Transform = Transform(),
    val shape: ShapeDoc? = null,
    val text: TextDoc? = null,
    val masks: List<MaskDoc> = emptyList(),
    val effects: List<EffectDoc> = emptyList(),
) {
    val endUs: Long get() = startUs + durationUs
    val isShape: Boolean get() = shape != null
    val isText: Boolean get() = text != null

    /** Layer yang tidak punya media sumber (bentuk atau teks): [mediaId] kosong, [inUs] 0, durasi bebas. */
    val isGenerated: Boolean get() = shape != null || text != null
}

/** Isi berkas .vex. Field baru di versi berikutnya harus punya nilai default agar berkas lama tetap terbaca. */
@Serializable
data class ProjectDoc(
    val format: String = FORMAT,
    val formatVersion: Int = CURRENT_VERSION,
    val id: String,
    val name: String,
    val width: Int,
    val height: Int,
    val fpsNum: Int,
    val fpsDen: Int = 1,
    val createdAt: Long,
    val modifiedAt: Long,
    val media: List<MediaRef> = emptyList(),
    val layers: List<LayerDoc> = emptyList(),
) {
    companion object {
        const val FORMAT = "vexmotion"
        const val CURRENT_VERSION = 8
    }
}

/** Ringkasan untuk daftar di dashboard. */
data class ProjectSummary(
    val id: String,
    val name: String,
    val width: Int,
    val height: Int,
    val fps: FrameRate,
    val createdAt: Long,
    val modifiedAt: Long,
) {
    val resolutionLabel: String
        get() = Resolution.entries.firstOrNull { it.width == width && it.height == height }?.label
            ?: "${width}x$height"
    val fpsLabel: String
        get() = if (fps.den == 1) "${fps.num} fps"
        else String.format(Locale.US, "%.2f fps", fps.num.toDouble() / fps.den)
}

object ProjectNames {
    const val MAX = 60
    const val DEFAULT = "Proyek tanpa nama"
    private const val COPY_SUFFIX = " (salinan)"

    fun sanitize(raw: String): String =
        raw.trim().replace(Regex("\\s+"), " ").take(MAX).trim().ifEmpty { DEFAULT }

    fun copyName(name: String): String =
        sanitize(name).take(MAX - COPY_SUFFIX.length).trimEnd() + COPY_SUFFIX
}
