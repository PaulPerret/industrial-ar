package com.industrialar.data.source.local

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import com.industrialar.domain.model.ArSceneSnapshot
import com.industrialar.domain.model.EntityId
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.flow.Flow

// ─────────────────────────────────────────────────────────────────────────────
// Entities
// ─────────────────────────────────────────────────────────────────────────────

/**
 * Persists a complete scene snapshot as a single JSON blob.
 *
 * Design rationale: snapshots are saved infrequently and read all-at-once,
 * so a normalised table structure would add complexity without benefit.
 * If query/filter requirements grow, migrate to a normalised schema.
 */
@Entity(tableName = "scene_snapshots")
data class SceneSnapshotEntity(
    @PrimaryKey val id: String,
    val name: String,
    @ColumnInfo(name = "snapshot_json") val snapshotJson: String,
    @ColumnInfo(name = "created_at") val createdAtEpochMs: Long,
    @ColumnInfo(name = "last_modified_at") val lastModifiedEpochMs: Long,
)

/** Minimal catalogue entry cached from the remote API for offline use. */
@Entity(tableName = "equipment_types")
data class PlacedEquipmentEntity(
    @PrimaryKey val id: String,
    val name: String,
    val category: String,
    @ColumnInfo(name = "asset_uri") val assetUri: String,
    @ColumnInfo(name = "meta_json") val metaJson: String,   // full EquipmentType as JSON
)

// ─────────────────────────────────────────────────────────────────────────────
// DAOs
// ─────────────────────────────────────────────────────────────────────────────

@Dao
interface SceneDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSnapshot(entity: SceneSnapshotEntity)

    @Query("SELECT * FROM scene_snapshots WHERE id = :id LIMIT 1")
    suspend fun getSnapshot(id: String): SceneSnapshotEntity?

    @Query("SELECT * FROM scene_snapshots ORDER BY last_modified_at DESC")
    fun observeSnapshots(): Flow<List<SceneSnapshotEntity>>

    @Query("DELETE FROM scene_snapshots WHERE id = :id")
    suspend fun deleteSnapshot(id: String)
}

@Dao
interface EquipmentTypeDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entities: List<PlacedEquipmentEntity>)

    @Query("SELECT * FROM equipment_types")
    fun observeAll(): Flow<List<PlacedEquipmentEntity>>

    @Query("SELECT * FROM equipment_types WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): PlacedEquipmentEntity?

    @Query("""
        SELECT * FROM equipment_types
        WHERE name LIKE '%' || :query || '%'
        OR category LIKE '%' || :query || '%'
    """)
    suspend fun search(query: String): List<PlacedEquipmentEntity>

    @Query("DELETE FROM equipment_types")
    suspend fun deleteAll()
}

// ─────────────────────────────────────────────────────────────────────────────
// Database
// ─────────────────────────────────────────────────────────────────────────────

@Database(
    entities = [SceneSnapshotEntity::class, PlacedEquipmentEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class ArDatabase : RoomDatabase() {
    abstract fun sceneDao(): SceneDao
    abstract fun equipmentTypeDao(): EquipmentTypeDao

    companion object {
        fun create(context: Context): ArDatabase = Room.databaseBuilder(
            context,
            ArDatabase::class.java,
            "industrial_ar.db",
        )
            .fallbackToDestructiveMigration()   // replace with proper migrations before shipping
            .build()
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Mappers — Entity ↔ Domain
// ─────────────────────────────────────────────────────────────────────────────

private val moshi: Moshi = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()

fun ArSceneSnapshot.toEntity(): SceneSnapshotEntity {
    val adapter = moshi.adapter(ArSceneSnapshot::class.java)
    return SceneSnapshotEntity(
        id = id.value,
        name = name,
        snapshotJson = adapter.toJson(this),
        createdAtEpochMs = createdAtEpochMs,
        lastModifiedEpochMs = lastModifiedEpochMs,
    )
}

fun SceneSnapshotEntity.toDomain(): ArSceneSnapshot {
    val adapter = moshi.adapter(ArSceneSnapshot::class.java)
    return requireNotNull(adapter.fromJson(snapshotJson)) {
        "Failed to deserialise snapshot $id"
    }
}
