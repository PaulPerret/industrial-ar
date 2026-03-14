package com.industrialar.platform.quest

import com.industrialar.domain.model.Position3D
import com.industrialar.domain.model.Quaternion
import com.industrialar.domain.model.Scale3D
import com.industrialar.domain.model.Transform
import com.industrialar.platform.openxr.DetectedPlane
import com.industrialar.platform.openxr.HitResult
import com.industrialar.platform.openxr.PlaneOrientation
import com.industrialar.platform.openxr.TrackingState
import com.industrialar.platform.openxr.XrFrameState
import com.industrialar.platform.openxr.XrSession
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject

/**
 * Meta Quest implementation of [XrSession] using the OpenXR runtime.
 *
 * The Meta OpenXR Mobile SDK surfaces OpenXR 1.0 to Android apps via JNI.
 * This class acts as the Kotlin façade over the native OpenXR bridge.
 *
 * Setup requirements (add to your project):
 *   1. Add the Meta XR SDK AAR to `app/libs/`
 *   2. In AndroidManifest.xml add:
 *        <uses-feature android:name="android.hardware.vr.headtracking" android:required="true"/>
 *        <uses-feature android:name="com.oculus.feature.PASSTHROUGH" android:required="false"/>
 *   3. Set intent filter category to com.oculus.intent.category.VR_APPLICATION
 *
 * Controller input:
 *   The Quest controllers expose a primary ray (aim pose) through OpenXR's
 *   XR_EXT_hand_interaction extension. [hitTest] maps the aim ray onto
 *   scene geometry via the [QuestOpenXrBridge] JNI layer.
 *
 * Passthrough:
 *   Mixed-reality passthrough (seeing the real world through the headset) is
 *   enabled by default via XR_FB_passthrough. Disable via [setPassthroughEnabled].
 */
class QuestXrSession @Inject constructor(
    private val bridge: QuestOpenXrBridge,
) : XrSession {

    // ── Frame stream ──────────────────────────────────────────────────────────

    private val _frameFlow = MutableSharedFlow<XrFrameState>(
        replay = 1,
        extraBufferCapacity = 4,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    override val frameFlow: Flow<XrFrameState> = _frameFlow.asSharedFlow()

    // ── Tracking ──────────────────────────────────────────────────────────────

    private val _trackingState = MutableStateFlow(TrackingState.PAUSED)
    override val trackingState: TrackingState get() = _trackingState.value

    // ── Planes ────────────────────────────────────────────────────────────────

    private val _planes = MutableStateFlow<List<DetectedPlane>>(emptyList())
    override val detectedPlanes: Flow<List<DetectedPlane>> = _planes.asStateFlow()

    // ── Lifecycle ─────────────────────────────────────────────────────────────

    override suspend fun resume() {
        bridge.beginSession()
        _trackingState.value = TrackingState.PAUSED
    }

    override suspend fun pause() {
        bridge.pauseSession()
        _trackingState.value = TrackingState.PAUSED
    }

    override fun destroy() {
        bridge.endSession()
    }

    // ── Hit testing ───────────────────────────────────────────────────────────

    /**
     * Projects the dominant controller's aim ray into scene geometry.
     * normalizedX / normalizedY represent the reticle position in the headset
     * view (centre = 0.5, 0.5 for the crosshair).
     */
    override suspend fun hitTest(normalizedX: Float, normalizedY: Float): List<HitResult> =
        bridge.raycastFromController(normalizedX, normalizedY).map { native ->
            HitResult(
                position   = Position3D(native.px, native.py, native.pz),
                normal     = Position3D(native.nx, native.ny, native.nz),
                confidence = native.confidence,
            )
        }

    // ── Frame processing ──────────────────────────────────────────────────────

    /**
     * Drive from your OpenXR render loop — equivalent to xrWaitFrame / xrBeginFrame.
     * Call once per vsync.
     */
    fun processFrame(nativeFrameState: NativeFrameState) {
        val newTracking = if (nativeFrameState.isTracking)
            TrackingState.TRACKING else TrackingState.PAUSED
        _trackingState.value = newTracking

        _frameFlow.tryEmit(
            XrFrameState(
                cameraTransform = Transform(
                    position = Position3D(
                        nativeFrameState.headPx,
                        nativeFrameState.headPy,
                        nativeFrameState.headPz,
                    ),
                    rotation = Quaternion(
                        nativeFrameState.headRx,
                        nativeFrameState.headRy,
                        nativeFrameState.headRz,
                        nativeFrameState.headRw,
                    ),
                    scale = Scale3D.ONE,
                ),
                trackingState = newTracking,
                timestampNs = nativeFrameState.timestampNs,
            )
        )

        // Update detected planes from scene understanding
        _planes.value = bridge.getDetectedPlanes().map { np ->
            DetectedPlane(
                id = np.id,
                centerPose = Transform(
                    position = Position3D(np.px, np.py, np.pz),
                    rotation = Quaternion(np.rx, np.ry, np.rz, np.rw),
                ),
                extentX = np.extentX,
                extentZ = np.extentZ,
                orientation = PlaneOrientation.HORIZONTAL_UP,   // refine from np.type
            )
        }
    }

    // ── Passthrough ───────────────────────────────────────────────────────────

    /** Toggle XR_FB_passthrough (mixed reality mode). Default: enabled. */
    fun setPassthroughEnabled(enabled: Boolean) {
        bridge.setPassthrough(enabled)
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// JNI bridge interface — implemented in native code (C++ OpenXR calls)
// ─────────────────────────────────────────────────────────────────────────────

/**
 * Thin Kotlin interface over the JNI layer in `app/src/main/cpp/openxr_bridge.cpp`.
 * Each method maps directly to a native function; parameters are primitive types
 * to avoid JNI overhead from object marshalling.
 */
interface QuestOpenXrBridge {
    fun beginSession()
    fun pauseSession()
    fun endSession()
    fun raycastFromController(normalizedX: Float, normalizedY: Float): List<NativeHitResult>
    fun getDetectedPlanes(): List<NativePlane>
    fun setPassthrough(enabled: Boolean)
}

// ── Native data carriers ──────────────────────────────────────────────────────

/** Direct mapping of the C++ XrVector3f hit result. */
data class NativeHitResult(
    val px: Float, val py: Float, val pz: Float,    // position
    val nx: Float, val ny: Float, val nz: Float,    // normal
    val confidence: Float,
)

/** Direct mapping of the C++ plane descriptor from scene understanding. */
data class NativePlane(
    val id: String,
    val px: Float, val py: Float, val pz: Float,    // center position
    val rx: Float, val ry: Float, val rz: Float, val rw: Float,  // orientation quaternion
    val extentX: Float,
    val extentZ: Float,
    val type: Int,   // 0=horizontal, 1=vertical
)

/** Snapshot of one OpenXR frame state (from xrWaitFrame). */
data class NativeFrameState(
    val isTracking: Boolean,
    val headPx: Float, val headPy: Float, val headPz: Float,
    val headRx: Float, val headRy: Float, val headRz: Float, val headRw: Float,
    val timestampNs: Long,
)
