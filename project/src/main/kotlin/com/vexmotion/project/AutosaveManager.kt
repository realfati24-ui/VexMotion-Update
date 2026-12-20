package com.vexmotion.project

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Autosave dengan debounce: hanya perubahan terakhir yang disimpan setelah [debounceMs] tanpa perubahan baru.
 * Penyimpanan diserialkan (tidak pernah dua penulisan sekaligus). Panggil [flush] saat editor ditutup.
 * Aman dipanggil dari thread mana pun.
 */
class AutosaveManager(
    private val scope: CoroutineScope,
    private val debounceMs: Long = 2_000,
    private val save: suspend (ProjectDoc) -> Unit,
) {
    private val lock = Any()
    private val saveMutex = Mutex()
    private var job: Job? = null
    private var pending: ProjectDoc? = null

    fun submit(doc: ProjectDoc) {
        synchronized(lock) {
            pending = doc
            job?.cancel()
            job = scope.launch {
                delay(debounceMs)
                saveNow()
            }
        }
    }

    suspend fun flush() {
        synchronized(lock) { job?.cancel() }
        saveNow()
    }

    private suspend fun saveNow() = saveMutex.withLock {
        val doc = synchronized(lock) { pending } ?: return@withLock
        withContext(NonCancellable) { save(doc) }
        synchronized(lock) { if (pending === doc) pending = null }
    }
}
