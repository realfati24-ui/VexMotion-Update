package com.vexmotion.effects

/**
 * Daftar efek. Empat efek dasar Tahap 11 ada di sini (menguji engine: satu lintasan, dua lintasan dengan ruang tambahan);
 * efek Tahap 12 ada per kategori di `CatalogBlur`, `CatalogColor`, `CatalogLight`, `CatalogKeying`, dan `CatalogStyle`.
 * Urutan [defs] = urutan di panel (per kategori). Id efek yang sudah dirilis tidak boleh berubah: tersimpan di file proyek.
 */
internal object EffectCatalog {
    const val CATEGORY_COLOR = "Warna"
    const val CATEGORY_BLUR = "Blur"
    const val CATEGORY_LIGHT = "Cahaya"
    const val CATEGORY_KEYING = "Keying"
    const val CATEGORY_STYLE = "Stilisasi"

    /** Urutan kategori di panel. */
    val categories = listOf(CATEGORY_BLUR, CATEGORY_COLOR, CATEGORY_LIGHT, CATEGORY_KEYING, CATEGORY_STYLE)

    private val brightnessContrast = EffectDef(
        id = "brightness_contrast", name = "Kecerahan dan kontras", category = CATEGORY_COLOR,
        params = listOf(
            ParamDef("brightness", "Kecerahan", 0f, -1f, 1f, ParamUnit.PERCENT, displayFactor = 100f),
            ParamDef("contrast", "Kontras", 0f, -1f, 1f, ParamUnit.PERCENT, displayFactor = 100f),
        ),
        passes = listOf(
            EffectPass(
                """
void main() {
    vec4 c = unpremul(texture2D(uTex, vTex));
    vec3 rgb = c.rgb + u_brightness;
    rgb = (rgb - 0.5) * (1.0 + u_contrast) + 0.5;
    gl_FragColor = premul(vec4(clamp(rgb, 0.0, 1.0), c.a));
}
""",
            ),
        ),
    )

    private val hueSaturation = EffectDef(
        id = "hue_saturation", name = "Rona dan saturasi", category = CATEGORY_COLOR,
        params = listOf(
            ParamDef("hue", "Rona", 0f, -180f, 180f, ParamUnit.DEGREES),
            ParamDef("saturation", "Saturasi", 0f, -1f, 1f, ParamUnit.PERCENT, displayFactor = 100f),
        ),
        passes = listOf(
            EffectPass(
                """
vec3 hueRotate(vec3 c, float a) {
    float cs = cos(a);
    float sn = sin(a);
    // matriks hue-rotate (seperti CSS), ditulis per kolom karena mat3 GLSL berurutan kolom
    mat3 m = mat3(
        0.213 + cs * 0.787 - sn * 0.213, 0.213 - cs * 0.213 + sn * 0.143, 0.213 - cs * 0.213 - sn * 0.787,
        0.715 - cs * 0.715 - sn * 0.715, 0.715 + cs * 0.285 + sn * 0.140, 0.715 - cs * 0.715 + sn * 0.715,
        0.072 - cs * 0.072 + sn * 0.928, 0.072 - cs * 0.072 - sn * 0.283, 0.072 + cs * 0.928 + sn * 0.072);
    return m * c;
}
void main() {
    vec4 c = unpremul(texture2D(uTex, vTex));
    vec3 rgb = hueRotate(c.rgb, u_hue * 0.01745329);
    rgb = mix(vec3(luma(rgb)), rgb, 1.0 + u_saturation);
    gl_FragColor = premul(vec4(clamp(rgb, 0.0, 1.0), c.a));
}
""",
            ),
        ),
    )

    private val invert = EffectDef(
        id = "invert", name = "Negatif", category = CATEGORY_COLOR,
        params = listOf(ParamDef("amount", "Jumlah", 1f, 0f, 1f, ParamUnit.PERCENT, displayFactor = 100f)),
        passes = listOf(
            EffectPass(
                """
void main() {
    vec4 c = unpremul(texture2D(uTex, vTex));
    gl_FragColor = premul(vec4(mix(c.rgb, 1.0 - c.rgb, u_amount), c.a));
}
""",
            ),
        ),
    )

    /** Blur kotak dua lintasan (mendatar lalu tegak). Cepat tetapi kasar pada radius besar; untuk hasil halus pakai Gaussian Blur. */
    private val boxBlur = EffectDef(
        id = "box_blur", name = "Blur cepat", category = CATEGORY_BLUR,
        params = listOf(ParamDef("radius", "Radius", 10f, 0f, 60f, ParamUnit.PIXELS)),
        padding = { it["radius"] ?: 0f },
        passes = List(2) {
            EffectPass(
                """
void main() {
    float r = u_radius * uPxPerUnit;
    if (r < 0.5) {
        gl_FragColor = texture2D(uTex, vTex);
        return;
    }
    vec2 dir = uPass < 0.5 ? vec2(1.0, 0.0) : vec2(0.0, 1.0);
    vec4 sum = vec4(0.0);
    for (int i = -8; i <= 8; i++) {
        float o = float(i) / 8.0 * r;
        sum += texture2D(uTex, vTex + dir * o * uTexel);
    }
    gl_FragColor = sum / 17.0;
}
""",
            )
        },
    )

    val defs: List<EffectDef> =
        CatalogBlur.defs + listOf(boxBlur) +
            listOf(brightnessContrast, hueSaturation, invert) + CatalogColor.defs +
            CatalogLight.defs + CatalogKeying.defs + CatalogStyle.defs
}
