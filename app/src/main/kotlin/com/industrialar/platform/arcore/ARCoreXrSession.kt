package com.industrialar.platform.arcore

import android.content.Context
import com.google.ar.core.ArCoreApk
import com.google.ar.core.Camera
import com.google.ar.core.Config
import com.google.ar.core.Frame
import com.google.ar.core.Plane
import com.google.ar.core.Session
import com.google.ar.core.TrackingState as ARCoreTrackingState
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
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject

/**
 * ARCore-backed implementation of [XrSession] for Android tablets.
 *
 * Ownership contract:
 *   - Create once per Activity lifecycle.
 *   - Call [resume] / [pause] in the matching Activity callbacks.
 *   - The ARCore [Session] is created lazily on first [resume].
 *   - [processFrame] must be driven by a GLSurfaceView / Choreographer callback
 *     at display refresh rate — typically wired up in [ARCoreRendererBridge].
 */
class ARCoreXrSession @Inject constructor(
    @ApplicationContext private val context: Context,
) : XrSession {

    private var arSession: Session? = null

    // ── Frame stream ──────────────────────────────────────────────────────────

    private val _frameFlow = MutableSharedFlow<XrFrameState>(
        replay = 1,
        extraBufferCapacity = 4,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    override val frameFlow: Flow<XrFrameState> = _frameFlow.asSharedFlow()

    // ── Tracking state ────────────────────────────────────────────────────────

    private val _trackingStateFlow = MutableStateFlow(TrackingState.PAUSED)
    override val trackingState: TrackingState get() = _trackingStateFlow.value

    // ── Planes ────────────────────────────────────────────────────────────────

    private val _planes = MutableStateFlow<List<DetectedPlane>>(emptyList())
    override val detectedPlanes: Flow<List<DetectedPlane>> = _planes.asStateFlow()

    // ── Lifecycle ─────────────────────────────────────────────────────────────

    override suspend fun resume() {
        if (arSession == null) {
            arSession = createConfiguredSession()
        }
        arSession?.resume()
        _trackingStateFlow.value = TrackingState.PAUSED   // will update on next frame
    }

    override suspend fun pause() {
        arSession?.pause()
        _trackingStateFlow.value = TrackingState.PAUSED
    }

    override fun destroy() {
        arSession?.close()
        arSession = null
    }

    // ── Hit testing ───────────────────────────────────────────────────────────

    /**
     * Performs an ARCore hit test against detected planes.
     * Must be called on the GL thread while a frame is in scope.
     */
    override suspend fun hitTest(normalizedX: Float, normalizedY: Float): List<HitResult> {
        val session = arSession ?: return emptyList()
        val frame = session.update()   // gets the latest frame

        // ARCore hit-test accepts pixel coordinates — convert from normalised
        val displayRotation = context.display?.rotation ?: 0
        // NOTE: in production code obtain display width/height from the Surface
        val pixelX = normalizedX * 1080f   // placeholder; inject real dimensions
        val pixelY = normalizedY * 1920f

        return frame.hitTest(pixelX, pixelY).mapNotNull { hit ->
            val pose = hit.hitPose
            HitResult(
                position = Position3D(pose.tx(), pose.ty(), pose.tz()),
                normal   = Position3D(pose.xAxis[0], pose.yAxis[1], pose.zAxis[2]),
                confidence = if (hit.trackable is Plane) 1f else 0.5f,
            )
        }
    }

    // ── Frame processing (called by GL surface renderer) ─────────────────────

    /**
     * Processes one ARCore frame. Call this from your SurfaceView's
     * onDrawFrame callback (on the GL thread).
     */
    fun processFrame() {
        val session = arSession ?: return

        val frame: Frame = try {
            session.update()
        } catch (e: Exception) {
            return
        }

        val camera: Camera = frame.camera
        val pose = camera.pose

        val newState = camera.trackingState.toAppTrackingState()
        _trackingStateFlow.value = newState

        val frameState = XrFrameState(
            cameraTransform = Transform(
                position = Position3D(pose.tx(), pose.ty(), pose.tz()),
                rotation = Quaternion(
                    pose.qx(), pose.qy(), pose.qz(), pose.qw()
                ),
                scale = Scale3D.ONE,
            ),
            trackingState = newState,
            timestampNs = frame.timestamp,
        )
        _frameFlow.tryEmit(frameState)

        // Update detected planes
        _planes.value = session.getAllTrackables(Plane::class.java)
            .filter { it.trackingState == ARCoreTrackingState.TRACKING }
            .map { plane -> plane.toDetectedPlane() }
    }

    // ── Private helpers ───────────────────────────────────────────────────────

    private fun createConfiguredSession(): Session {
        val session = Session(context)
        val config = Config(session).apply {
            planeFindingMode = Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL
            lightEstimationMode = Config.LightEstimationMode.ENVIRONMENTAL_HDR
            depthMode = if (session.isDepthModeSupported(Config.DepthMode.AUTOMATIC))
                Config.DepthMode.AUTOMATIC else Config.DepthMode.DISABLED
            updateMode = Config.UpdateMode.LATEST_CAMERA_IMAGE
        }
        session.configure(config)
        return session
    }

    private fun ARCoreTrackingState.toAppTrackingState() = when (this) {
        ARCoreTrackingState.TRACKING  -> TrackingState.TRACKING
        ARCoreTrackingState.PAUSED    -> TrackingState.PAUSED
        ARCoreTrackingState.STOPPED   -> TrackingState.STOPPED
    }

    private fun Plane.toDetectedPlane(): DetectedPlane {
        val pose = centerPose
        return DetectedPlane(
            id = hashCode().toString(),
            centerPose = Transform(
                position = Position3D(pose.tx(), pose.ty(), pose.tz()),
                rotation = Quaternion(pose.qx(), pose.qy(), pose.qz(), pose.qw()),
            ),
            extentX = extentX,
            extentZ = extentZ,
            orientation = when (type) {
                Plane.Type.HORIZONTAL_UPWARD_FACING   -> PlaneOrientation.HORIZONTAL_UP
                Plane.Type.HORIZONTAL_DOWNWARD_FACING -> PlaneOrientation.HORIZONTAL_DOWN
                Plane.Type.VERTICAL                   -> PlaneOrientation.VERTICAL
                else                                  -> PlaneOrientation.HORIZONTAL_UP
            },
        )
    }
}
