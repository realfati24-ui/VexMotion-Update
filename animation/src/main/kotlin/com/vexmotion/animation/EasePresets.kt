package com.vexmotion.animation

data class EasePreset(val name: String, val x1: Float, val y1: Float, val x2: Float, val y2: Float)

/** Preset kurva untuk editor Bezier. Nilai y di luar 0..1 menghasilkan overshoot/antisipasi. */
object EasePresets {
    val all: List<EasePreset> = listOf(
        EasePreset("Linear", 0f, 0f, 1f, 1f),
        EasePreset("Ease", 0.25f, 0.1f, 0.25f, 1f),
        EasePreset("Ease In", 0.42f, 0f, 1f, 1f),
        EasePreset("Ease Out", 0f, 0f, 0.58f, 1f),
        EasePreset("Ease In-Out", 0.42f, 0f, 0.58f, 1f),
        EasePreset("Standar", 0.4f, 0f, 0.2f, 1f),
        EasePreset("Overshoot", 0.34f, 1.56f, 0.64f, 1f),
        EasePreset("Antisipasi", 0.36f, 0f, 0.66f, -0.56f),
    )
}
