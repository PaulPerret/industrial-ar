package com.industrialar

import android.app.Application
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.industrialar.platform.openxr.TrackingState
import com.industrialar.presentation.viewmodel.ArViewModel
import com.industrialar.presentation.viewmodel.PlacementMode
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.launch

// ─────────────────────────────────────────────────────────────────────────────
// Application
// ─────────────────────────────────────────────────────────────────────────────

@HiltAndroidApp
class IndustrialArApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // Global initialisation (crash reporting, analytics, etc.) goes here
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Main Activity
// ─────────────────────────────────────────────────────────────────────────────

/**
 * Single-activity architecture.
 *
 * The activity owns the XR surface (GLSurfaceView for tablets, or the Quest's
 * native window). Everything else is delegated to Fragments + ViewModels.
 *
 * Fragment back stack:
 *   ArViewerFragment   — main AR surface + HUD overlay
 *   └── CataloguePanelFragment  — slides in from bottom/side
 *   └── AnnotationDialogFragment
 *   └── SaveSceneDialogFragment
 *   └── SceneListFragment
 */
@AndroidEntryPointand
class MainActivity : AppCompatActivity() {

    private val viewModel: ArViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Keep screen on — industrial AR sessions can be long
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        setContentView(R.layout.activity_main)

        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction()
                .replace(R.id.fragment_container, ArViewerFragment())
                .commit()
        }

        observeState()
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch { viewModel.onActivityResumed() }
    }

    override fun onPause() {
        super.onPause()
        lifecycleScope.launch { viewModel.onActivityPaused() }
    }

    private fun observeState() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect { state ->
                    // Global state handlers — e.g. show system-level tracking lost dialog
                    if (state.trackingState == TrackingState.STOPPED) {
                        showTrackingLostDialog()
                    }
                }
            }
        }
    }

    private fun showTrackingLostDialog() {
        // Show a non-dismissable dialog asking the user to slowly pan the camera
        // to rebuild the spatial map.
    }
}

// Extension so the ViewModel can hook into Activity lifecycle
// without knowing about Android (these are called from MainActivity)
fun ArViewModel.onActivityResumed() { /* forward to XrSession.resume() via a use case */ }
fun ArViewModel.onActivityPaused()  { /* forward to XrSession.pause() via a use case  */ }

// Stub fragment reference (real implementation in ArViewerFragment.kt)
class ArViewerFragment : androidx.fragment.app.Fragment()
