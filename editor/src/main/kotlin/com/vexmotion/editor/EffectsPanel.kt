package com.vexmotion.editor

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.clickable
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vexmotion.animation.Interp
import com.vexmotion.effects.EffectDoc
import com.vexmotion.effects.EffectRegistry
import com.vexmotion.effects.ParamDef
import com.vexmotion.project.LayerDoc
import com.vexmotion.timeline.EffectOps
import java.util.Locale

private val INTERP_ORDER = listOf(Interp.HOLD, Interp.LINEAR, Interp.EASE_IN, Interp.EASE_OUT, Interp.EASE_IN_OUT)

/**
 * Panel efek untuk layer terpilih (media, bentuk, atau teks): tambah efek, atur parameter dengan slider (nilai bisa
 * dianimasikan dengan keyframe di playhead), warna, urutan, aktif/mati, reset, dan hapus. Efek diterapkan berurutan dari
 * atas ke bawah, setelah mask dan sebelum transform layer. Slider memakai pola gestur: satu geseran = satu langkah urungkan.
 */
@Composable
fun EffectsPanel(
    layer: LayerDoc?,
    timeUs: Long,
    tolUs: Long,
    onAddEffect: (String) -> Unit,
    onEditStart: () -> Unit,
    onEdit: ((List<LayerDoc>) -> List<LayerDoc>) -> Unit,
    onEditEnd: () -> Unit,
    onApply: ((List<LayerDoc>) -> List<LayerDoc>) -> Unit,
    onJump: (Long) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text("Efek", style = MaterialTheme.typography.titleSmall)
        if (layer == null) {
            Text("Pilih layer untuk menambahkan efek (blur, warna, cahaya, keying, stilisasi).",
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            return
        }
        val canAdd = EffectOps.canAdd(layer)
        // pilih kategori dulu, lalu efeknya: daftar penuh terlalu panjang untuk satu baris
        val categories = EffectRegistry.categories
        var category by rememberSaveable { mutableStateOf(categories.firstOrNull().orEmpty()) }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            categories.forEach { c ->
                FilterChip(selected = c == category, onClick = { category = c }, label = { Text(c) })
            }
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            EffectRegistry.inCategory(category).forEach { def ->
                TextButton(enabled = canAdd, onClick = { onAddEffect(def.id) }) { Text("+ ${def.name}") }
            }
        }
        if (!canAdd) {
            Text("Satu layer maksimal ${EffectDoc.MAX_EFFECTS} efek.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        if (layer.effects.isEmpty()) {
            Text("Efek diterapkan dari atas ke bawah, setelah mask dan sebelum transform layer.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            return
        }
        layer.effects.forEachIndexed { i, fx ->
            EffectCard(layer.id, fx, i, layer.effects.size, timeUs, tolUs, onEditStart, onEdit, onEditEnd, onApply, onJump)
        }
    }
}

@Composable
private fun EffectCard(
    layerId: String, fx: EffectDoc, index: Int, count: Int, timeUs: Long, tolUs: Long,
    onEditStart: () -> Unit, onEdit: ((List<LayerDoc>) -> List<LayerDoc>) -> Unit, onEditEnd: () -> Unit,
    onApply: ((List<LayerDoc>) -> List<LayerDoc>) -> Unit, onJump: (Long) -> Unit,
) {
    val def = EffectRegistry.get(fx.type)
    val fid = fx.id
    Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(def?.name ?: "Efek tidak dikenal (${fx.type})", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            Switch(checked = fx.enabled, onCheckedChange = { on -> onApply { ls -> EffectOps.setEnabled(ls, layerId, fid, on) } })
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            TextButton(enabled = index > 0, onClick = { onApply { ls -> EffectOps.move(ls, layerId, fid, -1) } }) { Text("Naik") }
            TextButton(enabled = index < count - 1, onClick = { onApply { ls -> EffectOps.move(ls, layerId, fid, +1) } }) { Text("Turun") }
            if (def != null) TextButton(onClick = { onApply { ls -> EffectOps.resetAll(ls, layerId, fid) } }) { Text("Reset") }
            TextButton(onClick = { onApply { ls -> EffectOps.remove(ls, layerId, fid) } }) { Text("Hapus") }
        }
        if (def == null) {
            Text("Efek ini berasal dari versi aplikasi yang lebih baru. Ia disimpan apa adanya tetapi tidak diterapkan.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            return
        }
        def.params.forEach { p ->
            ParamRow(layerId, fid, p, fx.param(p), timeUs, tolUs, onEditStart, onEdit, onEditEnd, onApply, onJump)
        }
        def.colors.forEach { c ->
            Text(c.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
            ColorControl(fx.color(c), onEditStart, onEditEnd) { argb -> onEdit { ls -> EffectOps.setColor(ls, layerId, fid, c.id, argb) } }
        }
    }
}

@Composable
private fun ParamRow(
    layerId: String, fxId: String, def: ParamDef, anim: com.vexmotion.animation.AnimatedFloat, timeUs: Long, tolUs: Long,
    onEditStart: () -> Unit, onEdit: ((List<LayerDoc>) -> List<LayerDoc>) -> Unit, onEditEnd: () -> Unit,
    onApply: ((List<LayerDoc>) -> List<LayerDoc>) -> Unit, onJump: (Long) -> Unit,
) {
    val value = def.clamp(anim.valueAt(timeUs))
    val key = anim.keyNear(timeUs, tolUs)
    val prev = anim.prevKeyTime(timeUs, tolUs)
    val next = anim.nextKeyTime(timeUs, tolUs)
    var editing by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(top = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(def.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            if (key != null) {
                TextButton(onClick = {
                    val nextInterp = INTERP_ORDER[(INTERP_ORDER.indexOf(key.interp) + 1) % INTERP_ORDER.size]
                    onApply { ls -> EffectOps.setInterp(ls, layerId, fxId, def.id, timeUs, tolUs, nextInterp) }
                }) { Text(interpLabel(key.interp), fontSize = 12.sp) }
            }
            Tap("‹", prev != null, "Keyframe sebelumnya") { prev?.let(onJump) }
            Diamond(hasKey = key != null, animated = anim.isAnimated) { onApply { ls -> EffectOps.toggleKey(ls, layerId, fxId, def.id, timeUs, tolUs) } }
            Tap("›", next != null, "Keyframe berikutnya") { next?.let(onJump) }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Slider(
                value = value,
                onValueChange = { v ->
                    if (!editing) { onEditStart(); editing = true }
                    onEdit { ls -> EffectOps.setParam(ls, layerId, fxId, def.id, timeUs, v, tolUs) }
                },
                onValueChangeFinished = { if (editing) { onEditEnd(); editing = false } },
                valueRange = def.min..def.max,
                // parameter pilihan: posisi diskret (steps = jumlah titik di antara ujung-ujungnya)
                steps = if (def.isChoice) (def.options.size - 2).coerceAtLeast(0) else 0,
                modifier = Modifier.weight(1f),
                colors = SliderDefaults.colors(thumbColor = MaterialTheme.colorScheme.primary, activeTrackColor = MaterialTheme.colorScheme.primary),
            )
            Text(
                if (def.isChoice) def.optionLabel(value) else String.format(Locale.US, "%.${def.decimals}f", value * def.displayFactor) + def.unit.suffix,
                Modifier.clickable { onApply { ls -> EffectOps.resetParam(ls, layerId, fxId, def.id) } }.padding(8.dp),
                color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}
