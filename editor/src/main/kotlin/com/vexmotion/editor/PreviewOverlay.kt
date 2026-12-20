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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.vexmotion.animation.LayerSpace
import com.vexmotion.animation.Prop
import com.vexmotion.project.LayerDoc
import com.vexmotion.project.MediaRef
import com.vexmotion.renderer.TextLayoutEngine
import com.vexmotion.timeline.TransformOps
import com.vexmotion.vector.PathOps
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Persegi bingkai layer di ruang lokal: [pusatX, pusatY, setengahLebar, setengahTinggi]. Layer media = aspect-fit di kanvas;
 * layer bentuk = kotak gambar bentuknya; layer teks = blok teks hasil tata letak. Null bila tidak ada yang bisa dibingkai
 * (mis. path kosong atau teks kosong).
 */
internal fun localFrame(l: LayerDoc, m: MediaRef?, canvasW: Int, canvasH: Int): FloatArray? {
    l.shape?.let { sh ->
        val b = sh.renderBounds() ?: return null
        return floatArrayOf((b[0] + b[2]) / 2f, (b[1] + b[3]) / 2f, (b[2] - b[0]) / 2f, (b[3] - b[1]) / 2f)
    }
    l.text?.let { return TextLayoutEngine.frame(it) }
    if (m == null) return null
    val fit = minOf(canvasW.toFloat() / m.width, canvasH.toFloat() / m.height)
    return floatArrayOf(0f, 0f, m.width * fit / 2f, m.height * fit / 2f)
}

/** Waktu semua keyframe posisi (X atau Y), terurut. Kosong bila posisi tidak beranimasi. */
private fun pathKeyTimes(l: LayerDoc): List<Long> =
    (l.transform.posX.keys + l.transform.posY.keys).map { it.timeUs }.distinct().sorted()

/**
 * Lapisan di atas preview: bingkai layer terpilih, motion path (jejak posisi dengan titik keyframe), dan geser.
 * Seret titik keyframe di jalur untuk mengubah posisinya di waktu itu; seret di tempat lain untuk memindahkan layer
 * di waktu playhead. Satu gestur = satu langkah urungkan.
 * Kelengkungan jalur berasal dari kurva ease sumbu X dan Y yang berbeda; belum ada pegangan tangen spasial.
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
    maskSel: Int = -1,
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
            // mode: 0 = tidak aktif, 1 = pindah layer, 2 = seret titik keyframe di jalur
            var mode = 0
            var keyT = 0L
            var x0 = 0f
            var y0 = 0f
            var accX = 0f
            var accY = 0f
            detectDragGestures(
                onDragStart = { off ->
                    val l = latestLayer
                    if (l != null) {
                        val toView = size.width / canvasW.toFloat()
                        val hit = pathKeyTimes(l)
                            .map { kt ->
                                val d = hypot(size.width / 2 + l.transform.posX.valueAt(kt) * toView - off.x,
                                    size.height / 2 + l.transform.posY.valueAt(kt) * toView - off.y)
                                kt to d
                            }
                            .minByOrNull { it.second }?.takeIf { it.second <= 28.dp.toPx() }
                        if (hit != null) {
                            mode = 2; keyT = hit.first
                            x0 = l.transform.posX.valueAt(keyT); y0 = l.transform.posY.valueAt(keyT)
                        } else if (latestTime >= l.startUs && latestTime < l.endUs) {
                            mode = 1
                            val v = l.transform.at(latestSnap)
                            x0 = v.posX; y0 = v.posY
                        }
                        if (mode != 0) { cbStart(); accX = 0f; accY = 0f }
                    }
                },
                onDrag = { change, amount ->
                    if (mode != 0) {
                        change.consume()
                        accX += amount.x; accY += amount.y
                        val k = canvasW.toFloat() / size.width
                        val id = latestLayer?.id
                        if (id != null) {
                            val nx = x0 + accX * k
                            val ny = y0 + accY * k
                            val at = if (mode == 2) keyT else latestSnap
                            cbMove { list -> TransformOps.setProps(list, id, at, mapOf(Prop.POS_X to nx, Prop.POS_Y to ny), latestTol) }
                        }
                    }
                },
                onDragEnd = { if (mode != 0) { cbEnd(); mode = 0 } },
                onDragCancel = { if (mode != 0) { cbEnd(); mode = 0 } },
            )
        },
    ) {
        val l = layer
        if (l == null) return@Canvas
        val k = size.width / canvasW
        fun view(x: Float, y: Float) = Offset(size.width / 2 + x * k, size.height / 2 + y * k)

        // ---- motion path ----
        val kts = pathKeyTimes(l)
        if (kts.isNotEmpty()) {
            if (kts.size >= 2) {
                val first = kts.first()
                val last = kts.last()
                val steps = ((last - first) / 16_667L).toInt().coerceIn(2, 300)
                val path = Path()
                for (i in 0..steps) {
                    val t = first + (last - first) * i / steps
                    val p = view(l.transform.posX.valueAt(t), l.transform.posY.valueAt(t))
                    if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
                }
                drawPath(path, color.copy(alpha = 0.8f), style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))))
            }
            for (kt in kts) {
                val p = view(l.transform.posX.valueAt(kt), l.transform.posY.valueAt(kt))
                val here = abs(kt - timeUs) <= tolUs
                drawCircle(if (here) color else Color.White, 6.dp.toPx(), p)
                drawCircle(color, 6.dp.toPx(), p, style = Stroke(1.5.dp.toPx()))
            }
        }

        // ---- bingkai layer pada waktu saat ini ----
        val fc = localFrame(l, media, canvasW, canvasH)
        if (fc != null && timeUs >= l.startUs && timeUs < l.endUs) {
            val v = l.transform.at(timeUs)
            val hw = fc[2]
            val hh = fc[3]
            val rad = Math.toRadians(v.rotation.toDouble())
            val c = cos(rad).toFloat()
            val s = sin(rad).toFloat()
            fun pt(cx: Float, cy: Float): Offset {
                val lx = (cx - v.anchorX) * v.scaleX
                val ly = (cy - v.anchorY) * v.scaleY
                return view(v.posX + lx * c - ly * s, v.posY + lx * s + ly * c)
            }
            val frame = Path().apply {
                val a = pt(fc[0] - hw, fc[1] - hh); moveTo(a.x, a.y)
                val b = pt(fc[0] + hw, fc[1] - hh); lineTo(b.x, b.y)
                val d = pt(fc[0] + hw, fc[1] + hh); lineTo(d.x, d.y)
                val e = pt(fc[0] - hw, fc[1] + hh); lineTo(e.x, e.y)
                close()
            }
            drawPath(frame, color, style = Stroke(2.dp.toPx()))
        }

        // ---- garis tepi mask (putus-putus; mask terpilih lebih tebal) ----
        if (l.masks.isNotEmpty() && timeUs >= l.startUs && timeUs < l.endUs) {
            val v = l.transform.at(timeUs)
            val maskColor = Color(0xFFFF9F43)
            l.masks.forEachIndexed { i, m ->
                if (m.path.segmentCount <= 0) return@forEachIndexed
                val outline = Path()
                PathOps.samples(m.path, 16).forEachIndexed { k, s ->
                    val c = LayerSpace.toCanvas(v, s.x, s.y)
                    val o = view(c.first, c.second)
                    if (k == 0) outline.moveTo(o.x, o.y) else outline.lineTo(o.x, o.y)
                }
                if (m.path.nodes.size >= 3) outline.close()
                val picked = i == maskSel
                drawPath(
                    outline, (if (m.isActive) maskColor else Color.Gray).copy(alpha = if (picked) 0.95f else 0.5f),
                    style = Stroke((if (picked) 2.dp else 1.dp).toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))),
                )
            }
        }
    }
}
