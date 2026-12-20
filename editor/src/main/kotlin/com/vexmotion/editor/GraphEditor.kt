package com.vexmotion.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vexmotion.animation.CubicBezier
import com.vexmotion.animation.EasePresets
import com.vexmotion.animation.GraphScale
import com.vexmotion.animation.Interp
import com.vexmotion.animation.Prop
import com.vexmotion.animation.controlPoints
import com.vexmotion.project.LayerDoc
import com.vexmotion.timeline.TransformOps
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot

private const val SAMPLES = 120
private const val Y_LO = -0.5f // rentang vertikal papan Bezier: ruang untuk overshoot
private const val Y_HI = 1.5f

private fun propLabel(p: Prop) = when (p) {
    Prop.POS_X -> "Posisi X"; Prop.POS_Y -> "Posisi Y"
    Prop.SCALE_X -> "Skala X"; Prop.SCALE_Y -> "Skala Y"
    Prop.ROTATION -> "Rotasi"; Prop.OPACITY -> "Opasitas"
    Prop.ANCHOR_X -> "Anchor X"; Prop.ANCHOR_Y -> "Anchor Y"
}

private data class Win(val t0: Long, val t1: Long, val v0: Float, val v1: Float)

/**
 * Grafik animasi: nilai satu properti terhadap waktu. Ketuk = pindahkan playhead; seret titik keyframe = ubah waktu dan
 * nilainya. Di bawahnya, papan Bezier mengedit kurva segmen yang diawali keyframe di playhead.
 */
@Composable
fun GraphEditor(
    layer: LayerDoc?,
    timeUs: Long,
    tolUs: Long,
    minGapUs: Long,
    prop: Prop,
    onProp: (Prop) -> Unit,
    snap: (Long) -> Long,
    onSeek: (Long) -> Unit,
    onEditStart: () -> Unit,
    onEdit: ((List<LayerDoc>) -> List<LayerDoc>) -> Unit,
    onEditEnd: () -> Unit,
    onSetInterp: (Prop, Interp) -> Unit,
    onSetBezier: (Prop, Float, Float, Float, Float) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text("Grafik animasi", style = MaterialTheme.typography.titleSmall)
        if (layer == null) {
            Text("Pilih layer untuk melihat kurva animasinya.", color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
            return@Column
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (p in Prop.entries) {
                FilterChip(
                    selected = p == prop, onClick = { onProp(p) },
                    label = { Text(propLabel(p) + if (layer.transform[p].isAnimated) " •" else "") },
                    colors = chipColors(),
                )
            }
        }
        val anim = layer.transform[prop]
        if (!anim.isAnimated) {
            Text("Properti ini belum beranimasi. Tekan berlian di panel Properti untuk menambah keyframe.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        ValueGraph(layer, prop, timeUs, tolUs, minGapUs, snap, onSeek, onEditStart, onEdit, onEditEnd)

        val key = anim.keyNear(timeUs, tolUs)
        val hasNext = key != null && anim.keys.indexOf(key) < anim.keys.lastIndex
        Text("Kurva ke keyframe berikutnya", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 12.dp))
        when {
            !anim.isAnimated -> Unit
            key == null -> Hint("Ketuk sebuah titik keyframe di grafik, atau pindahkan playhead ke keyframe, untuk mengatur kurvanya.")
            !hasNext -> Hint("Ini keyframe terakhir, jadi tidak ada segmen berikutnya.")
            else -> EasingEditor(layer, prop, key.interp, key.controlPoints(), key.timeUs, tolUs, onEditStart, onEdit, onEditEnd, onSetInterp, onSetBezier)
        }
    }
}

@Composable
private fun chipColors() = FilterChipDefaults.filterChipColors(
    selectedContainerColor = MaterialTheme.colorScheme.primary,
    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
)

@Composable
private fun Hint(text: String) =
    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))

// ---------------------------------------------------------------------------------------------
// Grafik nilai
// ---------------------------------------------------------------------------------------------
@Composable
private fun ValueGraph(
    layer: LayerDoc, prop: Prop, timeUs: Long, tolUs: Long, minGapUs: Long, snap: (Long) -> Long,
    onSeek: (Long) -> Unit, onEditStart: () -> Unit, onEdit: ((List<LayerDoc>) -> List<LayerDoc>) -> Unit, onEditEnd: () -> Unit,
) {
    val anim = layer.transform[prop]
    val t0 = minOf(layer.startUs, anim.keys.firstOrNull()?.timeUs ?: layer.startUs)
    val t1 = maxOf(layer.endUs, anim.keys.lastOrNull()?.timeUs ?: layer.endUs).coerceAtLeast(t0 + 1)
    val samples = remember(anim, t0, t1) { List(SAMPLES + 1) { i -> anim.valueAt(t0 + (t1 - t0) * i / SAMPLES) } }
    val all = samples + anim.keys.map { it.value }
    val (v0, v1) = GraphScale.fitRange(all.min(), all.max())

    val latestAnim by rememberUpdatedState(anim)
    val latestWin by rememberUpdatedState(Win(t0, t1, v0, v1))
    val cbSeek by rememberUpdatedState(onSeek)
    val cbStart by rememberUpdatedState(onEditStart)
    val cbEdit by rememberUpdatedState(onEdit)
    val cbEnd by rememberUpdatedState(onEditEnd)
    val cbSnap by rememberUpdatedState(snap)
    val latestGap by rememberUpdatedState(minGapUs)

    val curve = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    val label = MaterialTheme.colorScheme.onSurfaceVariant

    fun nearestKey(a: com.vexmotion.animation.AnimatedFloat, sc: GraphScale, off: Offset, radius: Float): Int {
        var best = -1
        var bestD = radius
        a.keys.forEachIndexed { i, k ->
            val d = hypot(sc.x(k.timeUs) - off.x, sc.y(k.value) - off.y)
            if (d <= bestD) { best = i; bestD = d }
        }
        return best
    }

    Box(
        Modifier.fillMaxWidth().padding(top = 4.dp).height(190.dp)
            .clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Canvas(
            Modifier.matchParentSize()
                .pointerInput(layer.id, prop) {
                    detectTapGestures { off ->
                        val w = latestWin
                        val sc = GraphScale(w.t0, w.t1, w.v0, w.v1, size.width.toFloat(), size.height.toFloat())
                        val i = nearestKey(latestAnim, sc, off, 28.dp.toPx())
                        cbSeek(if (i >= 0) latestAnim.keys[i].timeUs else cbSnap(sc.timeAt(off.x)).coerceAtLeast(0))
                    }
                }
                .pointerInput(layer.id, prop) {
                    var idx = -1
                    var frozen: GraphScale? = null // skala dibekukan selama drag agar titik tidak "lari"
                    detectDragGestures(
                        onDragStart = { off ->
                            val w = latestWin
                            val sc = GraphScale(w.t0, w.t1, w.v0, w.v1, size.width.toFloat(), size.height.toFloat())
                            frozen = sc
                            idx = nearestKey(latestAnim, sc, off, 28.dp.toPx())
                            if (idx >= 0) cbStart() else cbSeek(cbSnap(sc.timeAt(off.x)).coerceAtLeast(0))
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            val sc = frozen ?: return@detectDragGestures
                            val p = change.position
                            val t = cbSnap(sc.timeAt(p.x))
                            if (idx >= 0) {
                                val i = idx
                                val v = sc.valueAt(p.y)
                                cbEdit { list -> TransformOps.moveKey(list, layer.id, prop, i, t, v, latestGap) }
                            } else cbSeek(t.coerceAtLeast(0))
                        },
                        onDragEnd = { if (idx >= 0) cbEnd(); idx = -1 },
                        onDragCancel = { if (idx >= 0) cbEnd(); idx = -1 },
                    )
                },
        ) {
            val sc = GraphScale(t0, t1, v0, v1, size.width, size.height)
            for (i in 0..4) drawLine(grid, Offset(0f, size.height * i / 4f), Offset(size.width, size.height * i / 4f), 1f)
            var s = (t0 + 999_999L) / 1_000_000L * 1_000_000L
            while (s <= t1) {
                drawLine(grid, Offset(sc.x(s), 0f), Offset(sc.x(s), size.height), 1f)
                s += 1_000_000L
            }
            val path = Path()
            samples.forEachIndexed { i, v ->
                val x = sc.x(t0 + (t1 - t0) * i / SAMPLES)
                if (i == 0) path.moveTo(x, sc.y(v)) else path.lineTo(x, sc.y(v))
            }
            drawPath(path, curve, style = Stroke(2.dp.toPx()))
            if (timeUs in t0..t1) drawLine(curve, Offset(sc.x(timeUs), 0f), Offset(sc.x(timeUs), size.height), 1.5.dp.toPx())
            for (k in anim.keys) {
                val at = abs(k.timeUs - timeUs) <= tolUs
                diamond(Offset(sc.x(k.timeUs), sc.y(k.value)), 7.dp.toPx(), if (at) curve else Color.White, filled = true)
            }
        }
        Text(String.format(Locale.US, "%.1f", v1), Modifier.align(Alignment.TopStart).padding(4.dp), fontSize = 10.sp, color = label)
        Text(String.format(Locale.US, "%.1f", v0), Modifier.align(Alignment.BottomStart).padding(4.dp), fontSize = 10.sp, color = label)
    }
}

private fun DrawScope.diamond(c: Offset, r: Float, color: Color, filled: Boolean) {
    val p = Path().apply {
        moveTo(c.x, c.y - r); lineTo(c.x + r, c.y); lineTo(c.x, c.y + r); lineTo(c.x - r, c.y); close()
    }
    if (filled) drawPath(p, color) else drawPath(p, color, style = Stroke(1.5f))
}

// ---------------------------------------------------------------------------------------------
// Editor kurva segmen
// ---------------------------------------------------------------------------------------------
@Composable
private fun EasingEditor(
    layer: LayerDoc, prop: Prop, interp: Interp, points: FloatArray?, keyTimeUs: Long, tolUs: Long,
    onEditStart: () -> Unit, onEdit: ((List<LayerDoc>) -> List<LayerDoc>) -> Unit, onEditEnd: () -> Unit,
    onSetInterp: (Prop, Interp) -> Unit, onSetBezier: (Prop, Float, Float, Float, Float) -> Unit,
) {
    fun near(a: Float, b: Float) = abs(a - b) < 0.005f
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(selected = interp == Interp.HOLD, onClick = { onSetInterp(prop, Interp.HOLD) }, label = { Text("Hold") }, colors = chipColors())
        for (pr in EasePresets.all) {
            val sel = interp != Interp.HOLD && points != null &&
                near(points[0], pr.x1) && near(points[1], pr.y1) && near(points[2], pr.x2) && near(points[3], pr.y2)
            FilterChip(selected = sel, onClick = { onSetBezier(prop, pr.x1, pr.y1, pr.x2, pr.y2) }, label = { Text(pr.name) }, colors = chipColors())
        }
    }
    if (points == null) {
        Hint("Hold: nilai tetap sama sampai keyframe berikutnya, lalu melompat.")
        return
    }
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        BezierPad(
            points,
            onStart = onEditStart,
            onChange = { a, b, c, d ->
                onEdit { list -> TransformOps.setBezier(list, layer.id, prop, keyTimeUs, tolUs, a, b, c, d) }
            },
            onEnd = onEditEnd,
        )
        Column {
            Text("cubic-bezier", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(String.format(Locale.US, "%.2f, %.2f,\n%.2f, %.2f", points[0], points[1], points[2], points[3]),
                style = MaterialTheme.typography.bodyMedium)
            Text("Seret dua titik kontrol. Titik di atas 1 atau di bawah 0 membuat overshoot.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

@Composable
private fun BezierPad(pts: FloatArray, onStart: () -> Unit, onChange: (Float, Float, Float, Float) -> Unit, onEnd: () -> Unit) {
    val latest by rememberUpdatedState(pts)
    val cbStart by rememberUpdatedState(onStart)
    val cbChange by rememberUpdatedState(onChange)
    val cbEnd by rememberUpdatedState(onEnd)
    val primary = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    val bg = MaterialTheme.colorScheme.surfaceVariant

    Canvas(
        Modifier.size(200.dp).clip(RoundedCornerShape(8.dp)).background(bg).pointerInput(Unit) {
            val pad = 24.dp.toPx()
            fun px(x: Float) = pad + x * (size.width - 2 * pad)
            fun py(y: Float) = pad + (Y_HI - y) / (Y_HI - Y_LO) * (size.height - 2 * pad)
            var which = -1
            detectDragGestures(
                onDragStart = { off ->
                    val p = latest
                    val d0 = hypot(px(p[0]) - off.x, py(p[1]) - off.y)
                    val d1 = hypot(px(p[2]) - off.x, py(p[3]) - off.y)
                    which = if (minOf(d0, d1) <= 56.dp.toPx()) (if (d0 <= d1) 0 else 1) else -1
                    if (which >= 0) cbStart()
                },
                onDrag = { change, _ ->
                    if (which >= 0) {
                        change.consume()
                        val x = ((change.position.x - pad) / (size.width - 2 * pad)).coerceIn(0f, 1f)
                        val y = (Y_HI - (change.position.y - pad) / (size.height - 2 * pad) * (Y_HI - Y_LO)).coerceIn(Y_LO, Y_HI)
                        val p = latest
                        if (which == 0) cbChange(x, y, p[2], p[3]) else cbChange(p[0], p[1], x, y)
                    }
                },
                onDragEnd = { if (which >= 0) cbEnd(); which = -1 },
                onDragCancel = { if (which >= 0) cbEnd(); which = -1 },
            )
        },
    ) {
        val pad = 24.dp.toPx()
        fun px(x: Float) = pad + x * (size.width - 2 * pad)
        fun py(y: Float) = pad + (Y_HI - y) / (Y_HI - Y_LO) * (size.height - 2 * pad)
        // kotak satuan 0..1 dan diagonal linear
        drawRect(grid, Offset(px(0f), py(1f)), androidx.compose.ui.geometry.Size(px(1f) - px(0f), py(0f) - py(1f)), style = Stroke(1f))
        drawLine(grid, Offset(px(0f), py(0f)), Offset(px(1f), py(1f)), 1f)
        // garis pegangan
        drawLine(Color.White.copy(alpha = 0.6f), Offset(px(0f), py(0f)), Offset(px(pts[0]), py(pts[1])), 1.5.dp.toPx())
        drawLine(Color.White.copy(alpha = 0.6f), Offset(px(1f), py(1f)), Offset(px(pts[2]), py(pts[3])), 1.5.dp.toPx())
        // kurva
        val path = Path()
        for (i in 0..48) {
            val (x, y) = CubicBezier.point(i / 48f, pts[0], pts[1], pts[2], pts[3])
            if (i == 0) path.moveTo(px(x), py(y)) else path.lineTo(px(x), py(y))
        }
        drawPath(path, primary, style = Stroke(2.5.dp.toPx()))
        // titik kontrol
        drawCircle(Color.White, 8.dp.toPx(), Offset(px(pts[0]), py(pts[1])))
        drawCircle(Color.White, 8.dp.toPx(), Offset(px(pts[2]), py(pts[3])))
        drawCircle(primary, 4.dp.toPx(), Offset(px(pts[0]), py(pts[1])))
        drawCircle(primary, 4.dp.toPx(), Offset(px(pts[2]), py(pts[3])))
    }
}
