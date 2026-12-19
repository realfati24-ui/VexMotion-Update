package com.vexmotion.project

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Autosave dengan debounce: hanya perubahan terakhir yang disimpan setelah [debounceMs] tanpa perubahan baru.
 * Panggil [flush] saat editor ditutup atau aplikasi masuk background. Gunakan dari satu thread (main).
 */
class AutosaveManager(
    private val scope: CoroutineScope,
    private val debounceMs: Long = 2_000,
    private val save: suspend (ProjectDoc) -> Unit,
) {
    private var job: Job? = null
    private var pending: ProjectDoc? = null

    fun submit(doc: ProjectDoc) {
        pending = doc
        job?.cancel()
        job = scope.launch {
            delay(debounceMs)
            saveNow()
        }
    }

    suspend fun flush() {
        job?.cancel()
        saveNow()
    }

    private suspend fun saveNow() {
        val doc = pending ?: return
        withContext(NonCancellable) { save(doc) }
        if (pending === doc) pending = null
    }
}
