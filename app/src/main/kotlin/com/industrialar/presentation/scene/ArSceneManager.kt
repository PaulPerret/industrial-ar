package com.industrialar.presentation.scene

import com.industrialar.domain.model.Annotation
import com.industrialar.domain.model.EntityId
import com.industrialar.domain.model.PlacedEquipment
import com.industrialar.domain.model.PlacementStatus
import com.industrialar.domain.model.Transform
import com.industrialar.domain.repository.SceneRepository
import com.industrialar.platform.openxr.RenderHandle
import com.industrialar.platform.openxr.XrRenderer
import com.industrialar.platform.openxr.XrSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import javax.inject.Inject

/**
 * Owns the live mapping between [PlacedEquipment] domain objects and GPU
 * scene instances managed by [XrRenderer].
 *
 * Responsibilities:
 *   - Observes [SceneRepository] and keeps renderer instances in sync
 *   - Applies visual state (ghost alpha for PREVIEWING, bounding boxes for clash)
 *   - Bridges the annotation layer to billboard render objects
 *
 * This class is intentionally unaware of ARCore vs Quest — it only speaks the
 * [XrSession] / [XrRenderer] abstraction interfaces.
 */
class ArSceneManager @Inject constructor(
    private val renderer: XrRenderer,
    private val session: XrSession,
    private val sceneRepository: SceneRepository,
) {

    // ── Internal state ────────────────────────────────────────────────────────

    /** Maps domain EntityId → active renderer instance id. */
    private val instanceMap = mutableMapOf<EntityId, Int>()

    /** Maps asset URI → cached render handle. */
    private val assetHandleCache = mutableMapOf<String, RenderHandle>()

    // ── Startup ───────────────────────────────────────────────────────────────

    /**
     * Start observing the repository. Call once from the ViewModel after
     * the XR session is initialised.
     *
     * @param scope A coroutine scope tied to the AR session lifecycle.
     */
    fun startObserving(scope: CoroutineScope) {
        sceneRepository.observePlacedEquipment()
            .onEach { items -> syncScene(items) }
            .launchIn(scope)
    }

    // ── Sync ──────────────────────────────────────────────────────────────────

    /**
     * Reconciles the full list of [PlacedEquipment] against the renderer.
     * Called whenever the repository emits a new snapshot.
     *
     * Strategy:
     *   - NEW ids   → load asset (cached), create renderer instance
     *   - EXISTING  → update transform + visual state
     *   - REMOVED   → destroy renderer instance
     */
    private suspend fun syncScene(items: List<PlacedEquipment>) {
        val incomingIds = items.map { it.id }.toSet()

        // ── Remove stale instances ────────────────────────────────────────────
        val removedIds = instanceMap.keys - incomingIds
        removedIds.forEach { id ->
            instanceMap.remove(id)?.let { renderer.removeInstance(it) }
        }

        // ── Add or update ─────────────────────────────────────────────────────
        items.forEach { equipment ->
            val existingInstanceId = instanceMap[equipment.id]
            if (existingInstanceId == null) {
                // New equipment — load asset and instantiate
                val handle = ensureAssetLoaded(equipment.equipmentType.assetUri)
                val instanceId = renderer.addInstance(handle, equipment.transform)
                instanceMap[equipment.id] = instanceId
                applyVisualState(instanceId, equipment)
            } else {
                // Existing — just update transform and state
                renderer.updateTransform(existingInstanceId, equipment.transform)
                applyVisualState(existingInstanceId, equipment)
            }
        }
    }

    // ── Visual state ──────────────────────────────────────────────────────────

    private fun applyVisualState(instanceId: Int, equipment: PlacedEquipment) {
        when (equipment.status) {
            PlacementStatus.PREVIEWING -> {
                renderer.setAlpha(instanceId, PREVIEW_ALPHA)
                renderer.showBoundingBox(instanceId, true)
            }
            PlacementStatus.PLACED -> {
                renderer.setAlpha(instanceId, 1f)
                renderer.showBoundingBox(instanceId, false)
            }
            PlacementStatus.LOCKED -> {
                renderer.setAlpha(instanceId, 1f)
                renderer.showBoundingBox(instanceId, false)
            }
        }
    }

    // ── Selection ─────────────────────────────────────────────────────────────

    /**
     * Performs a hit test at the given normalised screen/reticle coordinates
     * and returns the id of the selected equipment, if any.
     */
    suspend fun pickEquipment(normalizedX: Float, normalizedY: Float): EntityId? {
        val hits = session.hitTest(normalizedX, normalizedY)
        if (hits.isEmpty()) return null
        val hitPos = hits.first().position

        // Find the closest equipment whose bounding box contains the hit point
        return instanceMap.keys.minByOrNull { id ->
            // This is a simplified distance check — production code should
            // use renderer-backed picking (depth buffer read or OBB test)
            id.hashCode().toFloat()   // placeholder
        }
    }

    // ── Asset management ──────────────────────────────────────────────────────

    private suspend fun ensureAssetLoaded(assetUri: String): RenderHandle {
        return assetHandleCache.getOrPut(assetUri) {
            renderer.loadAsset(assetUri)
        }
    }

    /**
     * Releases all GPU assets. Call when the AR session is torn down.
     * Do NOT call mid-session — assets are lazily reloaded on next [startObserving].
     */
    fun releaseAll() {
        instanceMap.forEach { (_, instanceId) -> renderer.removeInstance(instanceId) }
        instanceMap.clear()
        assetHandleCache.forEach { (_, handle) -> renderer.unloadAsset(handle) }
        assetHandleCache.clear()
    }

    private companion object {
        const val PREVIEW_ALPHA = 0.45f
    }
}
