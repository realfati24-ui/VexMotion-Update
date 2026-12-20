package com.vexmotion.editor

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.unit.dp
import com.vexmotion.project.LayerDoc
import com.vexmotion.text.TextAlign
import com.vexmotion.text.TextDoc
import com.vexmotion.text.TextFonts
import com.vexmotion.timeline.TextOps
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

private const val TYPING_COMMIT_MS = 700L
private const val SIZE_MAX = 400f
private const val STROKE_MAX = 40f

/**
 * Panel teks: tambah teks, isi (beberapa baris), font, tebal/miring, rata, ukuran, spasi, lebar kotak (bungkus), warna isi,
 * dan garis tepi. Perubahan memakai pola gestur (onEditStart/onEdit/onEditEnd) agar satu geseran = satu langkah urungkan;
 * mengetik digabung menjadi satu langkah urungkan setelah jeda singkat atau saat kolom kehilangan fokus.
 */
@Composable
fun TextPanel(
    layer: LayerDoc?,
    canvasW: Int,
    onAddText: () -> Unit,
    onEditStart: () -> Unit,
    onEdit: ((List<LayerDoc>) -> List<LayerDoc>) -> Unit,
    onEditEnd: () -> Unit,
    onApply: ((List<LayerDoc>) -> List<LayerDoc>) -> Unit,
) {
    val text = layer?.text
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Teks", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            TextButton(onClick = onAddText) { Text("Tambah teks") }
        }
        if (layer == null || text == null) {
            Text("Tambahkan teks, atau pilih layer teks untuk mengubah isi dan tampilannya.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            return
        }
        key(layer.id) { TextBody(layer.id, text, canvasW, onEditStart, onEdit, onEditEnd, onApply) }
    }
}

@Composable
private fun TextBody(
    id: String,
    text: TextDoc,
    canvasW: Int,
    onEditStart: () -> Unit,
    onEdit: ((List<LayerDoc>) -> List<LayerDoc>) -> Unit,
    onEditEnd: () -> Unit,
    onApply: ((List<LayerDoc>) -> List<LayerDoc>) -> Unit,
) {
    // ---- isi teks ----
    var local by remember { mutableStateOf(text.text) }
    var typing by remember { mutableStateOf(false) }
    val endNow by rememberUpdatedState(onEditEnd)
    // perubahan dari luar (urungkan/ulangi) -> kolom ikut berubah; saat mengetik, isi kolom yang berlaku
    LaunchedEffect(text.text) { if (!typing && local != text.text) local = text.text }
    LaunchedEffect(local) {
        if (typing) {
            delay(TYPING_COMMIT_MS)
            typing = false
            endNow()
        }
    }
    DisposableEffect(Unit) { onDispose { if (typing) { typing = false; endNow() } } }
    OutlinedTextField(
        value = local,
        onValueChange = { raw ->
            val clean = TextDoc.sanitize(raw)
            if (!typing) { onEditStart(); typing = true }
            local = clean
            onEdit { ls -> TextOps.setText(ls, id, clean) }
        },
        label = { Text("Isi teks") },
        minLines = 2,
        maxLines = 6,
        modifier = Modifier.fillMaxWidth().onFocusChanged { if (!it.isFocused && typing) { typing = false; endNow() } },
    )

    // ---- font, gaya, rata ----
    Text("Font", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextFonts.ALL.forEach { f ->
            FilterChip(
                selected = text.fontFamily == f.id,
                onClick = { onApply { ls -> TextOps.setFont(ls, id, f.id) } },
                label = { Text(f.label) },
            )
        }
    }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = text.bold, onClick = { onApply { ls -> TextOps.setStyle(ls, id, !text.bold, text.italic) } }, label = { Text("Tebal") })
        FilterChip(selected = text.italic, onClick = { onApply { ls -> TextOps.setStyle(ls, id, text.bold, !text.italic) } }, label = { Text("Miring") })
        listOf(TextAlign.LEFT to "Kiri", TextAlign.CENTER to "Tengah", TextAlign.RIGHT to "Kanan").forEach { (a, label) ->
            FilterChip(selected = text.align == a, onClick = { onApply { ls -> TextOps.setAlign(ls, id, a) } }, label = { Text(label) })
        }
    }

    // ---- ukuran dan spasi ----
    GestureSlider("Ukuran", "${text.sizePx.roundToInt()} px", text.sizePx, 8f..SIZE_MAX, onEditStart, onEditEnd) { v ->
        onEdit { ls -> TextOps.setSize(ls, id, v.roundToInt().toFloat()) }
    }
    GestureSlider("Spasi baris", String.format(Locale.US, "%.2fx", text.lineSpacing), text.lineSpacing, 0.6f..2.5f, onEditStart, onEditEnd) { v ->
        onEdit { ls -> TextOps.setLineSpacing(ls, id, v) }
    }
    GestureSlider("Spasi huruf", String.format(Locale.US, "%.2f em", text.letterSpacing), text.letterSpacing, -0.1f..0.5f, onEditStart, onEditEnd) { v ->
        onEdit { ls -> TextOps.setLetterSpacing(ls, id, v) }
    }

    // ---- bungkus teks ----
    val maxBox = max(canvasW.toFloat(), 200f)
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Bungkus teks dalam kotak", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = text.wrapped, onCheckedChange = { on ->
            onApply { ls -> TextOps.setBoxWidth(ls, id, if (on) (canvasW * 0.6f).coerceIn(40f, maxBox) else 0f) }
        })
    }
    if (text.wrapped) {
        GestureSlider("Lebar kotak", "${text.boxWidth.roundToInt()} px", text.boxWidth, 40f..maxBox, onEditStart, onEditEnd) { v ->
            onEdit { ls -> TextOps.setBoxWidth(ls, id, v.roundToInt().toFloat()) }
        }
    }

    // ---- isi warna ----
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Isi", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = text.fill, onCheckedChange = { on -> onApply { ls -> TextOps.setFill(ls, id, on) } })
    }
    if (text.fill) ColorControl(text.fillColor, onEditStart, onEditEnd) { c -> onEdit { ls -> TextOps.setFill(ls, id, true, c) } }

    // ---- garis tepi ----
    GestureSlider(
        "Garis tepi", if (text.hasStroke) String.format(Locale.US, "%.0f px", text.strokeWidth) else "mati",
        text.strokeWidth, 0f..STROKE_MAX, onEditStart, onEditEnd,
    ) { v -> onEdit { ls -> TextOps.setStroke(ls, id, v) } }
    if (text.hasStroke) {
        ColorControl(text.strokeColor, onEditStart, onEditEnd) { c -> onEdit { ls -> TextOps.setStroke(ls, id, text.strokeWidth, c) } }
    }
    if (!text.fill && !text.hasStroke) {
        Text("Isi dan garis tepi sama-sama mati, jadi teks tidak tergambar.",
            color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
    }
}

/** Slider berpola gestur: [onChange] dipanggil terus saat digeser; satu geseran = satu langkah urungkan. */
@Composable
internal fun GestureSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onEditStart: () -> Unit,
    onEditEnd: () -> Unit,
    onChange: (Float) -> Unit,
) {
    var editing by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(valueText, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium)
    }
    Slider(
        value = value.coerceIn(range.start, range.endInclusive),
        onValueChange = { v ->
            if (!editing) { onEditStart(); editing = true }
            onChange(v)
        },
        onValueChangeFinished = { if (editing) { onEditEnd(); editing = false } },
        valueRange = range,
        colors = SliderDefaults.colors(thumbColor = MaterialTheme.colorScheme.primary, activeTrackColor = MaterialTheme.colorScheme.primary),
    )
}
