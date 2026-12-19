package com.vexmotion.project

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** Indeks cepat untuk dashboard. Sumber kebenaran tetap berkas .vex; indeks dibangun ulang saat startup. */
@Entity(tableName = "projects")
internal data class ProjectEntity(
    @PrimaryKey val id: String,
    val name: String,
    val width: Int,
    val height: Int,
    val fpsNum: Int,
    val fpsDen: Int,
    val createdAt: Long,
    val modifiedAt: Long,
)

@Dao
internal interface ProjectDao {
    @Query("SELECT * FROM projects ORDER BY modifiedAt DESC")
    fun observeAll(): Flow<List<ProjectEntity>>

    @Query("SELECT id FROM projects")
    suspend fun allIds(): List<String>

    @Upsert
    suspend fun upsert(entity: ProjectEntity)

    @Query("DELETE FROM projects WHERE id = :id")
    suspend fun delete(id: String)
}

@Database(entities = [ProjectEntity::class], version = 1, exportSchema = true)
internal abstract class VexDatabase : RoomDatabase() {
    abstract fun projectDao(): ProjectDao

    companion object {
        fun create(context: Context): VexDatabase =
            Room.databaseBuilder(context, VexDatabase::class.java, "vexmotion.db").build()
    }
}
