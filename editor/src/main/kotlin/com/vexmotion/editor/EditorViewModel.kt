package com.vexmotion.editor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vexmotion.animation.Interp
import com.vexmotion.animation.Prop
import com.vexmotion.media.MediaImporter
import com.vexmotion.media.MediaKind
import com.vexmotion.media.MediaProbe
import com.vexmotion.media.Thumbnails
import com.vexmotion.project.LayerDoc
import com.vexmotion.project.MediaRef
import com.vexmotion.project.ProjectDoc
import com.vexmotion.project.ProjectRepository
import com.vexmotion.timeline.History
import com.vexmotion.effects.EffectDoc
import com.vexmotion.effects.EffectRegistry
import com.vexmotion.timeline.EffectOps
import com.vexmotion.timeline.MaskOps
import com.vexmotion.vector.MaskDoc
import com.vexmotion.timeline.ShapeOps
import com.vexmotion.vector.ShapeFactory
import com.vexmotion.timeline.TimelineOps
import com.vexmotion.timeline.TransformOps
import com.vexmotion.text.TextDoc
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import javax.inject.Inject

data class EditorUiState(
    val loading: Boolean = true,
    val missing: Boolean = false,
    val name: String = "",
    val canvasW: Int = 1920,
    val canvasH: Int = 1080,
    val fpsNum: Int = 30,
    val fpsDen: Int = 1,
    val media: List<MediaRef> = emptyList(),
    /** Layer "hidup" (ikut bergerak saat drag). Indeks 0 = paling belakang. */
    val layers: List<LayerDoc> = emptyList(),
    /** Layer yang sudah final; inilah yang dikirim ke preview. */
    val committedLayers: List<LayerDoc> = emptyList(),
    val selectedLayerId: String? = null,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val busy: Boolean = false,
    val pendingRemoval: MediaRef? = null,
    val pendingRemovalUses: Int = 0,
)

@HiltViewModel
class EditorViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val repo: ProjectRepository,
    @ApplicationContext private val ctx: Context,
) : ViewModel() {

    private val projectId: String = checkNotNull(savedState.get<String>("projectId")) { "projectId wajib ada" }

    private val _state = MutableStateFlow(EditorUiState())
    val state = _state.asStateFlow()

    private val _thumbs = MutableStateFlow<Map<String, Bitmap>>(emptyMap())
    val thumbs = _thumbs.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages = _messages.asSharedFlow()

    /** Posisi terakhir preview, supaya bertahan saat layar diputar. Diisi oleh layar. */
    var lastPositionUs: Long = 0

    private var doc: ProjectDoc? = null
    private val history = History<List<LayerDoc>>()
    private var dragBase: List<LayerDoc>? = null

    // Penyimpanan tidak boleh ikut batal saat ViewModel dibersihkan, jadi memakai scope sendiri.
    private val saveScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val autosaver = repo.autosaver(saveScope)

    init {
        viewModelScope.launch {
            try {
                val d = repo.load(projectId)
                doc = d
                _state.update {
                    it.copy(loading = false, name = d.name, canvasW = d.width, canvasH = d.height,
                        fpsNum = d.fpsNum, fpsDen = d.fpsDen, media = d.media,
                        layers = d.layers, committedLayers = d.layers)
                }
                d.media.forEach { m -> launch { loadThumb(m) } }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, missing = true) }
            }
        }
    }

    override fun onCleared() {
        saveScope.launch {
            try { autosaver.flush() } finally { saveScope.cancel() }
        }
    }

    fun flush() { viewModelScope.launch { autosaver.flush() } }
    fun report(message: String) { _messages.tryEmit(message) }

    fun mediaFile(ref: MediaRef) = File(repo.mediaDir(projectId), ref.fileName)

    /** Durasi media sumber; 0 untuk gambar atau media yang tidak ditemukan. */
    fun mediaDurationOf(mediaId: String): Long =
        _state.value.media.firstOrNull { it.id == mediaId }?.takeIf { it.kind == MediaRef.VIDEO }?.durationUs ?: 0L

    // ---------------- edit timeline ----------------
    fun select(layerId: String?) = _state.update { it.copy(selectedLayerId = layerId) }

    fun addLayer(mediaId: String, atUs: Long) {
        val m = _state.value.media.firstOrNull { it.id == mediaId } ?: return
        val id = UUID.randomUUID().toString()
        commit(TimelineOps.add(layers(), id, m, atUs))
        select(id)
    }

    /** Menambah layer bentuk di playhead. Ukuran awal 40% sisi terpendek kanvas, berpusat di tengah. */
    fun addShape(kind: String, atUs: Long) {
        val s = _state.value
        val id = UUID.randomUUID().toString()
        val shape = ShapeFactory.create(kind, minOf(s.canvasW, s.canvasH) * 0.4f)
        commit(TimelineOps.addShape(layers(), id, ShapeOps.defaultName(kind), shape, atUs))
        select(id)
    }

    /** Menambah layer teks di playhead. Ukuran huruf awal 10% sisi terpendek kanvas, putih, berpusat di tengah. */
    fun addText(atUs: Long) {
        val s = _state.value
        val id = UUID.randomUUID().toString()
        val doc = TextDoc(sizePx = (minOf(s.canvasW, s.canvasH) * 0.1f).coerceIn(24f, 400f))
        commit(TimelineOps.addText(layers(), id, doc, atUs))
        select(id)
    }

    /**
     * Menambah mask ke layer terpilih. [kind]: persegi, elips, atau path kosong (digambar dengan pen tool). Mask baru berpusat
     * di bingkai layer dan berukuran 60% bingkai.
     */
    fun addMask(kind: String) {
        val id = selectedId() ?: return report("Pilih layer dulu.")
        val l = layers().firstOrNull { it.id == id } ?: return
        if (!MaskOps.canAdd(l)) return report("Satu layer maksimal ${MaskDoc.MAX_MASKS} mask.")
        val s = _state.value
        val frame = localFrame(l, s.media.firstOrNull { it.id == l.mediaId }, s.canvasW, s.canvasH)
            ?: floatArrayOf(0f, 0f, s.canvasW * 0.25f, s.canvasH * 0.25f)
        commit(MaskOps.add(layers(), id, MaskOps.create(UUID.randomUUID().toString(), kind, frame, l.masks.size)))
    }

    /** Menambah efek bertipe [type] (id di EffectRegistry) ke layer terpilih dengan nilai bawaan. */
    fun addEffect(type: String) {
        val id = selectedId() ?: return report("Pilih layer dulu.")
        val l = layers().firstOrNull { it.id == id } ?: return
        if (!EffectOps.canAdd(l)) return report("Satu layer maksimal ${EffectDoc.MAX_EFFECTS} efek.")
        val fx = EffectRegistry.create(type, UUID.randomUUID().toString()) ?: return
        commit(EffectOps.add(layers(), id, fx))
    }

    /** Menerapkan satu operasi sekali jadi (satu entri riwayat), mis. ketukan pen tool atau pilihan warna. */
    fun applyEdit(op: (List<LayerDoc>) -> List<LayerDoc>) = commit(op(layers()))

    fun splitSelected(atUs: Long) {
        val id = selectedId() ?: return report("Pilih layer dulu.")
        val r = TimelineOps.split(layers(), id, atUs, UUID.randomUUID().toString())
        if (r == null) report("Geser playhead ke dalam layer terpilih untuk memisahnya.") else commit(r)
    }

    fun duplicateSelected() {
        val id = selectedId() ?: return report("Pilih layer dulu.")
        val newId = UUID.randomUUID().toString()
        TimelineOps.duplicate(layers(), id, newId)?.let { commit(it); select(newId) }
    }

    fun deleteSelected() {
        val id = selectedId() ?: return report("Pilih layer dulu.")
        commit(TimelineOps.delete(layers(), id))
    }

    fun moveSelectedUp() { selectedId()?.let { commit(TimelineOps.moveUp(layers(), it)) } ?: report("Pilih layer dulu.") }
    fun moveSelectedDown() { selectedId()?.let { commit(TimelineOps.moveDown(layers(), it)) } ?: report("Pilih layer dulu.") }

    fun undo() {
        val prev = history.undo(layers()) ?: return
        setLayers(prev, committed = true)
    }

    fun redo() {
        val next = history.redo(layers()) ?: return
        setLayers(next, committed = true)
    }

    // ---- drag (satu gestur = satu entri riwayat) ----
    fun dragStart() { dragBase = layers() }

    fun dragMove(op: (List<LayerDoc>) -> List<LayerDoc>) {
        val base = dragBase ?: return
        setLayers(op(base), committed = false)
    }

    fun dragEnd() {
        val base = dragBase ?: return
        dragBase = null
        val cur = layers()
        if (cur != base) {
            history.record(base)
            setLayers(cur, committed = true)
        } else {
            setLayers(cur, committed = true)
        }
    }

    private fun layers() = _state.value.layers
    private fun selectedId() = _state.value.selectedLayerId

    private fun commit(newLayers: List<LayerDoc>) {
        val old = layers()
        if (newLayers == old) return
        history.record(old)
        setLayers(newLayers, committed = true)
    }

    private fun setLayers(l: List<LayerDoc>, committed: Boolean) {
        _state.update { s ->
            s.copy(
                layers = l,
                committedLayers = if (committed) l else s.committedLayers,
                selectedLayerId = s.selectedLayerId?.takeIf { sid -> l.any { it.id == sid } },
                canUndo = history.canUndo,
                canRedo = history.canRedo,
            )
        }
        if (committed) save()
    }

    private fun save() {
        val d = doc ?: return
        val s = _state.value
        val nd = d.copy(media = s.media, layers = s.committedLayers)
        doc = nd
        autosaver.submit(nd)
    }

    // ---------------- transform & keyframe ----------------
    /** Toleransi pencocokan keyframe = setengah frame proyek. */
    fun tolerance(): Long = _state.value.let { 1_000_000L * it.fpsDen / it.fpsNum / 2 }

    fun toggleKey(prop: Prop, timeUs: Long) {
        val id = selectedId() ?: return report("Pilih layer dulu.")
        commit(TransformOps.toggleKey(layers(), id, prop, timeUs, tolerance()))
    }

    /** Mengganti jenis interpolasi keyframe di playhead: Hold, Linear, Ease In, Ease Out, Ease In-Out. */
    fun cycleInterp(prop: Prop, timeUs: Long) {
        val id = selectedId() ?: return
        val key = layers().firstOrNull { it.id == id }?.transform?.get(prop)?.keyNear(timeUs, tolerance()) ?: return
        val order = listOf(Interp.HOLD, Interp.LINEAR, Interp.EASE_IN, Interp.EASE_OUT, Interp.EASE_IN_OUT)
        val next = order[(order.indexOf(key.interp) + 1) % order.size]
        commit(TransformOps.setInterp(layers(), id, prop, timeUs, tolerance(), next))
    }

    /** Menetapkan jenis interpolasi (Hold/Linear) untuk keyframe di [timeUs]. */
    fun setInterp(prop: Prop, timeUs: Long, interp: Interp) {
        val id = selectedId() ?: return
        commit(TransformOps.setInterp(layers(), id, prop, timeUs, tolerance(), interp))
    }

    /** Menetapkan kurva Bezier kustom (dari preset) untuk keyframe di [timeUs]. */
    fun setBezier(prop: Prop, timeUs: Long, x1: Float, y1: Float, x2: Float, y2: Float) {
        val id = selectedId() ?: return
        commit(TransformOps.setBezier(layers(), id, prop, timeUs, tolerance(), x1, y1, x2, y2))
    }

    fun resetProp(prop: Prop) {
        val id = selectedId() ?: return
        commit(TransformOps.reset(layers(), id, prop))
    }

    /** Menetapkan nilai pasti (dari dialog angka). [linkScale]: skala X dan Y diubah bersamaan. */
    fun setPropValue(prop: Prop, timeUs: Long, value: Float, linkScale: Boolean) {
        val id = selectedId() ?: return
        val values = if (linkScale && (prop == Prop.SCALE_X || prop == Prop.SCALE_Y))
            mapOf(Prop.SCALE_X to value, Prop.SCALE_Y to value) else mapOf(prop to value)
        commit(TransformOps.setProps(layers(), id, timeUs, values, tolerance()))
    }

    // ---------------- media ----------------
    fun import(uris: List<Uri>) {
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            var ok = 0
            for (uri in uris) {
                try {
                    val ref = withContext(Dispatchers.IO) { importOne(uri) }
                    _state.update { it.copy(media = it.media + ref) }
                    save()
                    autosaver.flush()
                    loadThumb(ref)
                    ok++
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _messages.emit(e.message ?: "Gagal mengimpor media.")
                }
            }
            _state.update { it.copy(busy = false) }
            if (ok > 0) _messages.emit(if (ok == 1) "Media diimpor. Ketuk untuk menambah ke timeline." else "$ok media diimpor. Ketuk untuk menambah ke timeline.")
        }
    }

    fun removeMedia(id: String) {
        val s = _state.value
        val ref = s.media.firstOrNull { it.id == id } ?: return
        val uses = s.layers.count { it.mediaId == id }
        if (uses > 0) _state.update { it.copy(pendingRemoval = ref, pendingRemovalUses = uses) } else doRemove(ref)
    }

    fun confirmRemoval() {
        val ref = _state.value.pendingRemoval ?: return
        _state.update { it.copy(pendingRemoval = null, pendingRemovalUses = 0) }
        doRemove(ref)
    }

    fun cancelRemoval() = _state.update { it.copy(pendingRemoval = null, pendingRemovalUses = 0) }

    private fun doRemove(ref: MediaRef) {
        viewModelScope.launch {
            try {
                dragBase = null
                history.clear() // riwayat lama bisa merujuk layer yang medianya sudah hilang
                _state.update { s ->
                    val rest = s.layers.filter { it.mediaId != ref.id }
                    s.copy(
                        media = s.media.filter { it.id != ref.id },
                        layers = rest, committedLayers = rest,
                        selectedLayerId = s.selectedLayerId?.takeIf { sid -> rest.any { it.id == sid } },
                        canUndo = false, canRedo = false,
                    )
                }
                save()
                autosaver.flush() // dokumen tidak lagi merujuk berkas ini sebelum berkasnya dihapus
                withContext(Dispatchers.IO) { mediaFile(ref).delete(); thumbFile(ref.id).delete() }
                _thumbs.update { it - ref.id }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _messages.emit(e.message ?: "Gagal menghapus media.")
            }
        }
    }

    private fun importOne(uri: Uri): MediaRef {
        val copied = MediaImporter.copy(ctx, uri, repo.mediaDir(projectId))
        try {
            val info = MediaProbe.probe(copied.file, copied.mime)
            return MediaRef(
                id = UUID.randomUUID().toString(),
                name = copied.displayName,
                kind = if (info.kind == MediaKind.VIDEO) MediaRef.VIDEO else MediaRef.IMAGE,
                fileName = copied.file.name,
                durationUs = info.durationUs,
                width = info.width, height = info.height,
                fpsNum = info.fpsNum, fpsDen = info.fpsDen,
                sizeBytes = copied.file.length(),
                hasAudio = info.hasAudio,
            )
        } catch (e: Exception) {
            copied.file.delete()
            throw e
        }
    }

    private fun thumbFile(mediaId: String) = File(ctx.cacheDir, "thumbs/$projectId-$mediaId.jpg")

    private suspend fun loadThumb(ref: MediaRef) = withContext(Dispatchers.IO) {
        val f = thumbFile(ref.id)
        if (!f.exists()) {
            val kind = if (ref.kind == MediaRef.VIDEO) MediaKind.VIDEO else MediaKind.IMAGE
            Thumbnails.create(mediaFile(ref), kind, ref.durationUs, f)
        }
        BitmapFactory.decodeFile(f.path)?.let { b -> _thumbs.update { it + (ref.id to b) } }
        Unit
    }
}
