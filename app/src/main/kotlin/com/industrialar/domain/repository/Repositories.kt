package com.industrialar.domain.repository

import com.industrialar.domain.model.ArSceneSnapshot
import com.industrialar.domain.model.EntityId
import com.industrialar.domain.model.EquipmentType
import com.industrialar.domain.model.PlacedEquipment
import kotlinx.coroutines.flow.Flow

// ─────────────────────────────────────────────────────────────────────────────
// Equipment catalogue
// ─────────────────────────────────────────────────────────────────────────────

/**
 * Provides the set of equipment types available for placement.
 *
 * Concrete implementations may source data from:
 *   - A remote BIM/CAD API (see data/source/remote)
 *   - A locally imported IFC / STEP / glTF file (see data/source/local)
 *   - A bundled asset catalogue (for demo / offline mode)
 */
interface EquipmentCatalogueRepository {

    /**
     * Observable stream of all available equipment types.
     * Emits a new list whenever the catalogue is refreshed.
     */
    fun observeAll(): Flow<List<EquipmentType>>

    /** Fetch a single type by id; returns null if not found. */
    suspend fun getById(id: EntityId): EquipmentType?

    /**
     * Search the catalogue by name, manufacturer, or model number.
     * Search is performed locally against the cached catalogue.
     */
    suspend fun search(query: String): List<EquipmentType>

    /**
     * Import equipment types from a BIM/CAD file URI.
     * Emits progress in [0.0, 1.0] then completes.
     */
    fun importFromFile(fileUri: String): Flow<ImportProgress>

    /** Force a sync with the remote catalogue. */
    suspend fun syncRemote()
}

data class ImportProgress(
    val fraction: Float,        // 0.0 – 1.0
    val currentStep: String,
    val importedCount: Int = 0,
    val error: Throwable? = null,
) {
    val isComplete get() = fraction >= 1f && error == null
    val hasFailed   get() = error != null
}

// ─────────────────────────────────────────────────────────────────────────────
// Scene / placement persistence
// ─────────────────────────────────────────────────────────────────────────────

/**
 * Persists placed equipment and AR scene snapshots.
 *
 * Concrete implementations may use Room (local) or a cloud backend.
 */
interface SceneRepository {

    // ── Live observation ──────────────────────────────────────────────────────

    /** Hot stream of all placed equipment in the current active scene. */
    fun observePlacedEquipment(): Flow<List<PlacedEquipment>>

    // ── Placed equipment CRUD ─────────────────────────────────────────────────

    suspend fun addPlacedEquipment(equipment: PlacedEquipment)

    suspend fun updatePlacedEquipment(equipment: PlacedEquipment)

    suspend fun removePlacedEquipment(id: EntityId)

    suspend fun getPlacedEquipment(id: EntityId): PlacedEquipment?

    // ── Scene snapshots ───────────────────────────────────────────────────────

    /** Save the current scene state as a named snapshot. */
    suspend fun saveSnapshot(name: String): ArSceneSnapshot

    suspend fun loadSnapshot(id: EntityId): ArSceneSnapshot?

    fun observeSnapshots(): Flow<List<ArSceneSnapshot>>

    suspend fun deleteSnapshot(id: EntityId)

    // ── Active scene control ──────────────────────────────────────────────────

    /** Replace the active scene with the contents of the given snapshot. */
    suspend fun restoreSnapshot(id: EntityId)

    /** Clear all placed equipment from the current active scene. */
    suspend fun clearActiveScene()
}
