package com.vexmotion.editor

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.background
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vexmotion.animation.Interp
import com.vexmotion.animation.Prop
import com.vexmotion.project.LayerDoc
import com.vexmotion.timeline.TransformOps
import java.util.Locale

private data class PropSpec(
    val prop: Prop, val label: String, val min: Float, val max: Float,
    val factor: Float = 1f, val unit: String = "", val decimals: Int = 0,
)

internal fun interpLabel(i: Interp) = when (i) {
    Interp.HOLD -> "Hold"
    Interp.LINEAR -> "Linear"
    Interp.EASE_IN -> "Ease In"
    Interp.EASE_OUT -> "Ease Out"
    Interp.EASE_IN_OUT -> "Ease In-Out"
    Interp.BEZIER -> "Bezier"
}

private fun format(spec: PropSpec, v: Float): String =
    String.format(Locale.US, if (spec.decimals == 0) "%.0f" else "%.${spec.decimals}f", v * spec.factor) + spec.unit

/** Panel properti layer terpilih: slider per properti, keyframe di playhead, dan jenis interpolasinya. */
@Composable
fun PropertiesPanel(
    layer: LayerDoc?,
    timeUs: Long,
    tolUs: Long,
    canvasW: Int,
    canvasH: Int,
    linkScale: Boolean,
    onLinkScale: (Boolean) -> Unit,
    onEditStart: () -> Unit,
    onEdit: ((List<LayerDoc>) -> List<LayerDoc>) -> Unit,
    onEditEnd: () -> Unit,
    onToggleKey: (Prop) -> Unit,
    onCycleInterp: (Prop) -> Unit,
    onReset: (Prop) -> Unit,
    onSetValue: (Prop, Float) -> Unit,
    onJump: (Long) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text("Properti", style = MaterialTheme.typography.titleSmall)
        if (layer == null) {
            Text("Pilih layer di timeline untuk mengatur posisi, skala, rotasi, dan opasitas. Geser langsung di preview untuk memindahkan layer.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 4.dp))
            return
        }
        Text(layer.name, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        val specs = listOf(
            PropSpec(Prop.POS_X, "Posisi X", -canvasW.toFloat(), canvasW.toFloat(), unit = " px"),
            PropSpec(Prop.POS_Y, "Posisi Y", -canvasH.toFloat(), canvasH.toFloat(), unit = " px"),
            PropSpec(Prop.SCALE_X, "Skala X", 0f, 4f, 100f, "%"),
            PropSpec(Prop.SCALE_Y, "Skala Y", 0f, 4f, 100f, "%"),
            PropSpec(Prop.ROTATION, "Rotasi", -360f, 360f, unit = "°", decimals = 1),
            PropSpec(Prop.OPACITY, "Opasitas", 0f, 1f, 100f, "%"),
            PropSpec(Prop.ANCHOR_X, "Anchor X", -canvasW / 2f, canvasW / 2f, unit = " px"),
            PropSpec(Prop.ANCHOR_Y, "Anchor Y", -canvasH / 2f, canvasH / 2f, unit = " px"),
        )
        for (spec in specs) {
            PropRow(spec, layer, timeUs, tolUs, linkScale, onEditStart, onEdit, onEditEnd, onToggleKey, onCycleInterp, onReset, onSetValue, onJump)
            if (spec.prop == Prop.SCALE_Y) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Kaitkan skala X dan Y", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    Switch(checked = linkScale, onCheckedChange = onLinkScale)
                }
            }
        }
    }
}

@Composable
private fun PropRow(
    spec: PropSpec, layer: LayerDoc, timeUs: Long, tolUs: Long, linkScale: Boolean,
    onEditStart: () -> Unit, onEdit: ((List<LayerDoc>) -> List<LayerDoc>) -> Unit, onEditEnd: () -> Unit,
    onToggleKey: (Prop) -> Unit, onCycleInterp: (Prop) -> Unit, onReset: (Prop) -> Unit,
    onSetValue: (Prop, Float) -> Unit, onJump: (Long) -> Unit,
) {
    val anim = layer.transform[spec.prop]
    val value = anim.valueAt(timeUs)
    val key = anim.keyNear(timeUs, tolUs)
    val prev = anim.prevKeyTime(timeUs, tolUs)
    val next = anim.nextKeyTime(timeUs, tolUs)
    var editing by remember { mutableStateOf(false) }
    var showDialog by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxWidth().padding(top = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(spec.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            if (key != null) {
                TextButton(onClick = { onCycleInterp(spec.prop) }) { Text(interpLabel(key.interp), fontSize = 12.sp) }
            }
            Tap("‹", prev != null, "Keyframe sebelumnya") { prev?.let(onJump) }
            Diamond(hasKey = key != null, animated = anim.isAnimated) { onToggleKey(spec.prop) }
            Tap("›", next != null, "Keyframe berikutnya") { next?.let(onJump) }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Slider(
                value = value.coerceIn(spec.min, spec.max),
                onValueChange = { v ->
                    if (!editing) { onEditStart(); editing = true }
                    val vals = if (linkScale && (spec.prop == Prop.SCALE_X || spec.prop == Prop.SCALE_Y))
                        mapOf(Prop.SCALE_X to v, Prop.SCALE_Y to v) else mapOf(spec.prop to v)
                    onEdit { list -> TransformOps.setProps(list, layer.id, timeUs, vals, tolUs) }
                },
                onValueChangeFinished = { if (editing) { onEditEnd(); editing = false } },
                valueRange = spec.min..spec.max,
                modifier = Modifier.weight(1f),
                colors = SliderDefaults.colors(thumbColor = MaterialTheme.colorScheme.primary, activeTrackColor = MaterialTheme.colorScheme.primary),
            )
            Text(
                format(spec, value),
                Modifier.clickable { showDialog = true }.padding(8.dp),
                color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium,
            )
        }
    }

    if (showDialog) {
        var text by remember { mutableStateOf(String.format(Locale.US, if (spec.decimals == 0) "%.0f" else "%.${spec.decimals}f", value * spec.factor)) }
        AlertDialog(
            onDismissRequest = { showDialog = false },
            title = { Text(spec.label) },
            text = {
                OutlinedTextField(
                    value = text, onValueChange = { text = it }, singleLine = true,
                    label = { Text("Nilai${spec.unit.trim().let { if (it.isEmpty()) "" else " ($it)" }}") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        text.replace(',', '.').toFloatOrNull()?.let { onSetValue(spec.prop, it / spec.factor) }
                        showDialog = false
                    },
                    enabled = text.replace(',', '.').toFloatOrNull() != null,
                ) { Text("Terapkan") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { onReset(spec.prop); showDialog = false }) { Text("Reset") }
                    TextButton(onClick = { showDialog = false }) { Text("Batal") }
                }
            },
        )
    }
}

@Composable
internal fun Tap(label: String, enabled: Boolean, description: String, onClick: () -> Unit) {
    Box(
        Modifier.size(36.dp).alpha(if (enabled) 1f else 0.3f).semantics { contentDescription = description }
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center,
    ) { Text(label, style = MaterialTheme.typography.titleMedium) }
}

/** Tombol keyframe: terisi = ada keyframe di playhead; garis merah = properti beranimasi; garis abu = statis. */
@Composable
internal fun Diamond(hasKey: Boolean, animated: Boolean, onClick: () -> Unit) {
    val primary = MaterialTheme.colorScheme.primary
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Box(
        Modifier.size(36.dp).semantics { contentDescription = if (hasKey) "Hapus keyframe" else "Tambah keyframe" }.clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(13.dp).rotate(45f).then(
                if (hasKey) Modifier.background(primary) else Modifier.border(1.5.dp, if (animated) primary else muted),
            ),
        )
    }
}
