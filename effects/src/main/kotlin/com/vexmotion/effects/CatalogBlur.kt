package com.vexmotion.effects

import com.vexmotion.effects.EffectCatalog.CATEGORY_BLUR

/**
 * Potongan GLSL yang dipakai bersama beberapa efek: blur Gaussian satu arah dan padanannya khusus kanal alfa.
 *
 * Blur Gaussian penuh (sigma = radius / 3, jadi radius = jangkauan penuh 3 sigma) dikerjakan dalam DUA tahap per sumbu,
 * masing-masing bersigma sigma / akar(2) (variansnya menjumlah kembali ke sigma^2), 17 titik per tahap. Pada tepi tajam,
 * titik yang berjarak > 1 px meninggalkan riak berundak: satu tahap 25 titik terukur menyimpang ~4% dari Gaussian ideal pada
 * radius 30-100 px. Tahap kedua hanya meredam riak bila jarak titiknya BERBEDA dari tahap pertama (jarak sama = sisir yang
 * sama, riak lolos utuh); karena itu tahap 1 berjarak [SPACING_1] x sigma dan tahap 2 [SPACING_2] x sigma (hasil pencarian
 * numerik, terukur ~0,9% pada radius 16-100 px; jangkauan tetap >= 3 sigma). Pemanggil menjalankan urutan mendatar, tegak,
 * mendatar, tegak (empat lintasan) dan memberi [rPx] = radius PENUH; fungsi ini yang mengubahnya ke sigma tahap.
 */
internal object ShaderLib {
    /** Jumlah lintasan blur Gaussian penuh pada satu efek (2 sumbu x 2 tahap). */
    const val GAUSS_PASSES = 4

    /** Jarak titik (kelipatan sigma tahap) pada tahap 1 (lintasan 0-1) dan tahap 2 (lintasan 2-3). */
    const val SPACING_1 = "0.375"
    const val SPACING_2 = "0.48"

    /** Jarak titik untuk lintasan blur ke-[pass] (0 dan 1 = tahap 1, 2 dan 3 = tahap 2). */
    fun spacing(pass: Int): String = if (pass < 2) SPACING_1 else SPACING_2

    private const val BODY = """
    float sigma = max(rPx * 0.70710678 / 3.0, 0.3);
    float stp = max(1.0, sigma * k);
    float wsum = 0.0;
    for (int i = -8; i <= 8; i++) {
        float o = float(i) * stp;
        float w = exp(-0.5 * o * o / (sigma * sigma));
        wsum += w;
        ACCUM
    }
"""

    val GAUSS: String = """
vec4 gaussBlur(vec2 uv, vec2 dir, float rPx, float k) {
    vec4 sum = vec4(0.0);
""" + BODY.replace("ACCUM", "sum += texture2D(uTex, uv + dir * o * uTexel) * w;") + """
    return sum / wsum;
}
"""

    /** Sama seperti [GAUSS] tetapi hanya kanal alfa (untuk bayangan). */
    val GAUSS_ALPHA: String = """
float gaussAlpha(vec2 uv, vec2 dir, float rPx, float k) {
    float sum = 0.0;
""" + BODY.replace("ACCUM", "sum += texture2D(uTex, uv + dir * o * uTexel).a * w;") + """
    return sum / wsum;
}
"""

    /** Isi `main` lintasan blur ke-[pass] (0 dan 2 mendatar, 1 dan 3 tegak) memakai uniform radius [radiusUniform]. */
    fun blurPass(pass: Int, radiusUniform: String): String {
        val dir = if (pass % 2 == 0) "vec2(1.0, 0.0)" else "vec2(0.0, 1.0)"
        return GAUSS + """
void main() {
    float r = $radiusUniform * uPxPerUnit;
    if (r < 0.5) {
        gl_FragColor = texture2D(uTex, vTex);
        return;
    }
    gl_FragColor = gaussBlur(vTex, $dir, r, ${spacing(pass)});
}
"""
    }

    /** Sama seperti [blurPass] untuk kanal alfa saja; keluaran = (0, 0, 0, alfa terblur). Lintasan 0 boleh menggeser sampel sebesar [shift] (ekspresi vec2 GLSL, ruang tekstur). */
    fun alphaBlurPass(pass: Int, radiusUniform: String, shift: String = "vec2(0.0)"): String {
        val dir = if (pass % 2 == 0) "vec2(1.0, 0.0)" else "vec2(0.0, 1.0)"
        return GAUSS_ALPHA + """
void main() {
    float r = $radiusUniform * uPxPerUnit;
    vec2 uv = vTex - $shift;
    float a = r < 0.5 ? texture2D(uTex, uv).a : gaussAlpha(uv, $dir, r, ${spacing(pass)});
    gl_FragColor = vec4(0.0, 0.0, 0.0, a);
}
"""
    }
}

internal object CatalogBlur {
    /** Blur Gaussian terpisah per sumbu, dua tahap per sumbu (lihat [ShaderLib]): lintasan 0 dan 2 mendatar (radius_x), 1 dan 3 tegak (radius_y). */
    private val gaussian = EffectDef(
        id = "gaussian_blur", name = "Gaussian Blur", category = CATEGORY_BLUR,
        params = listOf(
            ParamDef("radius_x", "Radius mendatar", 20f, 0f, 100f, ParamUnit.PIXELS),
            ParamDef("radius_y", "Radius tegak", 20f, 0f, 100f, ParamUnit.PIXELS),
        ),
        padding = { maxOf(it["radius_x"] ?: 0f, it["radius_y"] ?: 0f) },
        passes = List(ShaderLib.GAUSS_PASSES) { pass ->
            EffectPass(ShaderLib.blurPass(pass, if (pass % 2 == 0) "u_radius_x" else "u_radius_y"))
        },
    )

    /** Blur gerak: rata-rata 25 titik sepanjang garis bersudut [angle] (sudut searah jarum jam, 0 = mendatar), berpusat di piksel. */
    private val directional = EffectDef(
        id = "directional_blur", name = "Blur gerak", category = CATEGORY_BLUR,
        params = listOf(
            ParamDef("angle", "Sudut", 0f, -180f, 180f, ParamUnit.DEGREES),
            ParamDef("length", "Panjang", 30f, 0f, 200f, ParamUnit.PIXELS),
        ),
        padding = { (it["length"] ?: 0f) * 0.5f },
        passes = listOf(
            EffectPass(
                """
void main() {
    float len = u_length * uPxPerUnit;
    if (len < 0.5) {
        gl_FragColor = texture2D(uTex, vTex);
        return;
    }
    float a = u_angle * 0.01745329;
    vec2 dir = vec2(cos(a), sin(a));
    vec4 sum = vec4(0.0);
    for (int i = -12; i <= 12; i++) {
        float o = float(i) / 12.0 * len * 0.5;
        sum += texture2D(uTex, vTex + dir * o * uTexel);
    }
    gl_FragColor = sum / 25.0;
}
""",
            ),
        ),
    )

    /** Blur zoom: rata-rata 24 salinan yang diperkecil menuju titik pusat. Pusat dalam -100%..100% dari setengah ukuran layer. */
    private val radial = EffectDef(
        id = "radial_blur", name = "Blur zoom", category = CATEGORY_BLUR,
        params = listOf(
            ParamDef("amount", "Jumlah", 0.1f, 0f, 0.6f, ParamUnit.PERCENT, displayFactor = 100f),
            ParamDef("center_x", "Pusat X", 0f, -1f, 1f, ParamUnit.PERCENT, displayFactor = 100f),
            ParamDef("center_y", "Pusat Y", 0f, -1f, 1f, ParamUnit.PERCENT, displayFactor = 100f),
        ),
        passes = listOf(
            EffectPass(
                """
void main() {
    if (u_amount < 0.002) {
        gl_FragColor = texture2D(uTex, vTex);
        return;
    }
    vec2 c = vec2(0.5) + vec2(u_center_x, u_center_y) * 0.5;
    vec2 d = vTex - c;
    vec4 sum = vec4(0.0);
    for (int i = 0; i < 24; i++) {
        float t = float(i) / 23.0;
        sum += texture2D(uTex, c + d * (1.0 - u_amount * t));
    }
    gl_FragColor = sum / 24.0;
}
""",
            ),
        ),
    )

    val defs: List<EffectDef> = listOf(gaussian, directional, radial)
}
