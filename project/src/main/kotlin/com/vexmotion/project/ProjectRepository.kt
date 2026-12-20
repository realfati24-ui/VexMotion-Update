package com.vexmotion.project

import android.content.Context
import com.vexmotion.core.FrameRate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

class ProjectRepository internal constructor(
    private val dao: ProjectDao,
    private val store: ProjectFileStore,
    private val clock: () -> Long = System::currentTimeMillis,
    private val newId: () -> String = { UUID.randomUUID().toString() },
) {
    fun observe(): Flow<List<ProjectSummary>> = dao.observeAll().map { list -> list.map { it.toSummary() } }

    suspend fun create(name: String, resolution: Resolution, fps: FrameRate): ProjectSummary = io {
        val now = clock()
        val doc = ProjectDoc(
            id = newId(), name = ProjectNames.sanitize(name),
            width = resolution.width, height = resolution.height,
            fpsNum = fps.num, fpsDen = fps.den, createdAt = now, modifiedAt = now,
        )
        persist(doc)
        doc.toSummary()
    }

    suspend fun load(id: String): ProjectDoc = io { store.read(id) }

    /** Folder media proyek (file disalin ke sini saat impor). */
    fun mediaDir(id: String): File = store.mediaDir(id)

    suspend fun addMedia(id: String, ref: MediaRef) = io {
        val d = store.read(id)
        persist(d.copy(media = d.media + ref, modifiedAt = clock()))
    }

    suspend fun removeMedia(id: String, mediaId: String) = io {
        val d = store.read(id)
        val ref = d.media.firstOrNull { it.id == mediaId } ?: return@io
        persist(d.copy(media = d.media.filter { it.id != mediaId }, layers = d.layers.filter { it.mediaId != mediaId }, modifiedAt = clock()))
        File(store.mediaDir(id), ref.fileName).delete()
    }

    /** Dipakai autosave editor: menyimpan isi proyek dan memperbarui waktu ubah. */
    suspend fun save(doc: ProjectDoc) = io { persist(doc.copy(modifiedAt = clock())) }

    fun autosaver(scope: CoroutineScope) = AutosaveManager(scope) { save(it) }

    suspend fun rename(id: String, name: String) = io {
        persist(store.read(id).copy(name = ProjectNames.sanitize(name), modifiedAt = clock()))
    }

    suspend fun duplicate(id: String): ProjectSummary = io {
        val src = store.read(id)
        val now = clock()
        val copy = src.copy(id = newId(), name = ProjectNames.copyName(src.name), createdAt = now, modifiedAt = now)
        try {
            store.mediaDir(src.id).takeIf { it.isDirectory }?.copyRecursively(store.mediaDir(copy.id), overwrite = true)
            persist(copy)
        } catch (e: Exception) {
            store.mediaDir(copy.id).deleteRecursively()
            throw e
        }
        copy.toSummary()
    }

    suspend fun delete(id: String) = io {
        store.delete(id)
        dao.delete(id)
    }

    /** Ekspor sebagai arsip .vex (zip: project.json + media). */
    suspend fun exportTo(id: String, out: OutputStream) = io {
        VexArchive.write(store.read(id), store.mediaDir(id), out)
    }

    /** Impor selalu membuat proyek baru dengan ID baru, tidak pernah menimpa proyek yang ada. */
    suspend fun importFrom(input: InputStream): ProjectSummary = io {
        val tmp = store.newTempFile()
        val id = newId()
        try {
            copyLimited(input, tmp)
            val fresh: ProjectDoc = if (VexArchive.isZip(tmp)) {
                val d = VexArchive.readDoc(tmp)
                val base = d.copy(id = id, name = ProjectNames.sanitize(d.name), modifiedAt = clock())
                VexArchive.extractMedia(tmp, base, store.mediaDir(id))
            } else {
                if (tmp.length() > MAX_JSON_BYTES) throw InvalidVexFile("Berkas terlalu besar untuk diimpor.")
                val d = VexCodec.decode(tmp.readText(Charsets.UTF_8))
                d.copy(id = id, name = ProjectNames.sanitize(d.name), modifiedAt = clock(), media = emptyList())
            }
            persist(fresh)
            fresh.toSummary()
        } catch (e: Exception) {
            store.mediaDir(id).deleteRecursively()
            throw e
        } finally {
            tmp.delete()
        }
    }

    /** Menyelaraskan indeks dengan berkas di disk (pemulihan setelah crash atau berkas dihapus manual). */
    suspend fun syncIndex() = io {
        store.cleanTemp()
        val onDisk = store.listIds().toSet()
        (dao.allIds().toSet() - onDisk).forEach { dao.delete(it) }
        for (id in onDisk) {
            runCatching { store.read(id) }.onSuccess { dao.upsert(it.toEntity()) } // berkas rusak dilewati
        }
    }

    private fun copyLimited(input: InputStream, dest: File) {
        dest.outputStream().use { out ->
            val chunk = ByteArray(64 * 1024)
            var total = 0L
            while (true) {
                val n = input.read(chunk)
                if (n < 0) break
                total += n
                if (total > MAX_IMPORT_BYTES) throw InvalidVexFile("Berkas terlalu besar untuk diimpor.")
                out.write(chunk, 0, n)
            }
        }
    }

    private suspend fun persist(doc: ProjectDoc) {
        store.write(doc)
        dao.upsert(doc.toEntity())
    }

    private suspend fun <T> io(block: suspend () -> T): T = withContext(Dispatchers.IO) { block() }

    companion object {
        private const val MAX_IMPORT_BYTES = 3L * 1024 * 1024 * 1024
        private const val MAX_JSON_BYTES = 5L * 1024 * 1024

        fun from(context: Context): ProjectRepository {
            val app = context.applicationContext
            return ProjectRepository(
                VexDatabase.create(app).projectDao(),
                ProjectFileStore(File(app.filesDir, "projects")),
            )
        }
    }
}

private fun ProjectDoc.toEntity() = ProjectEntity(id, name, width, height, fpsNum, fpsDen, createdAt, modifiedAt)
private fun ProjectDoc.toSummary() = ProjectSummary(id, name, width, height, FrameRate(fpsNum, fpsDen), createdAt, modifiedAt)
private fun ProjectEntity.toSummary() = ProjectSummary(id, name, width, height, FrameRate(fpsNum, fpsDen), createdAt, modifiedAt)
