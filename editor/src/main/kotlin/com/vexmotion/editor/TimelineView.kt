package com.vexmotion.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vexmotion.core.FrameRate
import com.vexmotion.core.TimeUs
import com.vexmotion.project.LayerDoc
import com.vexmotion.timeline.Snapping
import com.vexmotion.timeline.TimelineOps
import kotlin.math.roundToInt

private val BarColors = listOf(0xFFE5645F, 0xFFF2A65A, 0xFFE9C46A, 0xFF5FBFA8, 0xFF5B9BD5, 0xFF9B7EDE).map { Color(it) }
private val RULER_H = 28.dp
private val ROW_H = 44.dp
private val HANDLE_W = 14.dp

/**
 * Timeline multi-layer. Geser badan layer = pindah, tepi kiri/kanan = trim, ketuk = pilih,
 * ketuk atau geser di penggaris = pindahkan playhead. Gerak horizontal di area kosong = menggulir.
 */
@Composable
fun TimelineView(
    layers: List<LayerDoc>,
    selectedId: String?,
    positionUs: Long,
    durationUs: Long,
    playing: Boolean,
    fps: FrameRate,
    snapOn: Boolean,
    dpPerSec: Float,
    mediaDurationOf: (String) -> Long,
    onSeek: (Long) -> Unit,
    onSelect: (String?) -> Unit,
    onDragStart: () -> Unit,
    onDragMove: ((List<LayerDoc>) -> List<LayerDoc>) -> Unit,
    onDragEnd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val pxPerSec = dpPerSec * density.density
    fun usToPx(us: Long) = us / 1_000_000f * pxPerSec
    fun pxToUs(px: Float) = (px / pxPerSec * 1_000_000f).toLong()
    fun frameSnap(us: Long) = fps.snap(TimeUs(us.coerceAtLeast(0))).us
    val snapThresholdUs = pxToUs(12f * density.density)

    val latestLayers by rememberUpdatedState(layers)
    val latestPos by rememberUpdatedState(positionUs)
    val latestDur by rememberUpdatedState(durationUs)
    val cbSeek by rememberUpdatedState(onSeek)
    val cbSelect by rememberUpdatedState(onSelect)
    val cbDragStart by rememberUpdatedState(onDragStart)
    val cbDragMove by rememberUpdatedState(onDragMove)
    val cbDragEnd by rememberUpdatedState(onDragEnd)
    val cbMediaDur by rememberUpdatedState(mediaDurationOf)

    val scroll = rememberScrollState()
    var viewportPx by remember { mutableIntStateOf(0) }
    val contentPx = maxOf(usToPx(durationUs + 10_000_000L), viewportPx.toFloat())
    val contentDp = with(density) { contentPx.toDp() }

    LaunchedEffect(positionUs, playing) {
        if (playing) {
            val x = usToPx(positionUs).toInt()
            if (x < scroll.value || x > scroll.value + viewportPx - 48) scroll.scrollTo((x - viewportPx / 4).coerceAtLeast(0))
        }
    }

    fun seekAt(xPx: Float) = cbSeek(frameSnap(pxToUs(xPx)).coerceIn(0L, maxOf(0L, latestDur)))

    Box(modifier.fillMaxWidth().onSizeChanged { viewportPx = it.width }.horizontalScroll(scroll)) {
        Box(Modifier.width(contentDp)) {
            Column {
                // ---- penggaris ----
                val stepSec = listOf(1, 2, 5, 10, 15, 30, 60, 120, 300).firstOrNull { it * pxPerSec >= 72f } ?: 300
                val ticks = (contentPx / (stepSec * pxPerSec)).toInt() + 1
                val tickColor = MaterialTheme.colorScheme.outline
                Box(
                    Modifier.fillMaxWidth().height(RULER_H)
                        .pointerInput(pxPerSec, fps) { detectTapGestures { off -> seekAt(off.x) } }
                        .pointerInput(pxPerSec, fps) {
                            detectDragGestures(onDragStart = { off -> seekAt(off.x) }) { change, _ ->
                                change.consume()
                                seekAt(change.position.x)
                            }
                        },
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        for (i in 0 until ticks) {
                            val x = i * stepSec * pxPerSec
                            drawLine(tickColor, Offset(x, 14f), Offset(x, size.height), 1f)
                        }
                    }
                    for (i in 0 until ticks) {
                        val secs = i * stepSec
                        val s = secs % 60
                        Text(
                            "${secs / 60}:${if (s < 10) "0" else ""}$s",
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.offset { IntOffset((i * stepSec * pxPerSec).roundToInt() + 4, 2) },
                        )
                    }
                }

                // ---- baris layer (layer paling depan di paling atas) ----
                if (layers.isEmpty()) {
                    Box(Modifier.fillMaxWidth().height(ROW_H * 2), contentAlignment = Alignment.CenterStart) {
                        Text("Ketuk media di bawah untuk menambah layer", Modifier.padding(start = 16.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                for (layer in layers.asReversed()) {
                    val color = BarColors[layers.indexOf(layer) % BarColors.size]
                    val selected = layer.id == selectedId
                    val barDp = with(density) { maxOf(usToPx(layer.durationUs), 28f).toDp() }
                    Box(Modifier.fillMaxWidth().height(ROW_H)) {
                        Box(
                            Modifier
                                .offset { IntOffset(usToPx(layer.startUs).roundToInt(), 0) }
                                .width(barDp).fillMaxHeight().padding(vertical = 3.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(color)
                                .then(if (selected) Modifier.border(2.dp, Color.White, RoundedCornerShape(6.dp)) else Modifier),
                        ) {
                            // badan: ketuk = pilih, geser = pindah
                            Box(
                                Modifier.matchParentSize()
                                    .pointerInput(layer.id) { detectTapGestures { cbSelect(layer.id) } }
                                    .pointerInput(layer.id, pxPerSec, snapOn, fps) {
                                        var base: LayerDoc? = null
                                        var acc = 0f
                                        detectDragGestures(
                                            onDragStart = {
                                                cbSelect(layer.id); cbDragStart()
                                                base = latestLayers.firstOrNull { it.id == layer.id }; acc = 0f
                                            },
                                            onDrag = { change, amount ->
                                                change.consume()
                                                val b = base
                                                if (b != null) {
                                                    acc += amount.x
                                                    var s = frameSnap(b.startUs + pxToUs(acc))
                                                    if (snapOn) s = Snapping.snapMove(s, b.durationUs, Snapping.candidates(latestLayers, b.id, latestPos), snapThresholdUs)
                                                    cbDragMove { list -> TimelineOps.move(list, b.id, s) }
                                                }
                                            },
                                            onDragEnd = { cbDragEnd() },
                                            onDragCancel = { cbDragEnd() },
                                        )
                                    },
                            )
                            for (kt in layer.transform.keyTimes()) {
                                if (kt < layer.startUs || kt > layer.endUs) continue
                                Box(
                                    Modifier.align(Alignment.CenterStart)
                                        .offset { IntOffset(usToPx(kt - layer.startUs).roundToInt() - 4.dp.roundToPx(), 0) }
                                        .size(8.dp).rotate(45f).background(Color.White),
                                )
                            }
                            Text(
                                layer.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 12.sp,
                                color = Color(0xFF14141A),
                                modifier = Modifier.align(Alignment.CenterStart).padding(start = HANDLE_W + 4.dp, end = HANDLE_W + 4.dp),
                            )
                            // tepi kiri: trim awal
                            Box(
                                Modifier.align(Alignment.CenterStart).width(HANDLE_W).fillMaxHeight()
                                    .background(Color.Black.copy(alpha = 0.25f))
                                    .pointerInput(layer.id, pxPerSec, snapOn, fps) {
                                        var base: LayerDoc? = null
                                        var acc = 0f
                                        detectDragGestures(
                                            onDragStart = {
                                                cbSelect(layer.id); cbDragStart()
                                                base = latestLayers.firstOrNull { it.id == layer.id }; acc = 0f
                                            },
                                            onDrag = { change, amount ->
                                                change.consume()
                                                val b = base
                                                if (b != null) {
                                                    acc += amount.x
                                                    var s = frameSnap(b.startUs + pxToUs(acc))
                                                    if (snapOn) s = Snapping.snap(s, Snapping.candidates(latestLayers, b.id, latestPos), snapThresholdUs)
                                                    val md = cbMediaDur(b.mediaId)
                                                    cbDragMove { list -> TimelineOps.trimStart(list, b.id, s, md) }
                                                }
                                            },
                                            onDragEnd = { cbDragEnd() },
                                            onDragCancel = { cbDragEnd() },
                                        )
                                    },
                            )
                            // tepi kanan: trim akhir
                            Box(
                                Modifier.align(Alignment.CenterEnd).width(HANDLE_W).fillMaxHeight()
                                    .background(Color.Black.copy(alpha = 0.25f))
                                    .pointerInput(layer.id, pxPerSec, snapOn, fps) {
                                        var base: LayerDoc? = null
                                        var acc = 0f
                                        detectDragGestures(
                                            onDragStart = {
                                                cbSelect(layer.id); cbDragStart()
                                                base = latestLayers.firstOrNull { it.id == layer.id }; acc = 0f
                                            },
                                            onDrag = { change, amount ->
                                                change.consume()
                                                val b = base
                                                if (b != null) {
                                                    acc += amount.x
                                                    var e = frameSnap(b.endUs + pxToUs(acc))
                                                    if (snapOn) e = Snapping.snap(e, Snapping.candidates(latestLayers, b.id, latestPos), snapThresholdUs)
                                                    val md = cbMediaDur(b.mediaId)
                                                    cbDragMove { list -> TimelineOps.trimEnd(list, b.id, e, md) }
                                                }
                                            },
                                            onDragEnd = { cbDragEnd() },
                                            onDragCancel = { cbDragEnd() },
                                        )
                                    },
                            )
                        }
                    }
                }
            }
            // ---- playhead ----
            Box(Modifier.matchParentSize()) {
                Box(
                    Modifier.offset { IntOffset(usToPx(positionUs).roundToInt() - 1, 0) }
                        .width(2.dp).fillMaxHeight().background(MaterialTheme.colorScheme.primary),
                )
            }
        }
    }
}
