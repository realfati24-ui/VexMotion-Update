package com.vexmotion.effects

import com.vexmotion.effects.EffectCatalog.CATEGORY_KEYING

internal object CatalogKeying {
    private const val GREEN = 0xFF00FF00.toInt()

    /**
     * Chroma key di ruang CbCr (BT.601), jadi tahan terhadap bayangan terang/gelap pada layar hijau/biru. Jarak warna piksel
     * ke warna kunci: di bawah [similarity] sepenuhnya dihapus, lalu naik halus sepanjang [smoothness]. Spill dikurangi dengan
     * menurunkan saturasi piksel yang masih dekat warna kunci.
     */
    private val chromaKey = EffectDef(
        id = "chroma_key", name = "Chroma Key", category = CATEGORY_KEYING,
        params = listOf(
            ParamDef("similarity", "Kemiripan", 0.4f, 0f, 1f, ParamUnit.PERCENT, displayFactor = 100f),
            ParamDef("smoothness", "Kehalusan tepi", 0.15f, 0f, 1f, ParamUnit.PERCENT, displayFactor = 100f),
            ParamDef("spill", "Kurangi spill", 0.5f, 0f, 1f, ParamUnit.PERCENT, displayFactor = 100f),
        ),
        colors = listOf(ColorParamDef("key", "Warna kunci", GREEN)),
        passes = listOf(
            EffectPass(
                """
vec2 cbcr(vec3 c) {
    return vec2(-0.168736 * c.r - 0.331264 * c.g + 0.5 * c.b, 0.5 * c.r - 0.418688 * c.g - 0.081312 * c.b);
}
void main() {
    vec4 c = unpremul(texture2D(uTex, vTex));
    float dist = distance(cbcr(c.rgb), cbcr(u_key.rgb));
    float t0 = u_similarity * 0.6;
    float t1 = t0 + u_smoothness * 0.4 + 0.0001;
    float keep = smoothstep(t0, t1, dist);
    float sp = u_spill * (1.0 - smoothstep(t1, t1 + 0.2, dist));
    vec3 rgb = mix(c.rgb, vec3(luma(c.rgb)), sp);
    gl_FragColor = premul(vec4(rgb, c.a * keep));
}
""",
            ),
        ),
    )

    /** Luma key: menghapus bagian gelap atau terang berdasarkan kecerahan. */
    private val lumaKey = EffectDef(
        id = "luma_key", name = "Luma Key", category = CATEGORY_KEYING,
        params = listOf(
            ParamDef("mode", "Hapus bagian", 0f, 0f, 1f, options = listOf("Gelap", "Terang")),
            ParamDef("threshold", "Ambang", 0.3f, 0f, 1f, ParamUnit.PERCENT, displayFactor = 100f),
            ParamDef("softness", "Kehalusan tepi", 0.1f, 0f, 1f, ParamUnit.PERCENT, displayFactor = 100f),
        ),
        passes = listOf(
            EffectPass(
                """
void main() {
    vec4 c = unpremul(texture2D(uTex, vTex));
    float l = luma(c.rgb);
    float keepDark = smoothstep(u_threshold, u_threshold + u_softness + 0.0001, l);
    float keepLight = 1.0 - smoothstep(u_threshold - u_softness - 0.0001, u_threshold, l);
    float keep = u_mode < 0.5 ? keepDark : keepLight;
    gl_FragColor = premul(vec4(c.rgb, c.a * keep));
}
""",
            ),
        ),
    )

    val defs: List<EffectDef> = listOf(chromaKey, lumaKey)
}
