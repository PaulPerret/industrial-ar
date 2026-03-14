package com.industrialar.domain.usecase

import app.cash.turbine.test
import com.industrialar.domain.model.BoundingBox
import com.industrialar.domain.model.EntityId
import com.industrialar.domain.model.EquipmentCategory
import com.industrialar.domain.model.EquipmentType
import com.industrialar.domain.model.PlacedEquipment
import com.industrialar.domain.model.PlacementStatus
import com.industrialar.domain.model.Position3D
import com.industrialar.domain.model.Quaternion
import com.industrialar.domain.model.Scale3D
import com.industrialar.domain.model.Transform
import com.industrialar.domain.repository.SceneRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PlacementUseCaseTest {

    // ── Fixtures ──────────────────────────────────────────────────────────────

    private lateinit var sceneRepository: SceneRepository
    private lateinit var beginPlacement: BeginEquipmentPlacementUseCase
    private lateinit var confirmPlacement: ConfirmPlacementUseCase
    private lateinit var cancelPlacement: CancelPlacementUseCase
    private lateinit var movePlacement: MoveEquipmentUseCase
    private lateinit var lockEquipment: LockEquipmentUseCase
    private lateinit var removeEquipment: RemoveEquipmentUseCase

    private val sampleEquipmentType = EquipmentType(
        id = EntityId("type-1"),
        name = "Industrial Pump",
        category = EquipmentCategory.PUMP,
        manufacturer = "Flowserve",
        modelNumber = "PVXS-42",
        assetUri = "file:///assets/pump.glb",
        boundingBox = BoundingBox(
            min = Position3D(-0.5f, 0f, -0.5f),
            max = Position3D(0.5f, 1.2f, 0.5f),
        ),
    )

    private val origin = Transform(
        position = Position3D.ORIGIN,
        rotation = Quaternion.IDENTITY,
        scale = Scale3D.ONE,
    )

    @Before
    fun setUp() {
        sceneRepository = mockk(relaxed = true)
        beginPlacement    = BeginEquipmentPlacementUseCase(sceneRepository)
        confirmPlacement  = ConfirmPlacementUseCase(sceneRepository)
        cancelPlacement   = CancelPlacementUseCase(sceneRepository)
        movePlacement     = MoveEquipmentUseCase(sceneRepository)
        lockEquipment     = LockEquipmentUseCase(sceneRepository)
        removeEquipment   = RemoveEquipmentUseCase(sceneRepository)
    }

    // ── Begin placement ───────────────────────────────────────────────────────

    @Test
    fun `beginPlacement adds equipment in PREVIEWING status`() = runTest {
        val capturedEquipment = slot<PlacedEquipment>()
        coEvery { sceneRepository.addPlacedEquipment(capture(capturedEquipment)) } returns Unit

        val result = beginPlacement(sampleEquipmentType, origin)

        assertEquals(PlacementStatus.PREVIEWING, result.status)
        assertEquals(sampleEquipmentType, result.equipmentType)
        coVerify(exactly = 1) { sceneRepository.addPlacedEquipment(any()) }
        assertEquals(PlacementStatus.PREVIEWING, capturedEquipment.captured.status)
    }

    @Test
    fun `beginPlacement assigns a unique EntityId`() = runTest {
        coEvery { sceneRepository.addPlacedEquipment(any()) } returns Unit

        val result1 = beginPlacement(sampleEquipmentType, origin)
        val result2 = beginPlacement(sampleEquipmentType, origin)

        assertTrue(result1.id != result2.id)
    }

    // ── Confirm placement ─────────────────────────────────────────────────────

    @Test
    fun `confirmPlacement transitions status to PLACED`() = runTest {
        val preview = PlacedEquipment(
            id = EntityId("preview-1"),
            equipmentType = sampleEquipmentType,
            transform = origin,
            status = PlacementStatus.PREVIEWING,
        )
        coEvery { sceneRepository.getPlacedEquipment(preview.id) } returns preview

        val capturedUpdate = slot<PlacedEquipment>()
        coEvery { sceneRepository.updatePlacedEquipment(capture(capturedUpdate)) } returns Unit

        confirmPlacement(preview.id)

        assertEquals(PlacementStatus.PLACED, capturedUpdate.captured.status)
        assertEquals(preview.id, capturedUpdate.captured.id)
    }

    @Test
    fun `confirmPlacement throws when equipment not found`() = runTest {
        coEvery { sceneRepository.getPlacedEquipment(any()) } returns null

        runCatching { confirmPlacement(EntityId("missing")) }
            .also { assertTrue(it.isFailure) }
    }

    // ── Cancel placement ──────────────────────────────────────────────────────

    @Test
    fun `cancelPlacement removes equipment from repository`() = runTest {
        val id = EntityId("preview-to-cancel")
        coEvery { sceneRepository.removePlacedEquipment(id) } returns Unit

        cancelPlacement(id)

        coVerify(exactly = 1) { sceneRepository.removePlacedEquipment(id) }
    }

    // ── Move equipment ────────────────────────────────────────────────────────

    @Test
    fun `moveEquipment updates transform on PLACED equipment`() = runTest {
        val placed = PlacedEquipment(
            id = EntityId("placed-1"),
            equipmentType = sampleEquipmentType,
            transform = origin,
            status = PlacementStatus.PLACED,
        )
        coEvery { sceneRepository.getPlacedEquipment(placed.id) } returns placed

        val capturedUpdate = slot<PlacedEquipment>()
        coEvery { sceneRepository.updatePlacedEquipment(capture(capturedUpdate)) } returns Unit

        val newTransform = origin.copy(position = Position3D(1f, 0f, 2f))
        movePlacement(placed.id, newTransform)

        assertEquals(newTransform, capturedUpdate.captured.transform)
    }

    @Test
    fun `moveEquipment throws when trying to move LOCKED equipment`() = runTest {
        val locked = PlacedEquipment(
            id = EntityId("locked-1"),
            equipmentType = sampleEquipmentType,
            transform = origin,
            status = PlacementStatus.LOCKED,
        )
        coEvery { sceneRepository.getPlacedEquipment(locked.id) } returns locked

        runCatching { movePlacement(locked.id, origin) }
            .also { assertTrue(it.isFailure) }
    }
}

// ─────────────────────────────────────────────────────────────────────────────

class MeasureDistanceUseCaseTest {

    private val sceneRepository = mockk<SceneRepository>(relaxed = true)
    private val measureDistance = MeasureDistanceUseCase(sceneRepository)

    private val dummyEquipment = PlacedEquipment(
        id = EntityId("eq-1"),
        equipmentType = mockk(relaxed = true),
        transform = Transform(),
        status = PlacementStatus.PLACED,
    )

    @Test
    fun `measureDistance computes correct Euclidean distance`() = runTest {
        coEvery { sceneRepository.getPlacedEquipment(dummyEquipment.id) } returns dummyEquipment

        val pointA = Position3D(0f, 0f, 0f)
        val pointB = Position3D(3f, 4f, 0f)   // 3-4-5 triangle

        val result = measureDistance(dummyEquipment.id, pointA, pointB)

        assertEquals(5f, result.distanceMetres, 0.001f)
    }

    @Test
    fun `measureDistance attaches annotation to equipment`() = runTest {
        coEvery { sceneRepository.getPlacedEquipment(dummyEquipment.id) } returns dummyEquipment
        val capturedUpdate = slot<PlacedEquipment>()
        coEvery { sceneRepository.updatePlacedEquipment(capture(capturedUpdate)) } returns Unit

        measureDistance(
            dummyEquipment.id,
            Position3D(0f, 0f, 0f),
            Position3D(1f, 0f, 0f),
            label = "Pipe run",
        )

        val annotations = capturedUpdate.captured.annotations
        assertTrue(annotations.isNotEmpty())
        val measurement = annotations.first()
        assertTrue(measurement is com.industrialar.domain.model.Annotation.Measurement)
        assertEquals("Pipe run", (measurement as com.industrialar.domain.model.Annotation.Measurement).label)
    }
}
