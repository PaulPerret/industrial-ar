package com.industrialar.platform.openxr

import com.industrialar.domain.model.Position3D
import com.industrialar.domain.model.Quaternion
import com.industrialar.domain.model.Transform
import kotlinx.coroutines.flow.Flow

// ─────────────────────────────────────────────────────────────────────────────
// Platform abstraction layer
//
// Both the ARCore (tablet) and Meta Quest implementations satisfy this contract.
// The rest of the application never imports anything from platform/arcore or
// platform/quest directly — only these interfaces.
// ─────────────────────────────────────────────────────────────────────────────

/** Tracking quality reported by the underlying XR runtime. */
enum class TrackingState {
    /** Actively tracking — transforms are reliable. */
    TRACKING,
    /** Temporarily lost — transforms may be stale. */
    PAUSED,
    /** Tracking has been permanently lost; user should re-initialise. */
    STOPPED,
}

/** A ray cast from the camera / controller into the world. */
data class HitResult(
    /** World-space position of the hit point. */
    val position: Position3D,
    /** Surface normal at the hit point. */
    val normal: Position3D,
    /** Confidence in [0, 1]; 1 = high confidence plane hit. */
    val confidence: Float,
)

/** Describes the current XR frame state provided by the runtime. */
data class XrFrameState(
    val cameraTransform: Transform,
    val trackingState: TrackingState,
    val timestampNs: Long,
)

/**
 * Minimal XR session abstraction.
 *
 * Implementations:
 *   - [com.industrialar.platform.arcore.ARCoreXrSession]  — for Android tablets
 *   - [com.industrialar.platform.quest.QuestXrSession]    — for Meta Quest via OpenXR
 */
interface XrSession {

    /** Lifecycle ─────────────────────────────────────────────────────────── */

    /** Called from Activity.onResume() / XR equivalent. */
    suspend fun resume()

    /** Called from Activity.onPause() / XR equivalent. */
    suspend fun pause()

    /** Release all native resources. Must be called exactly once. */
    fun destroy()

    /** Tracking ──────────────────────────────────────────────────────────── */

    /**
     * Hot flow of frame states. Emissions are tied to the display refresh rate
     * (typically 60 – 120 Hz). Collect on a dedicated dispatcher.
     */
    val frameFlow: Flow<XrFrameState>

    /** Current tracking quality. */
    val trackingState: TrackingState

    /** Input ─────────────────────────────────────────────────────────────── */

    /**
     * Performs a ray cast from the given screen/controller point against
     * detected planes. Returns an ordered list of hits (nearest first).
     *
     * @param normalizedX  Horizontal position in [0, 1] (tablet: touch; Quest: reticle)
     * @param normalizedY  Vertical position   in [0, 1]
     */
    suspend fun hitTest(normalizedX: Float, normalizedY: Float): List<HitResult>

    /** Plane detection ───────────────────────────────────────────────────── */

    /** All detected horizontal/vertical planes in world space. */
    val detectedPlanes: Flow<List<DetectedPlane>>
}

/** A flat surface detected by the underlying XR runtime. */
data class DetectedPlane(
    val id: String,
    val centerPose: Transform,
    val extentX: Float,   // metres
    val extentZ: Float,   // metres
    val orientation: PlaneOrientation,
)

enum class PlaneOrientation { HORIZONTAL_UP, HORIZONTAL_DOWN, VERTICAL }

// ─────────────────────────────────────────────────────────────────────────────
// Renderer abstraction
//
// Filament is used in both flavours.  This interface exists so the scene layer
// never touches Filament types directly, keeping 3D engine details swappable.
// ─────────────────────────────────────────────────────────────────────────────

/** Opaque handle to a loaded 3D asset in the renderer. */
@JvmInline value class RenderHandle(val id: Int)

/** The renderer interface the scene manager uses. */
interface XrRenderer {

    /**
     * Load a glTF asset from [assetUri] and return a stable handle.
     * Cached — calling with the same URI returns the cached handle.
     */
    suspend fun loadAsset(assetUri: String): RenderHandle

    /** Release a loaded asset and free GPU memory. */
    fun unloadAsset(handle: RenderHandle)

    /** Add an instance of [handle] at [transform]. Returns a scene-instance id. */
    fun addInstance(handle: RenderHandle, transform: Transform): Int

    /** Update the world transform of a scene instance. */
    fun updateTransform(instanceId: Int, transform: Transform)

    /** Set overall alpha [0, 1] — used to render preview ghosts. */
    fun setAlpha(instanceId: Int, alpha: Float)

    /** Remove a scene instance. The asset is not unloaded. */
    fun removeInstance(instanceId: Int)

    /** Toggle bounding box visualisation for an instance. */
    fun showBoundingBox(instanceId: Int, visible: Boolean)
}
