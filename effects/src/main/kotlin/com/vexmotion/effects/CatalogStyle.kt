package com.vexmotion.effects

import com.vexmotion.effects.EffectCatalog.CATEGORY_STYLE

internal object CatalogStyle {
    /** Pertajam (unsharp mask): gambar ditambah selisihnya dengan versi buramnya (8 tetangga pada jarak [radius]). */
    private val sharpen = EffectDef(
        id = "sharpen", name = "Pertajam", category = CATEGORY_STYLE,
        params = listOf(
            ParamDef("amount", "Jumlah", 1f, 0f, 3f, ParamUnit.PERCENT, displayFactor = 100f),
            ParamDef("radius", "Radius", 1.5f, 0.5f, 6f, ParamUnit.PIXELS, decimals = 1),
        ),
        passes = listOf(
            EffectPass(
                """
void main() {
    vec2 o = u_radius * uPxPerUnit * uTexel;
    vec4 c = texture2D(uTex, vTex);
    vec4 b = texture2D(uTex, vTex + vec2(o.x, 0.0)) + texture2D(uTex, vTex - vec2(o.x, 0.0))
        + texture2D(uTex, vTex + vec2(0.0, o.y)) + texture2D(uTex, vTex - vec2(0.0, o.y))
        + texture2D(uTex, vTex + o) + texture2D(uTex, vTex - o)
        + texture2D(uTex, vTex + vec2(o.x, -o.y)) + texture2D(uTex, vTex + vec2(-o.x, o.y));
    b *= 0.125;
    vec4 u = unpremul(c);
    vec4 ub = unpremul(b);
    vec3 rgb = clamp(u.rgb + (u.rgb - ub.rgb) * u_amount, 0.0, 1.0);
    gl_FragColor = premul(vec4(rgb, c.a));
}
""",
            ),
        ),
    )

    /** Mosaik: tiap kotak [size] piksel kanvas diisi warna di tengahnya. */
    private val pixelate = EffectDef(
        id = "pixelate", name = "Mosaik", category = CATEGORY_STYLE,
        params = listOf(ParamDef("size", "Ukuran kotak", 12f, 1f, 100f, ParamUnit.PIXELS)),
        passes = listOf(
            EffectPass(
                """
void main() {
    float cell = max(u_size * uPxPerUnit, 1.0);
    vec2 p = vTex * uSize;
    vec2 snapped = (floor(p / cell) + 0.5) * cell;
    gl_FragColor = texture2D(uTex, snapped / uSize);
}
""",
            ),
        ),
    )

    /** Grain film: derau acak yang berganti 24 kali per detik. Tidak memengaruhi bagian transparan. */
    private val grain = EffectDef(
        id = "film_grain", name = "Grain film", category = CATEGORY_STYLE,
        params = listOf(
            ParamDef("amount", "Jumlah", 0.25f, 0f, 1f, ParamUnit.PERCENT, displayFactor = 100f),
            ParamDef("size", "Ukuran butir", 1.5f, 1f, 8f, ParamUnit.PIXELS, decimals = 1),
        ),
        usesTime = true,
        passes = listOf(
            EffectPass(
                """
void main() {
    vec4 c = unpremul(texture2D(uTex, vTex));
    float cell = max(u_size * uPxPerUnit, 1.0);
    vec2 cellId = floor(vTex * uSize / cell);
    float n = rand(cellId + floor(uTime * 24.0) * 17.31) - 0.5;
    gl_FragColor = premul(vec4(clamp(c.rgb + n * u_amount, 0.0, 1.0), c.a));
}
""",
            ),
        ),
    )

    /** Aberasi kromatik: kanal merah dan biru bergeser berlawanan arah sepanjang [angle]; hijau tetap. */
    private val chromatic = EffectDef(
        id = "chromatic_aberration", name = "Aberasi kromatik", category = CATEGORY_STYLE,
        params = listOf(
            ParamDef("amount", "Jumlah", 4f, 0f, 40f, ParamUnit.PIXELS, decimals = 1),
            ParamDef("angle", "Sudut", 0f, -180f, 180f, ParamUnit.DEGREES),
        ),
        padding = { it["amount"] ?: 0f },
        passes = listOf(
            EffectPass(
                """
void main() {
    float a = u_angle * 0.01745329;
    vec2 o = vec2(cos(a), sin(a)) * u_amount * uPxPerUnit * uTexel;
    vec4 r = texture2D(uTex, vTex + o);
    vec4 g = texture2D(uTex, vTex);
    vec4 b = texture2D(uTex, vTex - o);
    gl_FragColor = vec4(r.r, g.g, b.b, max(r.a, max(g.a, b.a)));
}
""",
            ),
        ),
    )

    /** Gelombang: menggeser piksel dengan sinus, mendatar (tergantung y) atau tegak (tergantung x), bergerak sesuai waktu. */
    private val wave = EffectDef(
        id = "wave_warp", name = "Gelombang", category = CATEGORY_STYLE,
        params = listOf(
            ParamDef("direction", "Arah geser", 0f, 0f, 1f, options = listOf("Mendatar", "Tegak")),
            ParamDef("amplitude", "Amplitudo", 10f, 0f, 60f, ParamUnit.PIXELS),
            ParamDef("wavelength", "Panjang gelombang", 80f, 10f, 400f, ParamUnit.PIXELS),
            ParamDef("speed", "Kecepatan", 0.5f, 0f, 5f, decimals = 1),
        ),
        padding = { it["amplitude"] ?: 0f },
        usesTime = true,
        passes = listOf(
            EffectPass(
                """
void main() {
    vec2 pu = vTex * uSize / uPxPerUnit;
    float amp = u_amplitude * uPxPerUnit;
    float ph = 6.2831853 * uTime * u_speed;
    vec2 off = vec2(0.0);
    if (u_direction < 0.5) {
        off.x = amp * sin(6.2831853 * pu.y / u_wavelength + ph);
    } else {
        off.y = amp * sin(6.2831853 * pu.x / u_wavelength + ph);
    }
    gl_FragColor = texture2D(uTex, vTex + off * uTexel);
}
""",
            ),
        ),
    )

    val defs: List<EffectDef> = listOf(sharpen, pixelate, grain, chromatic, wave)
}
