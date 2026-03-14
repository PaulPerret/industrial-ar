package com.industrialar.domain.model

import java.util.UUID

// ─────────────────────────────────────────────────────────────────────────────
// Primitive value types — kept as inline value classes to avoid boxing overhead
// in the hot render loop.
// ─────────────────────────────────────────────────────────────────────────────

/** Stable identifier for every entity in the AR scene. */
@JvmInline value class EntityId(val value: String) {
    companion object { fun new() = EntityId(UUID.randomUUID().toString()) }
}

/** World-space position in metres (right-handed, Y-up). */
data class Position3D(val x: Float, val y: Float, val z: Float) {
    companion object { val ORIGIN = Position3D(0f, 0f, 0f) }
    operator fun plus(other: Position3D) = Position3D(x + other.x, y + other.y, z + other.z)
}

/** Unit quaternion orientation. */
data class Quaternion(val x: Float, val y: Float, val z: Float, val w: Float) {
    companion object { val IDENTITY = Quaternion(0f, 0f, 0f, 1f) }
}

/** Non-uniform scale. */
data class Scale3D(val x: Float, val y: Float, val z: Float) {
    companion object { val ONE = Scale3D(1f, 1f, 1f) }
}

/** Full rigid-body transform. */
data class Transform(
    val position: Position3D = Position3D.ORIGIN,
    val rotation: Quaternion = Quaternion.IDENTITY,
    val scale: Scale3D = Scale3D.ONE,
)

/** Axis-aligned bounding box used for selection and clearance checks. */
data class BoundingBox(
    val min: Position3D,
    val max: Position3D,
) {
    val center get() = Position3D(
        (min.x + max.x) / 2f,
        (min.y + max.y) / 2f,
        (min.z + max.z) / 2f,
    )
    val size get() = Position3D(
        max.x - min.x,
        max.y - min.y,
        max.z - min.z,
    )
}

// ─────────────────────────────────────────────────────────────────────────────
// Equipment catalogue — what the user picks from before placing
// ─────────────────────────────────────────────────────────────────────────────

enum class EquipmentCategory {
    PUMP, COMPRESSOR, HEAT_EXCHANGER, VESSEL, CONVEYOR, CRANE, ROBOT, OTHER
}

/**
 * A catalogue entry describing a type of industrial equipment.
 * Immutable; loaded from BIM/CAD import or remote catalogue.
 */
data class EquipmentType(
    val id: EntityId,
    val name: String,
    val category: EquipmentCategory,
    val manufacturer: String,
    val modelNumber: String,
    /** Path to the glTF asset (local file URI or remote URL). */
    val assetUri: String,
    /** Dimensions in metres for pre-placement clearance checks. */
    val boundingBox: BoundingBox,
    /** Arbitrary key-value metadata (weight, voltage, flow rate, etc.). */
    val specifications: Map<String, String> = emptyMap(),
    /** Optional thumbnail URI for the catalogue picker UI. */
    val thumbnailUri: String? = null,
)

// ─────────────────────────────────────────────────────────────────────────────
// Placed equipment — instances in the AR scene
// ─────────────────────────────────────────────────────────────────────────────

enum class PlacementStatus { PREVIEWING, PLACED, LOCKED }

/**
 * A specific instance of [EquipmentType] placed at a world-space location.
 * Mutable only through the use-case layer.
 */
data class PlacedEquipment(
    val id: EntityId,
    val equipmentType: EquipmentType,
    val transform: Transform,
    val status: PlacementStatus = PlacementStatus.PREVIEWING,
    val annotations: List<Annotation> = emptyList(),
    val placedAtEpochMs: Long = System.currentTimeMillis(),
)

// ─────────────────────────────────────────────────────────────────────────────
// Annotations
// ─────────────────────────────────────────────────────────────────────────────

sealed class Annotation {
    abstract val id: EntityId
    abstract val attachedTo: EntityId  // PlacedEquipment.id

    /** A floating text label anchored at a world-space offset from the parent. */
    data class TextLabel(
        override val id: EntityId,
        override val attachedTo: EntityId,
        val text: String,
        val offsetFromParent: Position3D = Position3D.ORIGIN,
    ) : Annotation()

    /**
     * A measurement between two world-space points.
     * The distance is derived — never stored directly — to avoid stale values.
     */
    data class Measurement(
        override val id: EntityId,
        override val attachedTo: EntityId,
        val pointA: Position3D,
        val pointB: Position3D,
        val label: String = "",
    ) : Annotation() {
        val distanceMetres: Float get() {
            val dx = pointB.x - pointA.x
            val dy = pointB.y - pointA.y
            val dz = pointB.z - pointA.z
            return kotlin.math.sqrt((dx * dx + dy * dy + dz * dz).toDouble()).toFloat()
        }
    }

    /** An arrow pointing to a clearance concern or safety zone. */
    data class SafetyMarker(
        override val id: EntityId,
        override val attachedTo: EntityId,
        val worldPosition: Position3D,
        val message: String,
        val severity: Severity = Severity.INFO,
    ) : Annotation() {
        enum class Severity { INFO, WARNING, CRITICAL }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Scene snapshot — the full saved state of one AR session
// ─────────────────────────────────────────────────────────────────────────────

data class ArSceneSnapshot(
    val id: EntityId,
    val name: String,
    val placedEquipment: List<PlacedEquipment>,
    val createdAtEpochMs: Long = System.currentTimeMillis(),
    val lastModifiedEpochMs: Long = createdAtEpochMs,
)
