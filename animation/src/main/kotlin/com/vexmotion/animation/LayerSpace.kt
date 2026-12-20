package com.vexmotion.animation

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Konversi koordinat antara ruang lokal layer dan ruang kanvas (piksel, asal di tengah kanvas, Y ke bawah), memakai
 * rumus yang sama dengan renderer: kanvas = posisi + rotasi * skala * (lokal - anchor). Dipakai pen tool untuk menaruh
 * titik di tempat jari menyentuh walau layer sudah digeser, diputar, atau diskalakan.
 */
object LayerSpace {
    private const val MIN_SCALE = 1e-4f

    fun toCanvas(v: TransformValues, lx: Float, ly: Float): Pair<Float, Float> {
        val px = (lx - v.anchorX) * v.scaleX
        val py = (ly - v.anchorY) * v.scaleY
        val r = Math.toRadians(v.rotation.toDouble())
        val c = cos(r).toFloat()
        val s = sin(r).toFloat()
        return (v.posX + px * c - py * s) to (v.posY + px * s + py * c)
    }

    fun toLocal(v: TransformValues, cx: Float, cy: Float): Pair<Float, Float> {
        val dx = cx - v.posX
        val dy = cy - v.posY
        val r = Math.toRadians(v.rotation.toDouble())
        val c = cos(r).toFloat()
        val s = sin(r).toFloat()
        // rotasi balik
        val rx = dx * c + dy * s
        val ry = -dx * s + dy * c
        val sx = if (abs(v.scaleX) < MIN_SCALE) MIN_SCALE else v.scaleX
        val sy = if (abs(v.scaleY) < MIN_SCALE) MIN_SCALE else v.scaleY
        return (rx / sx + v.anchorX) to (ry / sy + v.anchorY)
    }
}
