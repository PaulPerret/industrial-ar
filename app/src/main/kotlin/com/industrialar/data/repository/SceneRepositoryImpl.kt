package com.industrialar.data.repository

import com.industrialar.data.source.local.ArDatabase
import com.industrialar.data.source.local.PlacedEquipmentEntity
import com.industrialar.data.source.local.SceneSnapshotEntity
import com.industrialar.domain.model.ArSceneSnapshot
import com.industrialar.domain.model.EntityId
import com.industrialar.domain.model.PlacedEquipment
import com.industrialar.domain.model.PlacementStatus
import com.industrialar.domain.repository.SceneRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Room-backed implementation of [SceneRepository].
 *
 * Active scene state is held in a MutableStateFlow for low-latency
 * frame-rate updates (the renderer observes this). Persistence to Room
 * is done asynchronously — writes are best-effort and do not block the
 * render thread.
 */
@Singleton
class SceneRepositoryImpl @Inject constructor(
    private val db: ArDatabase,
) : SceneRepository {

    // ── Active scene — hot in-memory state ────────────────────────────────────

    private val _activePlacedEquipment = MutableStateFlow<Map<EntityId, PlacedEquipment>>(emptyMap())

    override fun observePlacedEquipment(): Flow<List<PlacedEquipment>> =
        _activePlacedEquipment.asStateFlow().map { it.values.toList() }

    // ── CRUD ──────────────────────────────────────────────────────────────────

    override suspend fun addPlacedEquipment(equipment: PlacedEquipment) {
        _activePlacedEquipment.value = _activePlacedEquipment.value + (equipment.id to equipment)
    }

    override suspend fun updatePlacedEquipment(equipment: PlacedEquipment) {
        _activePlacedEquipment.value = _activePlacedEquipment.value + (equipment.id to equipment)
    }

    override suspend fun removePlacedEquipment(id: EntityId) {
        _activePlacedEquipment.value = _activePlacedEquipment.value - id
    }

    override suspend fun getPlacedEquipment(id: EntityId): PlacedEquipment? =
        _activePlacedEquipment.value[id]

    // ── Snapshots ─────────────────────────────────────────────────────────────

    override suspend fun saveSnapshot(name: String): ArSceneSnapshot {
        val snapshot = ArSceneSnapshot(
            id = EntityId.new(),
            name = name,
            placedEquipment = _activePlacedEquipment.value.values.filter {
                it.status != PlacementStatus.PREVIEWING   // never persist previews
            },
        )
        db.sceneDao().insertSnapshot(snapshot.toEntity())
        return snapshot
    }

    override suspend fun loadSnapshot(id: EntityId): ArSceneSnapshot? =
        db.sceneDao().getSnapshot(id.value)?.toDomain()

    override fun observeSnapshots(): Flow<List<ArSceneSnapshot>> =
        db.sceneDao().observeSnapshots().map { entities -> entities.map { it.toDomain() } }

    override suspend fun deleteSnapshot(id: EntityId) {
        db.sceneDao().deleteSnapshot(id.value)
    }

    override suspend fun restoreSnapshot(id: EntityId) {
        val snapshot = loadSnapshot(id) ?: return
        _activePlacedEquipment.value = snapshot.placedEquipment
            .associateBy { it.id }
    }

    override suspend fun clearActiveScene() {
        _activePlacedEquipment.value = emptyMap()
    }
}
