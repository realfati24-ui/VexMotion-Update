package com.vexmotion.effects

import com.vexmotion.effects.EffectCatalog.CATEGORY_LIGHT

internal object CatalogLight {
    private const val BLACK = 0xFF000000.toInt()
    private const val WHITE = 0xFFFFFFFF.toInt()

    /**
     * Glow (5 lintasan): 0 = ambil bagian terang lalu blur mendatar (tahap 1), 1 = tegak (tahap 1), 2 = mendatar (tahap 2),
     * 3 = tegak (tahap 2), 4 = tumpuk hasilnya ke gambar asli (`uOrig`) dengan mode screen sehingga tidak pernah melebihi
     * putih. Warna glow bisa diberi tint.
     */
    private val glow = EffectDef(
        id = "glow", name = "Glow", category = CATEGORY_LIGHT,
        params = listOf(
            ParamDef("threshold", "Ambang terang", 0.6f, 0f, 1f, ParamUnit.PERCENT, displayFactor = 100f),
            ParamDef("radius", "Radius", 30f, 0f, 100f, ParamUnit.PIXELS),
            ParamDef("intensity", "Intensitas", 1f, 0f, 3f, ParamUnit.PERCENT, displayFactor = 100f),
        ),
        colors = listOf(ColorParamDef("tint", "Warna glow", WHITE)),
        padding = { it["radius"] ?: 0f },
        needsOriginal = true,
        passes = listOf(
            EffectPass(
                """
void main() {
    float r = max(u_radius * uPxPerUnit, 0.5);
    float sigma = max(r * 0.70710678 / 3.0, 0.3);
    float stp = max(1.0, sigma * ${ShaderLib.SPACING_1});
    vec4 sum = vec4(0.0);
    float wsum = 0.0;
    for (int i = -8; i <= 8; i++) {
        float o = float(i) * stp;
        float w = exp(-0.5 * o * o / (sigma * sigma));
        vec4 s = texture2D(uTex, vTex + vec2(o * uTexel.x, 0.0));
        float k = smoothstep(u_threshold, u_threshold + 0.2, luma(unpremul(s).rgb));
        sum += s * (k * w);
        wsum += w;
    }
    gl_FragColor = sum / wsum;
}
""",
            ),
            EffectPass(glowBlur(1)),
            EffectPass(glowBlur(2)),
            EffectPass(glowBlur(3)),
            EffectPass(
                """
void main() {
    vec4 base = texture2D(uOrig, vTex);
    vec4 g = texture2D(uTex, vTex) * u_intensity;
    g = vec4(g.rgb * u_tint.rgb, g.a) * u_tint.a;
    g = clamp(g, 0.0, 1.0);
    gl_FragColor = base + g - base * g;
}
""",
            ),
        ),
    )

    /** Lintasan blur penuh warna untuk Glow; radius sekecil 0,5 px agar tetap berjalan bila radius 0 (hasilnya hampir identitas). */
    private fun glowBlur(pass: Int): String = ShaderLib.GAUSS + """
void main() {
    float r = max(u_radius * uPxPerUnit, 0.5);
    gl_FragColor = gaussBlur(vTex, ${if (pass % 2 == 0) "vec2(1.0, 0.0)" else "vec2(0.0, 1.0)"}, r, ${ShaderLib.spacing(pass)});
}
"""

    /**
     * Bayangan jatuh (5 lintasan): 0 = ambil alfa yang digeser lalu blur mendatar (tahap 1), 1 = tegak, 2 = mendatar
     * (tahap 2), 3 = tegak, 4 = taruh bayangan di bawah gambar asli. Offset positif = ke kanan/bawah (sumbu y mengarah ke
     * bawah seperti kanvas).
     */
    private val dropShadow = EffectDef(
        id = "drop_shadow", name = "Bayangan", category = CATEGORY_LIGHT,
        params = listOf(
            ParamDef("offset_x", "Geser X", 12f, -200f, 200f, ParamUnit.PIXELS),
            ParamDef("offset_y", "Geser Y", 12f, -200f, 200f, ParamUnit.PIXELS),
            ParamDef("blur", "Blur", 12f, 0f, 100f, ParamUnit.PIXELS),
            ParamDef("opacity", "Opasitas", 0.6f, 0f, 1f, ParamUnit.PERCENT, displayFactor = 100f),
        ),
        colors = listOf(ColorParamDef("color", "Warna bayangan", BLACK)),
        padding = { maxOf(kotlin.math.abs(it["offset_x"] ?: 0f), kotlin.math.abs(it["offset_y"] ?: 0f)) + (it["blur"] ?: 0f) },
        needsOriginal = true,
        passes = listOf(
            // bayangan di titik P berasal dari sumber di P - offset: hanya lintasan pertama yang menggeser
            EffectPass(ShaderLib.alphaBlurPass(0, "u_blur", "vec2(u_offset_x, u_offset_y) * uPxPerUnit * uTexel")),
            EffectPass(ShaderLib.alphaBlurPass(1, "u_blur")),
            EffectPass(ShaderLib.alphaBlurPass(2, "u_blur")),
            EffectPass(ShaderLib.alphaBlurPass(3, "u_blur")),
            EffectPass(
                """
void main() {
    vec4 base = texture2D(uOrig, vTex);
    float a = texture2D(uTex, vTex).a * u_opacity * u_color.a;
    vec4 shadow = vec4(u_color.rgb * a, a);
    gl_FragColor = base + shadow * (1.0 - base.a);
}
""",
            ),
        ),
    )

    /** Vinyet: menggelapkan tepi layer. Bentuk elips mengikuti proporsi layer; [size] = batas mulai gelap (0 = pusat, 1 = sudut). */
    private val vignette = EffectDef(
        id = "vignette", name = "Vinyet", category = CATEGORY_LIGHT,
        params = listOf(
            ParamDef("amount", "Jumlah", 0.6f, 0f, 1f, ParamUnit.PERCENT, displayFactor = 100f),
            ParamDef("size", "Ukuran", 0.5f, 0f, 1f, ParamUnit.PERCENT, displayFactor = 100f),
            ParamDef("softness", "Kelembutan", 0.5f, 0f, 1f, ParamUnit.PERCENT, displayFactor = 100f),
        ),
        passes = listOf(
            EffectPass(
                """
void main() {
    vec4 c = texture2D(uTex, vTex);
    float d = length((vTex - 0.5) * 2.0) * 0.70710678;
    float v = 1.0 - smoothstep(u_size, u_size + u_softness + 0.001, d);
    gl_FragColor = vec4(c.rgb * mix(1.0, v, u_amount), c.a);
}
""",
            ),
        ),
    )

    val defs: List<EffectDef> = listOf(glow, dropShadow, vignette)
}
