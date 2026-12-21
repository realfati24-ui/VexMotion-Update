package com.vexmotion.effects

/** Pembuat kode shader untuk lintasan efek. Murni (string saja), sehingga bisa diuji tanpa GPU. */
object EffectShaders {
    /** Vertex shader semua lintasan efek: kuad layar penuh; `vTex` = (aPos + 1) / 2, baris pertama tekstur = tepi atas layer. */
    const val PASS_VERTEX = """
attribute vec4 aPos;
varying vec2 vTex;
void main() {
    vTex = aPos.xy * 0.5 + 0.5;
    gl_Position = vec4(aPos.xy, 0.0, 1.0);
}
"""

    private const val HEADER = """
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
varying vec2 vTex;
uniform sampler2D uTex;
uniform vec2 uSize;
uniform vec2 uTexel;
uniform float uPxPerUnit;
uniform float uTime;
uniform float uPass;
vec4 unpremul(vec4 c) { return c.a > 0.0001 ? vec4(c.rgb / c.a, c.a) : vec4(0.0); }
vec4 premul(vec4 c) { return vec4(c.rgb * c.a, c.a); }
float luma(vec3 c) { return dot(c, vec3(0.299, 0.587, 0.114)); }
float rand(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}
"""

    /** Nama uniform untuk parameter [id]. */
    fun uniformName(id: String) = "u_$id"

    /** Sumber lengkap shader fragmen untuk lintasan ke-[pass] dari [def]: header + deklarasi uniform parameter + isi lintasan. */
    fun fragment(def: EffectDef, pass: Int): String = buildString {
        append(HEADER)
        if (def.needsOriginal) append("uniform sampler2D uOrig;\n")
        for (p in def.params) append("uniform float ").append(uniformName(p.id)).append(";\n")
        for (c in def.colors) append("uniform vec4 ").append(uniformName(c.id)).append(";\n")
        append(def.passes[pass].body)
    }
}
