package com.vexmotion.animation

import kotlinx.serialization.Serializable

/**
 * Properti transform sebuah layer. Satuan: piksel kanvas dengan titik asal di tengah kanvas, sumbu Y ke bawah;
 * skala 1 = 100%; rotasi derajat searah jarum jam; opasitas 0..1. Anchor = titik pivot relatif terhadap pusat layer.
 */
enum class Prop(val default: Float) {
    POS_X(0f), POS_Y(0f), SCALE_X(1f), SCALE_Y(1f), ROTATION(0f), OPACITY(1f), ANCHOR_X(0f), ANCHOR_Y(0f)
}

data class TransformValues(
    val posX: Float = 0f,
    val posY: Float = 0f,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    val rotation: Float = 0f,
    val opacity: Float = 1f,
    val anchorX: Float = 0f,
    val anchorY: Float = 0f,
)

@Serializable
data class Transform(
    val posX: AnimatedFloat = AnimatedFloat(0f),
    val posY: AnimatedFloat = AnimatedFloat(0f),
    val scaleX: AnimatedFloat = AnimatedFloat(1f),
    val scaleY: AnimatedFloat = AnimatedFloat(1f),
    val rotation: AnimatedFloat = AnimatedFloat(0f),
    val opacity: AnimatedFloat = AnimatedFloat(1f),
    val anchorX: AnimatedFloat = AnimatedFloat(0f),
    val anchorY: AnimatedFloat = AnimatedFloat(0f),
) {
    operator fun get(p: Prop): AnimatedFloat = when (p) {
        Prop.POS_X -> posX; Prop.POS_Y -> posY
        Prop.SCALE_X -> scaleX; Prop.SCALE_Y -> scaleY
        Prop.ROTATION -> rotation; Prop.OPACITY -> opacity
        Prop.ANCHOR_X -> anchorX; Prop.ANCHOR_Y -> anchorY
    }

    fun with(p: Prop, v: AnimatedFloat): Transform = when (p) {
        Prop.POS_X -> copy(posX = v); Prop.POS_Y -> copy(posY = v)
        Prop.SCALE_X -> copy(scaleX = v); Prop.SCALE_Y -> copy(scaleY = v)
        Prop.ROTATION -> copy(rotation = v); Prop.OPACITY -> copy(opacity = v)
        Prop.ANCHOR_X -> copy(anchorX = v); Prop.ANCHOR_Y -> copy(anchorY = v)
    }

    fun at(timeUs: Long) = TransformValues(
        posX.valueAt(timeUs), posY.valueAt(timeUs),
        scaleX.valueAt(timeUs), scaleY.valueAt(timeUs),
        rotation.valueAt(timeUs), opacity.valueAt(timeUs).coerceIn(0f, 1f),
        anchorX.valueAt(timeUs), anchorY.valueAt(timeUs),
    )

    fun shifted(deltaUs: Long): Transform =
        if (deltaUs == 0L) this else Prop.entries.fold(this) { t, p -> t.with(p, t[p].shifted(deltaUs)) }

    /** Semua waktu keyframe dari semua properti, terurut dan unik. */
    fun keyTimes(): List<Long> = Prop.entries.flatMap { p -> this[p].keys.map { it.timeUs } }.distinct().sorted()

    fun isValid(): Boolean = Prop.entries.all { this[it].isValid() }
}
