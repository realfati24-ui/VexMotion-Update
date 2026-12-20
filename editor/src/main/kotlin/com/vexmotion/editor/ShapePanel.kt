package com.vexmotion.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.vexmotion.project.LayerDoc
import com.vexmotion.timeline.ShapeOps
import com.vexmotion.vector.PathOps
import com.vexmotion.vector.ShapeDoc
import com.vexmotion.vector.StrokeJoin
import java.util.Locale

private val PALETTE: List<Int> = listOf(
    0xFFFFFFFF, 0xFF000000, 0xFFFF4D4D, 0xFFFF9F43, 0xFFFFD93D, 0xFF3DDC84, 0xFF1ABC9C, 0xFF4F8CFF, 0xFF8E6BFF, 0xFFFF6BB5,
).map { it.toInt() }

private val PALETTE_NAMES = listOf("putih", "hitam", "merah", "oranye", "kuning", "hijau", "tosca", "biru", "ungu", "merah muda")

@Composable
internal fun Swatches(selected: Int, onPick: (Int) -> Unit) {
    val accent = MaterialTheme.colorScheme.primary
    val outline = MaterialTheme.colorScheme.outline
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PALETTE.forEachIndexed { i, c ->
            val on = c == selected
            Box(
                Modifier.size(32.dp).clip(CircleShape).background(Color(c))
                    .border(if (on) 3.dp else 1.dp, if (on) accent else outline, CircleShape)
                    .semantics { contentDescription = "Warna ${PALETTE_NAMES[i]}" }
                    .clickable { onPick(c) },
            )
        }
    }
}

/**
 * Panel bentuk vektor: tambah bentuk, pen tool, warna isi, dan garis tepi. Operasi sekali jadi lewat [onApply];
 * slider memakai pola gestur (onEditStart/onEdit/onEditEnd) agar satu geseran = satu langkah urungkan.
 */
@Composable
fun ShapePanel(
    layer: LayerDoc?,
    penMode: PenMode,
    onPenMode: (PenMode) -> Unit,
    selectedNode: Int,
    onAddShape: (String) -> Unit,
    onEditStart: () -> Unit,
    onEdit: ((List<LayerDoc>) -> List<LayerDoc>) -> Unit,
    onEditEnd: () -> Unit,
    onApply: ((List<LayerDoc>) -> List<LayerDoc>) -> Unit,
) {
    val shape = layer?.shape
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text("Bentuk vektor", style = MaterialTheme.typography.titleSmall)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            TextButton(onClick = { onAddShape(ShapeDoc.KIND_RECT) }) { Text("Persegi") }
            TextButton(onClick = { onAddShape(ShapeDoc.KIND_ELLIPSE) }) { Text("Elips") }
            TextButton(onClick = { onAddShape(ShapeDoc.KIND_POLYGON) }) { Text("Poligon") }
            TextButton(onClick = { onAddShape(ShapeDoc.KIND_STAR) }) { Text("Bintang") }
            TextButton(onClick = { onAddShape(ShapeDoc.KIND_PATH) }) { Text("Path (pen)") }
        }
        if (layer == null || shape == null) {
            Text("Tambahkan bentuk, atau pilih layer bentuk untuk mengubah warna dan menyunting titiknya.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            return
        }
        val id = layer.id
        val nodes = shape.path.nodes
        val sel = selectedNode.takeIf { it in nodes.indices }

        // ---- pen tool ----
        Text("Pen tool", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            @Composable fun modeButton(label: String, m: PenMode) {
                if (penMode == m) Button(onClick = { onPenMode(PenMode.OFF) }) { Text(label) }
                else OutlinedButton(onClick = { onPenMode(m) }) { Text(label) }
            }
            modeButton("Gambar titik", PenMode.DRAW)
            modeButton("Sunting titik", PenMode.EDIT)
        }
        when (penMode) {
            PenMode.DRAW -> Text(
                if (shape.path.closed) "Path sudah tertutup. Pindah ke Sunting titik untuk mengubahnya."
                else "Ketuk untuk titik sudut. Seret dari titik baru untuk kurva halus. Ketuk titik pertama untuk menutup path.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
            )
            PenMode.EDIT -> Text(
                "Seret titik atau pegangannya. Ketuk garis untuk menyisipkan titik. Ketuk titik untuk memilihnya.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
            )
            PenMode.OFF -> Unit
        }
        if (penMode != PenMode.OFF) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                TextButton(enabled = sel != null, onClick = { sel?.let { i -> onApply { ls -> ShapeOps.editPath(ls, id) { PathOps.deleteNode(it, i) } } } }) { Text("Hapus titik") }
                TextButton(enabled = sel != null, onClick = {
                    sel?.let { i -> onApply { ls -> ShapeOps.editPath(ls, id) { PathOps.setSmooth(it, i, !it.nodes[i].smooth) } } }
                }) { Text(if (sel != null && nodes[sel].smooth) "Jadikan sudut" else "Jadikan halus") }
                TextButton(enabled = !shape.path.closed && nodes.size >= 3, onClick = { onApply { ls -> ShapeOps.closePath(ls, id) } }) { Text("Tutup path") }
            }
        }

        // ---- isi ----
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Isi", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Switch(checked = shape.fill, onCheckedChange = { on -> onApply { ls -> ShapeOps.setFill(ls, id, on) } })
        }
        if (shape.fill) ColorControl(shape.fillColor, onEditStart, onEditEnd) { c -> onEdit { ls -> ShapeOps.setFill(ls, id, true, c) } }

        // ---- garis tepi ----
        var editing by remember { mutableStateOf(false) }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Garis tepi", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Text(
                if (shape.hasStroke) String.format(Locale.US, "%.0f px", shape.strokeWidth) else "mati",
                color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium,
            )
        }
        Slider(
            value = shape.strokeWidth.coerceIn(0f, STROKE_MAX),
            onValueChange = { v ->
                if (!editing) { onEditStart(); editing = true }
                onEdit { ls -> ShapeOps.setStroke(ls, id, v) }
            },
            onValueChangeFinished = { if (editing) { onEditEnd(); editing = false } },
            valueRange = 0f..STROKE_MAX,
            colors = SliderDefaults.colors(thumbColor = MaterialTheme.colorScheme.primary, activeTrackColor = MaterialTheme.colorScheme.primary),
        )
        if (shape.hasStroke) {
            ColorControl(shape.strokeColor, onEditStart, onEditEnd) { c -> onEdit { ls -> ShapeOps.setStroke(ls, id, shape.strokeWidth, c) } }
            TextButton(onClick = {
                val next = when (shape.join) { StrokeJoin.ROUND -> StrokeJoin.MITER; StrokeJoin.MITER -> StrokeJoin.BEVEL; StrokeJoin.BEVEL -> StrokeJoin.ROUND }
                onApply { ls -> ShapeOps.setStrokeStyle(ls, id, shape.cap, next) }
            }) {
                Text("Sambungan sudut: " + when (shape.join) { StrokeJoin.ROUND -> "bulat"; StrokeJoin.MITER -> "runcing"; StrokeJoin.BEVEL -> "rata" })
            }
        }
    }
}

private const val STROKE_MAX = 80f
