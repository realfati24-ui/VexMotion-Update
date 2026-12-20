package com.vexmotion.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Pemilih warna: 10 warna cepat ditambah "Warna lain" (rona, saturasi, kecerahan; selalu buram penuh, transparansi diatur
 * lewat opasitas layer). Memakai pola gestur seperti slider lain: [onEditStart], lalu [onColor] berulang (tampil langsung di
 * preview), lalu [onEditEnd]. Satu ketukan warna cepat atau satu geseran = satu langkah urungkan.
 */
@Composable
internal fun ColorControl(
    color: Int,
    onEditStart: () -> Unit,
    onEditEnd: () -> Unit,
    onColor: (Int) -> Unit,
) {
    var custom by remember { mutableStateOf(false) }
    Swatches(color) { c -> onEditStart(); onColor(c); onEditEnd() }
    TextButton(onClick = { custom = !custom }) { Text(if (custom) "Tutup warna lain" else "Warna lain...") }
    if (custom) HsvSliders(color, onEditStart, onEditEnd, onColor)
}

@Composable
private fun HsvSliders(color: Int, onEditStart: () -> Unit, onEditEnd: () -> Unit, onColor: (Int) -> Unit) {
    var h by remember { mutableFloatStateOf(0f) }
    var s by remember { mutableFloatStateOf(0f) }
    var v by remember { mutableFloatStateOf(1f) }
    var dragging by remember { mutableStateOf(false) }
    // dari luar (urungkan, pilih warna cepat) -> sinkronkan slider; saat digeser, nilai lokal yang berlaku
    LaunchedEffect(color) {
        if (!dragging) {
            val a = FloatArray(3)
            android.graphics.Color.colorToHSV(color, a)
            h = a[0]; s = a[1]; v = a[2]
        }
    }
    fun push() = onColor(android.graphics.Color.HSVToColor(255, floatArrayOf(h, s, v)))

    @Composable
    fun channel(label: String, value: Float, max: Float, set: (Float) -> Unit) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Slider(
            value = value.coerceIn(0f, max),
            onValueChange = { nv ->
                if (!dragging) { onEditStart(); dragging = true }
                set(nv)
                push()
            },
            onValueChangeFinished = { if (dragging) { dragging = false; onEditEnd() } },
            valueRange = 0f..max,
            colors = SliderDefaults.colors(thumbColor = MaterialTheme.colorScheme.primary, activeTrackColor = MaterialTheme.colorScheme.primary),
        )
    }

    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(28.dp).clip(CircleShape).background(Color(android.graphics.Color.HSVToColor(255, floatArrayOf(h, s, v)))))
        Text("  Warna terpilih", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    channel("Rona", h, 360f) { h = it }
    channel("Saturasi", s, 1f) { s = it }
    channel("Kecerahan", v, 1f) { v = it }
}
