package com.vexmotion.editor

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.vexmotion.project.LayerDoc
import com.vexmotion.timeline.MaskOps
import com.vexmotion.vector.MaskDoc
import com.vexmotion.vector.MaskMode
import com.vexmotion.vector.PathOps
import com.vexmotion.vector.ShapeDoc
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt

private const val FEATHER_SLIDER_MAX = 200f
private const val EXPANSION_SLIDER = 100f

/**
 * Panel mask untuk layer terpilih (media, bentuk, atau teks): tambah mask persegi/elips/path, pilih mask, mode (Tambah,
 * Kurangi, Irisan), balik area, feather, opasitas, perluasan, urutan, serta pen tool untuk menyunting titik mask.
 * Perubahan sekali jadi lewat [onApply]; slider memakai pola gestur (onEditStart/onEdit/onEditEnd) agar satu geseran =
 * satu langkah urungkan.
 */
@Composable
fun MaskPanel(
    layer: LayerDoc?,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    penMode: PenMode,
    onPenMode: (PenMode) -> Unit,
    selectedNode: Int,
    onAddMask: (String) -> Unit,
    onEditStart: () -> Unit,
    onEdit: ((List<LayerDoc>) -> List<LayerDoc>) -> Unit,
    onEditEnd: () -> Unit,
    onApply: ((List<LayerDoc>) -> List<LayerDoc>) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text("Mask", style = MaterialTheme.typography.titleSmall)
        if (layer == null) {
            Text("Pilih layer untuk menambahkan mask. Mask menyembunyikan sebagian layer.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            return
        }
        val lid = layer.id
        val masks = layer.masks
        val canAdd = MaskOps.canAdd(layer)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            TextButton(enabled = canAdd, onClick = { onAddMask(ShapeDoc.KIND_RECT) }) { Text("Persegi") }
            TextButton(enabled = canAdd, onClick = { onAddMask(ShapeDoc.KIND_ELLIPSE) }) { Text("Elips") }
            TextButton(enabled = canAdd, onClick = { onAddMask(ShapeDoc.KIND_PATH) }) { Text("Path (pen)") }
        }
        if (masks.isEmpty()) {
            Text("Tambahkan mask untuk menampilkan hanya sebagian layer, atau menyembunyikan sebagian darinya.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            return
        }
        val idx = selectedIndex.coerceIn(0, masks.lastIndex)
        val m = masks[idx]
        val mid = m.id

        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            masks.forEachIndexed { i, mk ->
                FilterChip(selected = i == idx, onClick = { onSelect(i) }, label = { Text(if (mk.isActive) mk.name else mk.name + " (mati)") })
            }
        }

        // ---- mode dan opsi ----
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(MaskMode.ADD to "Tambah", MaskMode.SUBTRACT to "Kurangi", MaskMode.INTERSECT to "Irisan").forEach { (mode, label) ->
                FilterChip(selected = m.mode == mode, onClick = { onApply { ls -> MaskOps.setMode(ls, lid, mid, mode) } }, label = { Text(label) })
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Mask aktif", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Switch(checked = m.enabled, onCheckedChange = { on -> onApply { ls -> MaskOps.setEnabled(ls, lid, mid, on) } })
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Balik area", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Switch(checked = m.inverted, onCheckedChange = { on -> onApply { ls -> MaskOps.setInverted(ls, lid, mid, on) } })
        }
        GestureSlider("Feather (tepi lembut)", if (m.feather > 0f) String.format(Locale.US, "%.0f px", m.feather) else "tegas",
            m.feather, 0f..FEATHER_SLIDER_MAX, onEditStart, onEditEnd) { v -> onEdit { ls -> MaskOps.setFeather(ls, lid, mid, v.roundToInt().toFloat()) } }
        GestureSlider("Opasitas mask", "${(m.opacity * 100f).roundToInt()}%",
            m.opacity, 0f..1f, onEditStart, onEditEnd) { v -> onEdit { ls -> MaskOps.setOpacity(ls, lid, mid, v) } }
        GestureSlider("Perluasan", String.format(Locale.US, "%+.0f px", m.expansion),
            m.expansion, -EXPANSION_SLIDER..EXPANSION_SLIDER, onEditStart, onEditEnd) { v -> onEdit { ls -> MaskOps.setExpansion(ls, lid, mid, v.roundToInt().toFloat()) } }

        // ---- pen tool untuk mask ----
        val nodes = m.path.nodes
        val sel = selectedNode.takeIf { it in nodes.indices }
        Text("Pen tool mask", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            @Composable fun modeButton(label: String, mode: PenMode) {
                if (penMode == mode) Button(onClick = { onPenMode(PenMode.OFF) }) { Text(label) }
                else OutlinedButton(onClick = { onPenMode(mode) }) { Text(label) }
            }
            modeButton("Gambar titik", PenMode.DRAW)
            modeButton("Sunting titik", PenMode.EDIT)
        }
        when (penMode) {
            PenMode.DRAW -> Text(
                if (m.path.closed) "Path sudah tertutup. Pindah ke Sunting titik untuk mengubahnya."
                else "Ketuk untuk titik sudut. Seret dari titik baru untuk kurva halus. Ketuk titik pertama untuk menutup path (minimal 3 titik agar mask berlaku).",
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
            )
            PenMode.EDIT -> Text("Seret titik atau pegangannya. Ketuk garis untuk menyisipkan titik. Ketuk titik untuk memilihnya.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            PenMode.OFF -> if (!m.isActive && m.enabled) Text("Mask ini belum berlaku: gambar minimal 3 titik.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        if (penMode != PenMode.OFF) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                TextButton(enabled = sel != null, onClick = { sel?.let { i -> onApply { ls -> MaskOps.editPath(ls, lid, mid) { PathOps.deleteNode(it, i) } } } }) { Text("Hapus titik") }
                TextButton(enabled = sel != null, onClick = {
                    sel?.let { i -> onApply { ls -> MaskOps.editPath(ls, lid, mid) { PathOps.setSmooth(it, i, !it.nodes[i].smooth) } } }
                }) { Text(if (sel != null && nodes[sel].smooth) "Jadikan sudut" else "Jadikan halus") }
                TextButton(enabled = !m.path.closed && nodes.size >= 3, onClick = { onApply { ls -> MaskOps.closePath(ls, lid, mid) } }) { Text("Tutup path") }
            }
        }

        // ---- urutan dan hapus ----
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 4.dp)) {
            TextButton(enabled = idx > 0, onClick = { onApply { ls -> MaskOps.move(ls, lid, mid, -1) }; onSelect(idx - 1) }) { Text("Naik") }
            TextButton(enabled = idx < masks.lastIndex, onClick = { onApply { ls -> MaskOps.move(ls, lid, mid, +1) }; onSelect(idx + 1) }) { Text("Turun") }
            TextButton(enabled = canAdd, onClick = {
                onApply { ls -> MaskOps.duplicate(ls, lid, mid, UUID.randomUUID().toString()) }
                onSelect(idx + 1)
            }) { Text("Duplikat") }
            TextButton(onClick = { onApply { ls -> MaskOps.remove(ls, lid, mid) }; onSelect((idx - 1).coerceAtLeast(0)) }) { Text("Hapus mask") }
        }
        Text("Mask diproses berurutan dari atas ke bawah. Mask pertama yang bukan Tambah membuat layer terlihat penuh lebih dulu.",
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    }
}
