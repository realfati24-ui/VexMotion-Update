package com.vexmotion.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.vexmotion.animation.Prop
import com.vexmotion.project.LayerDoc
import com.vexmotion.project.MediaRef
import com.vexmotion.timeline.TransformOps
import kotlin.math.cos
import kotlin.math.sin

/**
 * Lapisan di atas preview: menggambar bingkai layer terpilih (mengikuti posisi, skala, rotasi) dan
 * memindahkan layer saat digeser. Satu gestur geser = satu langkah urungkan.
 */
@Composable
fun PreviewOverlay(
    layer: LayerDoc?,
    media: MediaRef?,
    timeUs: Long,
    snapTimeUs: Long,
    tolUs: Long,
    canvasW: Int,
    canvasH: Int,
    onDragStart: () -> Unit,
    onDragMove: ((List<LayerDoc>) -> List<LayerDoc>) -> Unit,
    onDragEnd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val color = MaterialTheme.colorScheme.primary
    val latestLayer by rememberUpdatedState(layer)
    val latestTime by rememberUpdatedState(timeUs)
    val latestSnap by rememberUpdatedState(snapTimeUs)
    val latestTol by rememberUpdatedState(tolUs)
    val cbStart by rememberUpdatedState(onDragStart)
    val cbMove by rememberUpdatedState(onDragMove)
    val cbEnd by rememberUpdatedState(onDragEnd)

    Canvas(
        modifier.fillMaxSize().pointerInput(layer?.id, canvasW) {
            var active = false
            var x0 = 0f
            var y0 = 0f
            var accX = 0f
            var accY = 0f
            detectDragGestures(
                onDragStart = {
                    val l = latestLayer
                    if (l != null && latestTime >= l.startUs && latestTime < l.endUs) {
                        cbStart()
                        val v = l.transform.at(latestSnap)
                        x0 = v.posX; y0 = v.posY; accX = 0f; accY = 0f
                        active = true
                    }
                },
                onDrag = { change, amount ->
                    if (active) {
                        change.consume()
                        accX += amount.x; accY += amount.y
                        val k = canvasW.toFloat() / size.width
                        val id = latestLayer?.id
                        if (id != null) {
                            val nx = x0 + accX * k
                            val ny = y0 + accY * k
                            cbMove { list -> TransformOps.setProps(list, id, latestSnap, mapOf(Prop.POS_X to nx, Prop.POS_Y to ny), latestTol) }
                        }
                    }
                },
                onDragEnd = { if (active) { cbEnd(); active = false } },
                onDragCancel = { if (active) { cbEnd(); active = false } },
            )
        },
    ) {
        val l = layer
        val m = media
        if (l != null && m != null && timeUs >= l.startUs && timeUs < l.endUs) {
            val v = l.transform.at(timeUs)
            val fit = minOf(canvasW.toFloat() / m.width, canvasH.toFloat() / m.height)
            val hw = m.width * fit / 2f
            val hh = m.height * fit / 2f
            val k = size.width / canvasW
            val rad = Math.toRadians(v.rotation.toDouble())
            val c = cos(rad).toFloat()
            val s = sin(rad).toFloat()
            fun pt(cx: Float, cy: Float): Offset {
                val lx = (cx - v.anchorX) * v.scaleX
                val ly = (cy - v.anchorY) * v.scaleY
                return Offset(size.width / 2 + (v.posX + lx * c - ly * s) * k, size.height / 2 + (v.posY + lx * s + ly * c) * k)
            }
            val path = Path().apply {
                val a = pt(-hw, -hh); moveTo(a.x, a.y)
                val b = pt(hw, -hh); lineTo(b.x, b.y)
                val d = pt(hw, hh); lineTo(d.x, d.y)
                val e = pt(-hw, hh); lineTo(e.x, e.y)
                close()
            }
            drawPath(path, color, style = Stroke(width = 2.dp.toPx()))
        }
    }
}
