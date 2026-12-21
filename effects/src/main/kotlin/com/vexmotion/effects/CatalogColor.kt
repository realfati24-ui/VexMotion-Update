package com.vexmotion.effects

import com.vexmotion.effects.EffectCatalog.CATEGORY_COLOR

internal object CatalogColor {
    private const val BLACK = 0xFF000000.toInt()
    private const val WHITE = 0xFFFFFFFF.toInt()

    /** Level: titik hitam/putih masukan dan gamma (gamma > 1 mencerahkan tengah). */
    private val levels = EffectDef(
        id = "levels", name = "Level", category = CATEGORY_COLOR,
        params = listOf(
            ParamDef("black", "Titik hitam", 0f, 0f, 0.95f, ParamUnit.PERCENT, displayFactor = 100f),
            ParamDef("white", "Titik putih", 1f, 0.05f, 1f, ParamUnit.PERCENT, displayFactor = 100f),
            ParamDef("gamma", "Gamma", 1f, 0.2f, 3f, decimals = 2),
        ),
        passes = listOf(
            EffectPass(
                """
void main() {
    vec4 c = unpremul(texture2D(uTex, vTex));
    float span = max(u_white - u_black, 0.01);
    vec3 rgb = clamp((c.rgb - u_black) / span, 0.0, 1.0);
    rgb = pow(rgb, vec3(1.0 / max(u_gamma, 0.01)));
    gl_FragColor = premul(vec4(rgb, c.a));
}
""",
            ),
        ),
    )

    /** Tint: memetakan kecerahan ke gradasi [dark] -> [light]. Bawaan hitam-putih penuh = hitam putih (grayscale). */
    private val tint = EffectDef(
        id = "tint", name = "Tint dan hitam-putih", category = CATEGORY_COLOR,
        params = listOf(ParamDef("amount", "Jumlah", 1f, 0f, 1f, ParamUnit.PERCENT, displayFactor = 100f)),
        colors = listOf(ColorParamDef("dark", "Warna gelap", BLACK), ColorParamDef("light", "Warna terang", WHITE)),
        passes = listOf(
            EffectPass(
                """
void main() {
    vec4 c = unpremul(texture2D(uTex, vTex));
    vec3 mapped = mix(u_dark.rgb, u_light.rgb, clamp(luma(c.rgb), 0.0, 1.0));
    gl_FragColor = premul(vec4(mix(c.rgb, mapped, u_amount), c.a));
}
""",
            ),
        ),
    )

    val defs: List<EffectDef> = listOf(levels, tint)
}
