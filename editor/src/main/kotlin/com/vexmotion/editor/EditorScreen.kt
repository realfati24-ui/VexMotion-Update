package com.vexmotion.editor

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vexmotion.core.FrameRate
import com.vexmotion.core.TimeUs
import com.vexmotion.core.formatTimecode
import com.vexmotion.animation.Prop
import com.vexmotion.project.MediaRef
import com.vexmotion.renderer.CompLayer
import com.vexmotion.renderer.CompositionPlayer
import com.vexmotion.timeline.MaskOps
import com.vexmotion.timeline.ShapeOps
import com.vexmotion.timeline.TimelineOps

@Composable
fun EditorScreen(onBack: () -> Unit, vm: EditorViewModel = hiltViewModel()) {
    val ui by vm.state.collectAsStateWithLifecycle()
    val thumbs by vm.thumbs.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }

    val player = remember { CompositionPlayer(context) }
    var positionUs by remember { mutableLongStateOf(vm.lastPositionUs) }
    var playing by remember { mutableStateOf(false) }
    var snapOn by remember { mutableStateOf(true) }
    var dpPerSec by remember { mutableFloatStateOf(60f) }
    var linkScale by remember { mutableStateOf(true) }
    var graphProp by remember { mutableStateOf(Prop.POS_X) }
    var penMode by remember { mutableStateOf(PenMode.OFF) }
    var penSel by remember { mutableIntStateOf(-1) }
    var penOnMask by remember { mutableStateOf(false) } // pen tool menyunting path mask (true) atau path bentuk (false)
    var maskSel by remember { mutableIntStateOf(0) }

    DisposableEffect(player) {
        player.listener = object : CompositionPlayer.Listener {
            override fun onPosition(us: Long) { positionUs = us; vm.lastPositionUs = us }
            override fun onPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
            override fun onError(message: String) { vm.report(message) }
        }
        player.seek(vm.lastPositionUs)
        onDispose { player.release() }
    }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_PAUSE) { player.onHostPause(); vm.flush() }
            if (e == Lifecycle.Event.ON_RESUME) player.onHostResume()
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }

    val fps = FrameRate(ui.fpsNum, ui.fpsDen)
    LaunchedEffect(ui.canvasW, ui.canvasH) { player.setCanvas(ui.canvasW, ui.canvasH) }
    LaunchedEffect(ui.fpsNum, ui.fpsDen) { player.setFrameRate(FrameRate(ui.fpsNum, ui.fpsDen)) }
    LaunchedEffect(ui.committedLayers, ui.media) {
        val byId = ui.media.associateBy { it.id }
        player.setComposition(ui.committedLayers.mapNotNull { l ->
            val sh = l.shape
            val tx = l.text
            if (tx != null) {
                // layer teks: tanpa file; ukuran ditentukan hasil tata letak teksnya
                CompLayer(l.id, null, false, l.startUs, 0, l.durationUs, 1, 1, fps, l.transform, text = tx, masks = l.masks, effects = l.effects)
            } else if (sh != null) {
                // layer bentuk: tanpa file; ukuran ditentukan bentuknya sendiri
                CompLayer(l.id, null, false, l.startUs, 0, l.durationUs, 1, 1, fps, l.transform, sh, masks = l.masks, effects = l.effects)
            } else {
                byId[l.mediaId]?.let { m ->
                    CompLayer(l.id, vm.mediaFile(m), m.kind == MediaRef.VIDEO, l.startUs, l.inUs, l.durationUs,
                        m.width, m.height, FrameRate(m.fpsNum, m.fpsDen), l.transform, masks = l.masks, effects = l.effects)
                }
            }
        })
    }

    // transform hidup (saat drag/slider) langsung ke preview tanpa menghentikan pemutaran atau membuka ulang decoder
    LaunchedEffect(ui.layers) {
        player.updateTransforms(ui.layers.associate { it.id to it.transform })
        // path/warna bentuk yang sedang disunting (pen tool, slider) langsung tampil tanpa menunggu gestur selesai
        player.updateShapes(ui.layers.mapNotNull { l -> l.shape?.let { l.id to it } }.toMap())
        // isi dan gaya teks yang sedang diketik atau digeser langsung tampil
        player.updateTexts(ui.layers.mapNotNull { l -> l.text?.let { l.id to it } }.toMap())
        // mask yang sedang digambar atau diatur (pen tool, slider) langsung tampil
        player.updateMasks(ui.layers.associate { it.id to it.masks })
        // parameter efek yang sedang digeser atau dianimasikan langsung tampil
        player.updateEffects(ui.layers.associate { it.id to it.effects })
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) vm.import(uris)
    }

    val totalUs = TimelineOps.totalDuration(ui.committedLayers)
    val frameUs = 1_000_000L * fps.den / fps.num
    val hasLayers = ui.committedLayers.isNotEmpty()
    val snappedT = fps.snap(TimeUs(positionUs)).us
    val selLayer = ui.layers.firstOrNull { it.id == ui.selectedLayerId }
    val selMedia = selLayer?.let { l -> ui.media.firstOrNull { it.id == l.mediaId } }
    val selMasks = selLayer?.masks.orEmpty()
    val maskIdx = if (selMasks.isEmpty()) -1 else maskSel.coerceIn(0, selMasks.lastIndex)
    val selMask = selMasks.getOrNull(maskIdx)
    // pen tool bentuk hanya untuk layer bentuk, pen tool mask untuk layer mana pun; berganti layer membatalkan pilihan titik
    LaunchedEffect(ui.selectedLayerId) {
        penSel = -1
        maskSel = 0
        if (penOnMask || selLayer?.isShape != true) { penMode = PenMode.OFF; penOnMask = false }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
    ) { pad ->
        // imePadding: papan ketik tidak menutupi kolom teks yang sedang diketik (consumeWindowInsets mencegah bilah sistem dihitung dua kali)
        Column(Modifier.padding(pad).consumeWindowInsets(pad).imePadding().fillMaxSize().verticalScroll(rememberScrollState())) {
            Row(Modifier.fillMaxWidth().padding(end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali") }
                Text(ui.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (ui.missing) {
                Text("Proyek tidak ditemukan.", Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                return@Column
            }

            // ---- preview ----
            Box(Modifier.fillMaxWidth().aspectRatio(ui.canvasW.toFloat() / ui.canvasH).background(Color.Black)) {
                AndroidView(factory = { player.view }, modifier = Modifier.fillMaxSize())
                val shapeForPen = selLayer?.shape
                if (penMode != PenMode.OFF && penOnMask && selLayer != null && selMask != null) {
                    val lid = selLayer.id
                    val mid = selMask.id
                    PenOverlay(
                        layer = selLayer, path = selMask.path,
                        editPath = { ls, f -> MaskOps.editPath(ls, lid, mid, f) }, closeOp = { ls -> MaskOps.closePath(ls, lid, mid) },
                        mode = penMode, selected = penSel, snapTimeUs = snappedT, canvasW = ui.canvasW,
                        onSelect = { penSel = it }, onMode = { penMode = it },
                        onEditStart = vm::dragStart, onEdit = vm::dragMove, onEditEnd = vm::dragEnd, onApply = vm::applyEdit,
                    )
                } else if (penMode != PenMode.OFF && !penOnMask && selLayer != null && shapeForPen != null) {
                    val lid = selLayer.id
                    PenOverlay(
                        layer = selLayer, path = shapeForPen.path,
                        editPath = { ls, f -> ShapeOps.editPath(ls, lid, f) }, closeOp = { ls -> ShapeOps.closePath(ls, lid) },
                        mode = penMode, selected = penSel, snapTimeUs = snappedT, canvasW = ui.canvasW,
                        onSelect = { penSel = it }, onMode = { penMode = it },
                        onEditStart = vm::dragStart, onEdit = vm::dragMove, onEditEnd = vm::dragEnd, onApply = vm::applyEdit,
                    )
                } else {
                    PreviewOverlay(
                        layer = selLayer, media = selMedia, timeUs = positionUs, snapTimeUs = snappedT, tolUs = vm.tolerance(),
                        canvasW = ui.canvasW, canvasH = ui.canvasH, maskSel = maskIdx,
                        onDragStart = vm::dragStart, onDragMove = vm::dragMove, onDragEnd = vm::dragEnd,
                    )
                }
                if (!ui.loading && !hasLayers) {
                    Text(
                        if (ui.media.isEmpty()) "Impor video atau gambar, atau tambahkan bentuk vektor dan teks" else "Ketuk media di bawah untuk menambah layer",
                        Modifier.align(Alignment.Center).padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (ui.busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.primary)

            // ---- transport ----
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(formatTimecode(TimeUs(positionUs), fps), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.weight(1f))
                Text(formatTimecode(TimeUs(totalUs), fps), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            ) {
                OutlinedButton(onClick = { positionUs = 0; player.seek(0) }, enabled = hasLayers) { Text("Awal") }
                OutlinedButton(onClick = { player.step(-1) }, enabled = hasLayers) { Text("Frame -") }
                Button(onClick = { if (playing) player.pause() else player.play() }, enabled = hasLayers) { Text(if (playing) "Jeda" else "Putar") }
                OutlinedButton(onClick = { player.step(1) }, enabled = hasLayers) { Text("Frame +") }
                OutlinedButton(onClick = {
                    val last = (totalUs - frameUs).coerceAtLeast(0)
                    positionUs = last; player.seek(last)
                }, enabled = hasLayers) { Text("Akhir") }
            }

            // ---- alat edit ----
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                val hasSel = ui.selectedLayerId != null
                TextButton(onClick = { vm.undo() }, enabled = ui.canUndo) { Text("Urungkan") }
                TextButton(onClick = { vm.redo() }, enabled = ui.canRedo) { Text("Ulangi") }
                TextButton(onClick = { vm.splitSelected(positionUs) }, enabled = hasSel) { Text("Pisah") }
                TextButton(onClick = { vm.duplicateSelected() }, enabled = hasSel) { Text("Duplikat") }
                TextButton(onClick = { vm.deleteSelected() }, enabled = hasSel) { Text("Hapus") }
                TextButton(onClick = { vm.moveSelectedUp() }, enabled = hasSel) { Text("Naik") }
                TextButton(onClick = { vm.moveSelectedDown() }, enabled = hasSel) { Text("Turun") }
                TextButton(onClick = { snapOn = !snapOn }) { Text(if (snapOn) "Snap: aktif" else "Snap: mati") }
                TextButton(onClick = { dpPerSec = (dpPerSec / 1.5f).coerceAtLeast(12f) }) { Text("Zoom -") }
                TextButton(onClick = { dpPerSec = (dpPerSec * 1.5f).coerceAtMost(600f) }) { Text("Zoom +") }
            }

            // ---- bentuk vektor & pen tool ----
            ShapePanel(
                layer = selLayer, penMode = if (penOnMask) PenMode.OFF else penMode,
                onPenMode = { penOnMask = false; penMode = it }, selectedNode = if (penOnMask) -1 else penSel,
                onAddShape = { kind ->
                    vm.addShape(kind, positionUs)
                    penSel = -1
                    penOnMask = false
                    penMode = if (kind == com.vexmotion.vector.ShapeDoc.KIND_PATH) PenMode.DRAW else PenMode.OFF
                },
                onEditStart = vm::dragStart, onEdit = vm::dragMove, onEditEnd = vm::dragEnd, onApply = vm::applyEdit,
            )

            // ---- teks ----
            TextPanel(
                layer = selLayer?.takeIf { it.isText }, canvasW = ui.canvasW,
                onAddText = { vm.addText(positionUs) },
                onEditStart = vm::dragStart, onEdit = vm::dragMove, onEditEnd = vm::dragEnd, onApply = vm::applyEdit,
            )

            // ---- mask ----
            MaskPanel(
                layer = selLayer, selectedIndex = maskIdx,
                onSelect = { maskSel = it; penSel = -1 },
                penMode = if (penOnMask) penMode else PenMode.OFF,
                onPenMode = { penOnMask = true; penMode = it },
                selectedNode = if (penOnMask) penSel else -1,
                onAddMask = { kind ->
                    val canAdd = selLayer?.let { MaskOps.canAdd(it) } == true
                    val newIndex = selLayer?.masks?.size ?: 0
                    vm.addMask(kind)
                    if (canAdd) {
                        maskSel = newIndex
                        penSel = -1
                        if (kind == com.vexmotion.vector.ShapeDoc.KIND_PATH) { penOnMask = true; penMode = PenMode.DRAW }
                        else if (penOnMask) { penOnMask = false; penMode = PenMode.OFF }
                    }
                },
                onEditStart = vm::dragStart, onEdit = vm::dragMove, onEditEnd = vm::dragEnd, onApply = vm::applyEdit,
            )

            // ---- efek ----
            EffectsPanel(
                layer = selLayer, timeUs = snappedT, tolUs = vm.tolerance(),
                onAddEffect = vm::addEffect,
                onEditStart = vm::dragStart, onEdit = vm::dragMove, onEditEnd = vm::dragEnd, onApply = vm::applyEdit,
                onJump = { us -> positionUs = us; player.seek(us) },
            )

            // ---- timeline ----
            TimelineView(
                layers = ui.layers,
                selectedId = ui.selectedLayerId,
                positionUs = positionUs,
                durationUs = TimelineOps.totalDuration(ui.layers),
                playing = playing,
                fps = fps,
                snapOn = snapOn,
                dpPerSec = dpPerSec,
                mediaDurationOf = vm::mediaDurationOf,
                onSeek = { us -> positionUs = us; player.seek(us) },
                onSelect = vm::select,
                onDragStart = vm::dragStart,
                onDragMove = vm::dragMove,
                onDragEnd = vm::dragEnd,
            )

            // ---- properti & keyframe ----
            PropertiesPanel(
                layer = selLayer, timeUs = snappedT, tolUs = vm.tolerance(),
                canvasW = ui.canvasW, canvasH = ui.canvasH,
                linkScale = linkScale, onLinkScale = { linkScale = it },
                onEditStart = vm::dragStart, onEdit = vm::dragMove, onEditEnd = vm::dragEnd,
                onToggleKey = { vm.toggleKey(it, snappedT) },
                onCycleInterp = { vm.cycleInterp(it, snappedT) },
                onReset = vm::resetProp,
                onSetValue = { p, v -> vm.setPropValue(p, snappedT, v, linkScale) },
                onJump = { us -> positionUs = us; player.seek(us) },
            )

            // ---- grafik animasi (nilai terhadap waktu + kurva Bezier) ----
            GraphEditor(
                layer = selLayer, timeUs = snappedT, tolUs = vm.tolerance(), minGapUs = frameUs,
                prop = graphProp, onProp = { graphProp = it },
                snap = { us -> fps.snap(TimeUs(us)).us },
                onSeek = { us -> positionUs = us; player.seek(us) },
                onEditStart = vm::dragStart, onEdit = vm::dragMove, onEditEnd = vm::dragEnd,
                onSetInterp = { p, i -> vm.setInterp(p, snappedT, i) },
                onSetBezier = { p, a, b, c, d -> vm.setBezier(p, snappedT, a, b, c, d) },
            )

            // ---- bin media ----
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Media", style = MaterialTheme.typography.titleSmall)
                    Text("Ketuk untuk menambah ke timeline di posisi playhead", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = { picker.launch(arrayOf("video/*", "image/*")) }, enabled = !ui.busy) { Text("Impor media") }
            }
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(ui.media, key = { it.id }) { m ->
                    Column(Modifier.width(112.dp).clickable { vm.addLayer(m.id, positionUs) }) {
                        Box(
                            Modifier.fillMaxWidth().height(68.dp).clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                        ) {
                            thumbs[m.id]?.let {
                                Image(it.asImageBitmap(), contentDescription = m.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            }
                            IconButton(onClick = { vm.removeMedia(m.id) }, modifier = Modifier.align(Alignment.TopEnd).size(30.dp)) {
                                Icon(Icons.Default.Close, contentDescription = "Hapus ${m.name}", tint = Color.White, modifier = Modifier.size(16.dp))
                            }
                        }
                        Text(m.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                        Text(
                            if (m.kind == MediaRef.VIDEO) formatTimecode(TimeUs(m.durationUs), FrameRate(m.fpsNum, m.fpsDen)) else "Gambar",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    ui.pendingRemoval?.let { m ->
        AlertDialog(
            onDismissRequest = { vm.cancelRemoval() },
            title = { Text("Hapus media?") },
            text = {
                Text("\"${m.name}\" dipakai oleh ${ui.pendingRemovalUses} layer. Media dan layer tersebut akan dihapus, dan riwayat urungkan dikosongkan.")
            },
            confirmButton = { TextButton(onClick = { vm.confirmRemoval() }) { Text("Hapus") } },
            dismissButton = { TextButton(onClick = { vm.cancelRemoval() }) { Text("Batal") } },
        )
    }
}
