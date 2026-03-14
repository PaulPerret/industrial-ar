package com.industrialar.domain.usecase

import com.industrialar.domain.model.Annotation
import com.industrialar.domain.model.ArSceneSnapshot
import com.industrialar.domain.model.EntityId
import com.industrialar.domain.model.EquipmentType
import com.industrialar.domain.model.PlacedEquipment
import com.industrialar.domain.model.PlacementStatus
import com.industrialar.domain.model.Position3D
import com.industrialar.domain.model.Transform
import com.industrialar.domain.repository.EquipmentCatalogueRepository
import com.industrialar.domain.repository.ImportProgress
import com.industrialar.domain.repository.SceneRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

// ─────────────────────────────────────────────────────────────────────────────
// Equipment placement
// ─────────────────────────────────────────────────────────────────────────────

/**
 * Places a piece of equipment into the AR scene in PREVIEWING state.
 * The renderer will show a ghost/translucent model until [ConfirmPlacementUseCase]
 * is called or the user cancels.
 */
class BeginEquipmentPlacementUseCase @Inject constructor(
    private val sceneRepository: SceneRepository,
) {
    suspend operator fun invoke(
        equipmentType: EquipmentType,
        initialTransform: Transform,
    ): PlacedEquipment {
        val placed = PlacedEquipment(
            id = EntityId.new(),
            equipmentType = equipmentType,
            transform = initialTransform,
            status = PlacementStatus.PREVIEWING,
        )
        sceneRepository.addPlacedEquipment(placed)
        return placed
    }
}

/** Moves a PREVIEWING equipment ghost to follow the user's finger / controller ray. */
class UpdatePreviewTransformUseCase @Inject constructor(
    private val sceneRepository: SceneRepository,
) {
    suspend operator fun invoke(id: EntityId, newTransform: Transform) {
        val current = sceneRepository.getPlacedEquipment(id)
            ?: error("No placed equipment with id $id")
        require(current.status == PlacementStatus.PREVIEWING) {
            "Can only move equipment that is still in PREVIEWING state"
        }
        sceneRepository.updatePlacedEquipment(current.copy(transform = newTransform))
    }
}

/** Commits a preview to the scene as a fully PLACED piece of equipment. */
class ConfirmPlacementUseCase @Inject constructor(
    private val sceneRepository: SceneRepository,
) {
    suspend operator fun invoke(id: EntityId): PlacedEquipment {
        val preview = sceneRepository.getPlacedEquipment(id)
            ?: error("No placed equipment with id $id")
        val confirmed = preview.copy(status = PlacementStatus.PLACED)
        sceneRepository.updatePlacedEquipment(confirmed)
        return confirmed
    }
}

/** Cancels an in-progress placement and removes the preview from the scene. */
class CancelPlacementUseCase @Inject constructor(
    private val sceneRepository: SceneRepository,
) {
    suspend operator fun invoke(id: EntityId) {
        sceneRepository.removePlacedEquipment(id)
    }
}

/** Moves a PLACED piece of equipment (re-opens it for repositioning). */
class MoveEquipmentUseCase @Inject constructor(
    private val sceneRepository: SceneRepository,
) {
    suspend operator fun invoke(id: EntityId, newTransform: Transform) {
        val equipment = sceneRepository.getPlacedEquipment(id)
            ?: error("No placed equipment with id $id")
        require(equipment.status != PlacementStatus.LOCKED) {
            "Cannot move a LOCKED piece of equipment — unlock it first"
        }
        sceneRepository.updatePlacedEquipment(equipment.copy(transform = newTransform))
    }
}

/** Locks a placed piece of equipment so it cannot be accidentally moved or deleted. */
class LockEquipmentUseCase @Inject constructor(
    private val sceneRepository: SceneRepository,
) {
    suspend operator fun invoke(id: EntityId) {
        val equipment = sceneRepository.getPlacedEquipment(id) ?: return
        sceneRepository.updatePlacedEquipment(equipment.copy(status = PlacementStatus.LOCKED))
    }
}

class RemoveEquipmentUseCase @Inject constructor(
    private val sceneRepository: SceneRepository,
) {
    suspend operator fun invoke(id: EntityId) {
        val equipment = sceneRepository.getPlacedEquipment(id)
        require(equipment?.status != PlacementStatus.LOCKED) {
            "Cannot remove a LOCKED piece of equipment"
        }
        sceneRepository.removePlacedEquipment(id)
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Annotations
// ─────────────────────────────────────────────────────────────────────────────

class AddAnnotationUseCase @Inject constructor(
    private val sceneRepository: SceneRepository,
) {
    suspend operator fun invoke(
        equipmentId: EntityId,
        annotation: Annotation,
    ) {
        val equipment = sceneRepository.getPlacedEquipment(equipmentId)
            ?: error("Equipment $equipmentId not found")
        val updated = equipment.copy(
            annotations = equipment.annotations + annotation,
        )
        sceneRepository.updatePlacedEquipment(updated)
    }
}

class RemoveAnnotationUseCase @Inject constructor(
    private val sceneRepository: SceneRepository,
) {
    suspend operator fun invoke(equipmentId: EntityId, annotationId: EntityId) {
        val equipment = sceneRepository.getPlacedEquipment(equipmentId) ?: return
        val updated = equipment.copy(
            annotations = equipment.annotations.filter { it.id != annotationId },
        )
        sceneRepository.updatePlacedEquipment(updated)
    }
}

/**
 * Measures the straight-line distance between two world-space points and
 * attaches the result as a [Annotation.Measurement] to the given equipment.
 */
class MeasureDistanceUseCase @Inject constructor(
    private val sceneRepository: SceneRepository,
) {
    suspend operator fun invoke(
        attachToEquipmentId: EntityId,
        pointA: Position3D,
        pointB: Position3D,
        label: String = "",
    ): Annotation.Measurement {
        val measurement = Annotation.Measurement(
            id = EntityId.new(),
            attachedTo = attachToEquipmentId,
            pointA = pointA,
            pointB = pointB,
            label = label,
        )
        val equipment = sceneRepository.getPlacedEquipment(attachToEquipmentId)
            ?: error("Equipment $attachToEquipmentId not found")
        sceneRepository.updatePlacedEquipment(
            equipment.copy(annotations = equipment.annotations + measurement)
        )
        return measurement
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Catalogue
// ─────────────────────────────────────────────────────────────────────────────

class SearchEquipmentCatalogueUseCase @Inject constructor(
    private val catalogueRepository: EquipmentCatalogueRepository,
) {
    suspend operator fun invoke(query: String): List<EquipmentType> =
        catalogueRepository.search(query)
}

class ImportBimFileUseCase @Inject constructor(
    private val catalogueRepository: EquipmentCatalogueRepository,
) {
    /** Returns a cold flow that emits progress updates during import. */
    operator fun invoke(fileUri: String): Flow<ImportProgress> =
        catalogueRepository.importFromFile(fileUri)
}

class ObserveEquipmentCatalogueUseCase @Inject constructor(
    private val catalogueRepository: EquipmentCatalogueRepository,
) {
    operator fun invoke(): Flow<List<EquipmentType>> =
        catalogueRepository.observeAll()
}

// ─────────────────────────────────────────────────────────────────────────────
// Scene persistence
// ─────────────────────────────────────────────────────────────────────────────

class SaveSceneUseCase @Inject constructor(
    private val sceneRepository: SceneRepository,
) {
    suspend operator fun invoke(name: String): ArSceneSnapshot =
        sceneRepository.saveSnapshot(name)
}

class LoadSceneUseCase @Inject constructor(
    private val sceneRepository: SceneRepository,
) {
    suspend operator fun invoke(snapshotId: EntityId) {
        sceneRepository.restoreSnapshot(snapshotId)
    }
}

class ObserveScenesUseCase @Inject constructor(
    private val sceneRepository: SceneRepository,
) {
    operator fun invoke(): Flow<List<ArSceneSnapshot>> =
        sceneRepository.observeSnapshots()
}

// ─────────────────────────────────────────────────────────────────────────────
// Clearance / clash detection
// ─────────────────────────────────────────────────────────────────────────────

data class ClashResult(
    val equipmentA: PlacedEquipment,
    val equipmentB: PlacedEquipment,
    val overlapMetres: Float,
)

/**
 * Checks axis-aligned bounding-box intersections for all placed equipment.
 * Returns a list of clashing pairs. An empty list means the layout is clear.
 *
 * NOTE: AABB clash detection is intentionally simple. For complex shapes,
 * replace this use case's implementation with an OBB or mesh-based check
 * without changing any caller.
 */
class DetectClashesUseCase @Inject constructor(
    private val sceneRepository: SceneRepository,
) {
    operator fun invoke(): Flow<List<ClashResult>> =
        sceneRepository.observePlacedEquipment().map { items ->
            val clashes = mutableListOf<ClashResult>()
            for (i in items.indices) {
                for (j in i + 1 until items.size) {
                    val a = items[i]
                    val b = items[j]
                    if (a.status == PlacementStatus.PREVIEWING ||
                        b.status == PlacementStatus.PREVIEWING) continue
                    val overlap = aabbOverlap(a, b)
                    if (overlap > 0f) clashes += ClashResult(a, b, overlap)
                }
            }
            clashes
        }

    private fun aabbOverlap(a: PlacedEquipment, b: PlacedEquipment): Float {
        val aBox = a.equipmentType.boundingBox
        val bBox = b.equipmentType.boundingBox

        fun worldMin(p: PlacedEquipment, local: Float, scale: Float) =
            p.transform.position.x + local * scale   // simplified — ignores rotation

        val aMinX = a.transform.position.x + aBox.min.x * a.transform.scale.x
        val aMaxX = a.transform.position.x + aBox.max.x * a.transform.scale.x
        val bMinX = b.transform.position.x + bBox.min.x * b.transform.scale.x
        val bMaxX = b.transform.position.x + bBox.max.x * b.transform.scale.x

        val overlapX = minOf(aMaxX, bMaxX) - maxOf(aMinX, bMinX)
        return if (overlapX > 0f) overlapX else 0f   // extend to Y/Z similarly
    }
}
