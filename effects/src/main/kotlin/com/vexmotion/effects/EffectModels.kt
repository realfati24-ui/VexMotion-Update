package com.vexmotion.effects

import com.vexmotion.animation.AnimatedFloat
import kotlinx.serialization.Serializable

/**
 * Satu efek pada sebuah layer (instans dari [EffectDef] bertipe [type]). Parameter angka ([params]) bisa statis atau
 * beranimasi dengan keyframe; yang tidak tercantum memakai nilai bawaan definisinya, jadi efek baru berukuran kecil.
 * Warna ([colors], ARGB) statis. Waktu keyframe = waktu timeline absolut, sama seperti transform layer.
 * Efek bertipe tidak dikenal (mis. dari aplikasi versi lebih baru) tetap disimpan dan dilewati saat render.
 */
@Serializable
data class EffectDoc(
    val id: String,
    val type: String,
    val enabled: Boolean = true,
    val params: Map<String, AnimatedFloat> = emptyMap(),
    val colors: Map<String, Int> = emptyMap(),
) {
    fun isValid(): Boolean =
        ID_OK.matches(id) && TYPE_OK.matches(type) &&
            params.size <= MAX_PARAMS && colors.size <= MAX_PARAMS &&
            params.all { (k, v) -> KEY_OK.matches(k) && v.isValid() } && colors.keys.all { KEY_OK.matches(it) }

    /** Nilai animasi sebuah parameter; bawaan definisi bila belum pernah diubah. */
    fun param(def: ParamDef): AnimatedFloat = params[def.id] ?: AnimatedFloat(def.default)

    fun color(def: ColorParamDef): Int = colors[def.id] ?: def.default

    /** Menggeser semua keyframe parameter sebesar [deltaUs] (dipanggil saat layer dipindah di timeline). */
    fun shifted(deltaUs: Long): EffectDoc =
        if (deltaUs == 0L || params.isEmpty()) this else copy(params = params.mapValues { (_, v) -> v.shifted(deltaUs) })

    companion object {
        const val MAX_EFFECTS = 8
        const val MAX_PARAMS = 32
        private val ID_OK = Regex("^[A-Za-z0-9-]{1,64}$")
        private val TYPE_OK = Regex("^[a-z0-9_]{1,64}$")
        private val KEY_OK = Regex("^[a-z0-9_]{1,32}$")

        /** True bila daftar efek sah: jumlah, tiap efek, dan id unik di dalam satu layer. */
        fun listIsValid(list: List<EffectDoc>): Boolean =
            list.size <= MAX_EFFECTS && list.all { it.isValid() } && list.map { it.id }.toSet().size == list.size
    }
}

enum class ParamUnit(val suffix: String) { NONE(""), PIXELS(" px"), PERCENT("%"), DEGREES("°") }

/**
 * Definisi satu parameter angka. Nilai disimpan dalam satuan asli ([min]..[max], mis. piksel kanvas atau derajat) dan
 * dikirim ke shader sebagai uniform `u_<id>`. [displayFactor] hanya untuk tampilan (mis. 100 agar 0..1 tampil sebagai persen).
 */
data class ParamDef(
    val id: String,
    val label: String,
    val default: Float,
    val min: Float,
    val max: Float,
    val unit: ParamUnit = ParamUnit.NONE,
    val displayFactor: Float = 1f,
    val decimals: Int = 0,
    val options: List<String> = emptyList(),
) {
    /** Parameter pilihan (mis. mode): nilai bulat 0 until options.size, tampil sebagai nama pilihan, bukan angka. */
    val isChoice: Boolean get() = options.isNotEmpty()

    fun clamp(v: Float): Float {
        if (!v.isFinite()) return default
        val c = v.coerceIn(min, max)
        return if (isChoice) kotlin.math.round(c) else c
    }

    /** Nama pilihan untuk nilai [v] (dipotong ke rentang); string kosong bila bukan parameter pilihan. */
    fun optionLabel(v: Float): String = if (!isChoice) "" else options[clamp(v).toInt().coerceIn(0, options.size - 1)]
}

/** Parameter warna statis; dikirim ke shader sebagai uniform `u_<id>` (vec4 RGBA tidak premultiplied). */
data class ColorParamDef(val id: String, val label: String, val default: Int)

/**
 * Satu lintasan render sebuah efek: isi fungsi shader fragmen (tanpa header). Header otomatis dibuat [EffectShaders] dan
 * menyediakan `uTex`, `vTex`, `uSize`, `uTexel`, `uPxPerUnit`, `uTime`, `uPass`, uniform tiap parameter, serta
 * `unpremul`/`premul`/`luma`/`rand`. Tekstur masukan berisi warna premultiplied alpha. Efek dengan `needsOriginal` juga
 * mendapat `uOrig` = isi layer sebelum efek ini (tidak berubah oleh lintasan-lintasannya), mis. untuk menumpuk glow atau
 * bayangan di atas gambar asli pada lintasan terakhir.
 */
class EffectPass(val body: String)

/**
 * Definisi sebuah efek. [passes] dijalankan berurutan (mis. blur = 2 lintasan: mendatar lalu tegak; `uPass` memberi indeksnya).
 * [padding] = tambahan ruang di sekeliling layer (satuan kanvas) yang dibutuhkan efek dengan parameter saat itu, mis. blur
 * menebar piksel keluar dari tepi layer. [usesTime] = hasilnya bergantung waktu (uniform `uTime`, detik sejak layer mulai).
 * [needsOriginal] = shader membaca `uOrig` (isi layer sebelum efek ini); renderer lalu menyimpannya di buffer ketiga.
 */
class EffectDef(
    val id: String,
    val name: String,
    val category: String,
    val params: List<ParamDef>,
    val passes: List<EffectPass>,
    val colors: List<ColorParamDef> = emptyList(),
    val padding: (Map<String, Float>) -> Float = { 0f },
    val usesTime: Boolean = false,
    val needsOriginal: Boolean = false,
)
