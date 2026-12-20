package com.vexmotion.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.vexmotion.animation.LayerSpace
import com.vexmotion.animation.TransformValues
import com.vexmotion.project.LayerDoc
import com.vexmotion.vector.PathOps
import com.vexmotion.vector.VectorPath

enum class PenMode { OFF, DRAW, EDIT }

/** Pemetaan antara ruang lokal layer (bentuk, teks, atau media) dan piksel pada overlay preview, mengikuti transform layer di waktu playhead. */
private class PenSpace(val v: TransformValues, val w: Float, val h: Float, canvasW: Int) {
    private val k = w / canvasW
    fun toView(lx: Float, ly: Float): Offset {
        val c = LayerSpace.toCanvas(v, lx, ly)
        return Offset(w / 2f + c.first * k, h / 2f + c.second * k)
    }
    fun toLocal(o: Offset): Offset {
        val l = LayerSpace.toLocal(v, (o.x - w / 2f) / k, (o.y - h / 2f) / k)
        return Offset(l.first, l.second)
    }
}

private sealed interface PenTarget {
    data object None : PenTarget
    data object CloseFirst : PenTarget
    data class Node(val i: Int) : PenTarget
    data class Handle(val i: Int, val out: Boolean) : PenTarget
}

/**
 * Pen tool di atas preview untuk satu path milik layer terpilih: path bentuk (layer bentuk) atau path sebuah mask.
 * [path] = path yang disunting; [editPath] menerapkan perubahan path pada daftar layer (idempoten terhadap daftar dasar
 * gestur) dan [closeOp] menutup path; pemanggil memilih sasarannya (ShapeOps atau MaskOps).

 * - Gambar: ketuk = titik sudut; seret dari titik baru = tarik pegangan (kurva halus); ketuk titik pertama = tutup path.
 * - Sunting: seret titik atau pegangan titik terpilih; ketuk titik = pilih; ketuk garis = sisipkan titik; ketuk kosong = batal pilih.
 * Satu gestur seret = satu langkah urungkan; ketukan = satu langkah juga.
 */
@Composable
fun PenOverlay(
    layer: LayerDoc,
    path: VectorPath,
    editPath: (List<LayerDoc>, (VectorPath) -> VectorPath) -> List<LayerDoc>,
    closeOp: (List<LayerDoc>) -> List<LayerDoc>,
    mode: PenMode,
    selected: Int,
    snapTimeUs: Long,
    canvasW: Int,
    onSelect: (Int) -> Unit,
    onMode: (PenMode) -> Unit,
    onEditStart: () -> Unit,
    onEdit: ((List<LayerDoc>) -> List<LayerDoc>) -> Unit,
    onEditEnd: () -> Unit,
    onApply: ((List<LayerDoc>) -> List<LayerDoc>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = MaterialTheme.colorScheme.primary
    val latestLayer by rememberUpdatedState(layer)
    val latestPath by rememberUpdatedState(path)
    val cbPath by rememberUpdatedState(editPath)
    val cbClose by rememberUpdatedState(closeOp)
    val latestMode by rememberUpdatedState(mode)
    val latestSel by rememberUpdatedState(selected)
    val latestSnap by rememberUpdatedState(snapTimeUs)
    val cbSelect by rememberUpdatedState(onSelect)
    val cbMode by rememberUpdatedState(onMode)
    val cbStart by rememberUpdatedState(onEditStart)
    val cbEdit by rememberUpdatedState(onEdit)
    val cbEnd by rememberUpdatedState(onEditEnd)
    val cbApply by rememberUpdatedState(onApply)

    Canvas(
        modifier.fillMaxSize().pointerInput(layer.id, canvasW) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val l = latestLayer
                val path0 = latestPath
                val space = PenSpace(l.transform.at(latestSnap), size.width.toFloat(), size.height.toFloat(), canvasW)
                val slop = viewConfiguration.touchSlop
                val hitR = 22.dp.toPx()
                val start = down.position
                val nodes = path0.nodes
                val drawing = latestMode == PenMode.DRAW
                fun viewOf(i: Int) = space.toView(nodes[i].x, nodes[i].y)

                // ---- tentukan sasaran gestur pada saat jari turun ----
                var target: PenTarget = PenTarget.None
                if (drawing) {
                    if (!path0.closed && nodes.size >= 3 && (viewOf(0) - start).getDistance() <= hitR) target = PenTarget.CloseFirst
                } else {
                    val sel = latestSel
                    var best = hitR
                    if (sel in nodes.indices) {
                        val n = nodes[sel]
                        if (n.hasOut) space.toView(n.outX, n.outY).let { p -> (p - start).getDistance().let { d -> if (d <= best) { best = d; target = PenTarget.Handle(sel, true) } } }
                        if (n.hasIn) space.toView(n.inX, n.inY).let { p -> (p - start).getDistance().let { d -> if (d <= best) { best = d; target = PenTarget.Handle(sel, false) } } }
                    }
                    for (i in nodes.indices) {
                        val d = (viewOf(i) - start).getDistance()
                        if (d <= best) { best = d; target = PenTarget.Node(i) }
                    }
                }

                var dragging = false
                var grab = Offset.Zero            // selisih titik dengan jari, supaya titik tidak melompat saat mulai diseret
                var anchor = Offset.Zero          // titik awal pen (ruang lokal)
                var countAtStart = nodes.size

                fun beginDrag() {
                    when (val t = target) {
                        is PenTarget.Node -> {
                            dragging = true; cbSelect(t.i); cbStart()
                            val f = space.toLocal(start)
                            grab = Offset(nodes[t.i].x - f.x, nodes[t.i].y - f.y)
                        }
                        is PenTarget.Handle -> { dragging = true; cbStart() }
                        PenTarget.None -> if (drawing && !path0.closed) {
                            dragging = true
                            anchor = space.toLocal(start)
                            countAtStart = nodes.size
                            cbStart()
                            cbEdit { ls -> cbPath(ls) { PathOps.addPulled(it, anchor.x, anchor.y, anchor.x, anchor.y) } }
                        }
                        PenTarget.CloseFirst -> Unit
                    }
                }

                fun moveDrag(pos: Offset) {
                    val p = space.toLocal(pos)
                    when (val t = target) {
                        is PenTarget.Node -> cbEdit { ls -> cbPath(ls) { PathOps.moveNode(it, t.i, p.x + grab.x, p.y + grab.y) } }
                        is PenTarget.Handle -> cbEdit { ls -> cbPath(ls) { PathOps.moveHandle(it, t.i, t.out, p.x, p.y) } }
                        PenTarget.None -> cbEdit { ls -> cbPath(ls) { PathOps.addPulled(it, anchor.x, anchor.y, p.x, p.y) } }
                        PenTarget.CloseFirst -> Unit
                    }
                }

                fun endDrag() {
                    cbEnd()
                    if (target == PenTarget.None && drawing) cbSelect(countAtStart) // titik yang baru dibuat jadi terpilih
                }

                fun tap() {
                    val p = space.toLocal(start)
                    when (val t = target) {
                        PenTarget.CloseFirst -> { cbApply { ls -> cbClose(ls) }; cbMode(PenMode.EDIT) }
                        is PenTarget.Node -> cbSelect(t.i)
                        is PenTarget.Handle -> cbSelect(t.i)
                        PenTarget.None -> if (drawing) {
                            if (!path0.closed) {
                                cbApply { ls -> cbPath(ls) { PathOps.addCorner(it, p.x, p.y) } }
                                cbSelect(nodes.size)
                            }
                        } else {
                            // ketuk di garis: sisipkan titik tanpa mengubah bentuk. Pencarian dilakukan di ruang layar (px).
                            val pts = PathOps.samples(path0, 16)
                            var bestD = hitR
                            var bestIdx = -1
                            pts.forEachIndexed { k, s -> val d = (space.toView(s.x, s.y) - start).getDistance(); if (d < bestD) { bestD = d; bestIdx = k } }
                            if (bestIdx >= 0) {
                                val s = pts[bestIdx]
                                cbApply { ls -> cbPath(ls) { PathOps.insertOnSegment(it, s.seg, s.t) } }
                                cbSelect(s.seg + 1)
                            } else cbSelect(-1)
                        }
                    }
                }

                // ---- ikuti jari sampai lepas ----
                while (true) {
                    val ev = awaitPointerEvent()
                    val ch = ev.changes.firstOrNull { it.id == down.id }
                    if (ch == null) { if (dragging) endDrag(); break } // gestur dibatalkan sistem
                    if (!ch.pressed) {
                        if (dragging) endDrag() else tap()
                        ch.consume()
                        break
                    }
                    if (!dragging && (ch.position - start).getDistance() > slop) beginDrag()
                    if (dragging) { moveDrag(ch.position); ch.consume() }
                }
            }
        },
    ) {
        val space = PenSpace(layer.transform.at(snapTimeUs), size.width, size.height, canvasW)
        val nodes = path.nodes
        val line = accent.copy(alpha = 0.9f)

        // garis bantu path (selalu terlihat, juga saat path belum punya isi atau garis tepi)
        if (path.segmentCount > 0) {
            val p = Path()
            PathOps.samples(path, 20).forEachIndexed { i, s ->
                val o = space.toView(s.x, s.y)
                // awal tiap segmen = sambungan: gambar sebagai garis menyambung
                if (i == 0) p.moveTo(o.x, o.y) else p.lineTo(o.x, o.y)
            }
            drawPath(p, line, style = Stroke(1.5.dp.toPx()))
        }

        // pegangan titik terpilih
        val sel = selected.takeIf { it in nodes.indices }
        if (sel != null && mode == PenMode.EDIT) {
            val n = nodes[sel]
            val c = space.toView(n.x, n.y)
            for ((has, hx, hy) in listOf(Triple(n.hasIn, n.inX, n.inY), Triple(n.hasOut, n.outX, n.outY))) {
                if (!has) continue
                val o = space.toView(hx, hy)
                drawLine(line, c, o, strokeWidth = 1.dp.toPx())
                drawCircle(Color.White, 5.dp.toPx(), o)
                drawCircle(accent, 5.dp.toPx(), o, style = Stroke(1.5.dp.toPx()))
            }
        }

        // titik jangkar
        val half = 5.dp.toPx()
        nodes.forEachIndexed { i, n ->
            val o = space.toView(n.x, n.y)
            val isSel = i == sel
            val canClose = mode == PenMode.DRAW && i == 0 && !path.closed && nodes.size >= 3
            if (canClose) drawCircle(accent, 11.dp.toPx(), o, style = Stroke(2.dp.toPx()))
            val topLeft = Offset(o.x - half, o.y - half)
            drawRect(if (isSel) accent else Color.White, topLeft, Size(half * 2, half * 2))
            drawRect(accent, topLeft, Size(half * 2, half * 2), style = Stroke(1.5.dp.toPx()))
        }
    }
}
