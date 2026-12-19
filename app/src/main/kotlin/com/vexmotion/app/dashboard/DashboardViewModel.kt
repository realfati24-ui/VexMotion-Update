package com.vexmotion.app.dashboard

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vexmotion.core.FrameRate
import com.vexmotion.project.ProjectRepository
import com.vexmotion.project.ProjectSummary
import com.vexmotion.project.Resolution
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class DashboardViewModel @Inject constructor(
    private val repo: ProjectRepository,
    @ApplicationContext private val ctx: Context,
) : ViewModel() {

    /** null = masih memuat. */
    val projects: StateFlow<List<ProjectSummary>?> = repo.observe()
        .map<List<ProjectSummary>, List<ProjectSummary>?> { it }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages = _messages.asSharedFlow()

    init {
        op(null) { repo.syncIndex() }
    }

    fun create(name: String, resolution: Resolution, fps: FrameRate) =
        op("Proyek dibuat") { repo.create(name, resolution, fps) }

    fun rename(id: String, name: String) = op("Nama proyek diubah") { repo.rename(id, name) }
    fun duplicate(id: String) = op("Proyek diduplikat") { repo.duplicate(id) }
    fun delete(id: String) = op("Proyek dihapus") { repo.delete(id) }

    fun export(id: String, uri: Uri) = op("Proyek diekspor") {
        val out = ctx.contentResolver.openOutputStream(uri, "wt") ?: error("Tidak bisa menulis ke lokasi itu.")
        out.use { repo.exportTo(id, it) }
    }

    fun import(uri: Uri) = op("Proyek diimpor") {
        val input = ctx.contentResolver.openInputStream(uri) ?: error("Tidak bisa membaca berkas itu.")
        input.use { repo.importFrom(it) }
    }

    private fun op(success: String?, block: suspend () -> Unit) = viewModelScope.launch {
        try {
            block()
            success?.let { _messages.emit(it) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _messages.emit(e.message ?: "Terjadi kesalahan.")
        }
    }
}
