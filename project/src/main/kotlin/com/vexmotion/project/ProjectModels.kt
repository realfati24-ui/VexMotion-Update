package com.vexmotion.project

import com.vexmotion.core.FrameRate
import kotlinx.serialization.Serializable
import java.util.Locale

enum class Resolution(val label: String, val width: Int, val height: Int) {
    HD("720p", 1280, 720),
    FHD("1080p", 1920, 1080),
    QHD("1440p", 2560, 1440),
    UHD("4K", 3840, 2160),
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
) {
    companion object {
        const val FORMAT = "vexmotion"
        const val CURRENT_VERSION = 1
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
