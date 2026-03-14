package com.industrialar.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.industrialar.domain.model.Annotation
import com.industrialar.domain.model.ArSceneSnapshot
import com.industrialar.domain.model.EntityId
import com.industrialar.domain.model.EquipmentType
import com.industrialar.domain.model.PlacedEquipment
import com.industrialar.domain.model.Position3D
import com.industrialar.domain.model.Transform
import com.industrialar.domain.usecase.AddAnnotationUseCase
import com.industrialar.domain.usecase.BeginEquipmentPlacementUseCase
import com.industrialar.domain.usecase.CancelPlacementUseCase
import com.industrialar.domain.usecase.ClashResult
import com.industrialar.domain.usecase.ConfirmPlacementUseCase
import com.industrialar.domain.usecase.DetectClashesUseCase
import com.industrialar.domain.usecase.ImportBimFileUseCase
import com.industrialar.domain.usecase.LoadSceneUseCase
import com.industrialar.domain.usecase.LockEquipmentUseCase
import com.industrialar.domain.usecase.MeasureDistanceUseCase
import com.industrialar.domain.usecase.MoveEquipmentUseCase
import com.industrialar.domain.usecase.ObserveEquipmentCatalogueUseCase
import com.industrialar.domain.usecase.ObserveScenesUseCase
import com.industrialar.domain.usecase.RemoveAnnotationUseCase
import com.industrialar.domain.usecase.RemoveEquipmentUseCase
import com.industrialar.domain.usecase.SaveSceneUseCase
import com.industrialar.domain.usecase.SearchEquipmentCatalogueUseCase
import com.industrialar.domain.usecase.UpdatePreviewTransformUseCase
import com.industrialar.platform.openxr.TrackingState
import com.industrialar.platform.openxr.XrSession
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

// ─────────────────────────────────────────────────────────────────────────────
// UI State
// ─────────────────────────────────────────────────────────────────────────────

sealed class PlacementMode {
    /** No active placement; the user can select existing equipment. */
    object Idle : PlacementMode()
    /** Dragging to position a new piece of equipment (preview ghost visible). */
    data class Placing(val previewId: EntityId, val equipmentType: EquipmentType) : PlacementMode()
    /** An existing piece of equipment is selected. */
    data class Selected(val equipmentId: EntityId) : PlacementMode()
    /** The user is measuring — tapping places measurement points. */
    data class Measuring(val attachToId: EntityId, val pointA: Position3D?) : PlacementMode()
}

data class ArUiState(
    val placementMode: PlacementMode = PlacementMode.Idle,
    val trackingState: TrackingState = TrackingState.PAUSED,
    val placedEquipment: List<PlacedEquipment> = emptyList(),
    val clashes: List<ClashResult> = emptyList(),
    val error: String? = null,
    val isSaving: Boolean = false,
    val importProgress: Float? = null,   // null = not importing; 0..1 = in progress
)

data class CatalogueUiState(
    val items: List<EquipmentType> = emptyList(),
    val query: String = "",
    val isLoading: Boolean = true,
)

data class SceneListUiState(
    val snapshots: List<ArSceneSnapshot> = emptyList(),
)

// ─────────────────────────────────────────────────────────────────────────────
// ViewModel
// ─────────────────────────────────────────────────────────────────────────────

@HiltViewModel
class ArViewModel @Inject constructor(
    // XR session (injected by Hilt; implementation differs per product flavor)
    private val xrSession: XrSession,

    // Use cases
    private val beginPlacement: BeginEquipmentPlacementUseCase,
    private val updatePreviewTransform: UpdatePreviewTransformUseCase,
    private val confirmPlacement: ConfirmPlacementUseCase,
    private val cancelPlacement: CancelPlacementUseCase,
    private val moveEquipment: MoveEquipmentUseCase,
    private val lockEquipment: LockEquipmentUseCase,
    private val removeEquipment: RemoveEquipmentUseCase,
    private val addAnnotation: AddAnnotationUseCase,
    private val removeAnnotation: RemoveAnnotationUseCase,
    private val measureDistance: MeasureDistanceUseCase,
    private val searchCatalogue: SearchEquipmentCatalogueUseCase,
    private val observeCatalogue: ObserveEquipmentCatalogueUseCase,
    private val importBimFile: ImportBimFileUseCase,
    private val saveScene: SaveSceneUseCase,
    private val loadScene: LoadSceneUseCase,
    private val observeScenes: ObserveScenesUseCase,
    private val detectClashes: DetectClashesUseCase,
) : ViewModel() {

    // ── AR state ──────────────────────────────────────────────────────────────

    private val _uiState = MutableStateFlow(ArUiState())
    val uiState: StateFlow<ArUiState> = _uiState.asStateFlow()

    // ── Catalogue state ───────────────────────────────────────────────────────

    private val _catalogueState = MutableStateFlow(CatalogueUiState())
    val catalogueState: StateFlow<CatalogueUiState> = _catalogueState.asStateFlow()

    // ── Scene list state ──────────────────────────────────────────────────────

    val sceneListState: StateFlow<SceneListUiState> = observeScenes()
        .onEach { }   // no-op; stateIn handles it
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = SceneListUiState(),
        )
        .let { flow ->
            // Wrap into our UI model
            val wrapped = MutableStateFlow(SceneListUiState())
            observeScenes()
                .onEach { wrapped.value = SceneListUiState(it) }
                .launchIn(viewModelScope)
            wrapped
        }

    // ── Init ──────────────────────────────────────────────────────────────────

    init {
        observeTrackingState()
        observeCatalogueItems()
        observeClashes()
    }

    private fun observeTrackingState() {
        xrSession.frameFlow
            .onEach { frame ->
                _uiState.update { it.copy(trackingState = frame.trackingState) }
            }
            .launchIn(viewModelScope)
    }

    private fun observeCatalogueItems() {
        observeCatalogue()
            .onEach { items ->
                _catalogueState.update { it.copy(items = items, isLoading = false) }
            }
            .catch { e -> setError("Failed to load catalogue: ${e.message}") }
            .launchIn(viewModelScope)
    }

    private fun observeClashes() {
        detectClashes()
            .onEach { clashes -> _uiState.update { it.copy(clashes = clashes) } }
            .launchIn(viewModelScope)
    }

    // ── Equipment placement ───────────────────────────────────────────────────

    fun onEquipmentSelected(equipmentType: EquipmentType, initialTransform: Transform) {
        viewModelScope.launch {
            runCatching {
                val placed = beginPlacement(equipmentType, initialTransform)
                _uiState.update { state ->
                    state.copy(placementMode = PlacementMode.Placing(placed.id, equipmentType))
                }
            }.onFailure { e -> setError(e.message) }
        }
    }

    /** Called every frame while dragging a preview to a new position. */
    fun onPreviewMoved(newTransform: Transform) {
        val mode = _uiState.value.placementMode as? PlacementMode.Placing ?: return
        viewModelScope.launch {
            runCatching { updatePreviewTransform(mode.previewId, newTransform) }
                .onFailure { e -> setError(e.message) }
        }
    }

    fun onPlacementConfirmed() {
        val mode = _uiState.value.placementMode as? PlacementMode.Placing ?: return
        viewModelScope.launch {
            runCatching {
                confirmPlacement(mode.previewId)
                _uiState.update { it.copy(placementMode = PlacementMode.Idle) }
            }.onFailure { e -> setError(e.message) }
        }
    }

    fun onPlacementCancelled() {
        val mode = _uiState.value.placementMode as? PlacementMode.Placing ?: return
        viewModelScope.launch {
            runCatching {
                cancelPlacement(mode.previewId)
                _uiState.update { it.copy(placementMode = PlacementMode.Idle) }
            }.onFailure { e -> setError(e.message) }
        }
    }

    fun onEquipmentTapped(id: EntityId) {
        _uiState.update { it.copy(placementMode = PlacementMode.Selected(id)) }
    }

    fun onSelectionCleared() {
        _uiState.update { it.copy(placementMode = PlacementMode.Idle) }
    }

    fun onMoveRequested(id: EntityId, newTransform: Transform) {
        viewModelScope.launch {
            runCatching { moveEquipment(id, newTransform) }
                .onFailure { e -> setError(e.message) }
        }
    }

    fun onLockRequested(id: EntityId) {
        viewModelScope.launch {
            runCatching { lockEquipment(id) }
                .onFailure { e -> setError(e.message) }
        }
    }

    fun onRemoveRequested(id: EntityId) {
        viewModelScope.launch {
            runCatching {
                removeEquipment(id)
                _uiState.update { it.copy(placementMode = PlacementMode.Idle) }
            }.onFailure { e -> setError(e.message) }
        }
    }

    // ── Annotations ───────────────────────────────────────────────────────────

    fun onAddTextLabel(equipmentId: EntityId, text: String, offset: Position3D) {
        viewModelScope.launch {
            val annotation = Annotation.TextLabel(
                id = EntityId.new(),
                attachedTo = equipmentId,
                text = text,
                offsetFromParent = offset,
            )
            runCatching { addAnnotation(equipmentId, annotation) }
                .onFailure { e -> setError(e.message) }
        }
    }

    fun onRemoveAnnotation(equipmentId: EntityId, annotationId: EntityId) {
        viewModelScope.launch {
            runCatching { removeAnnotation(equipmentId, annotationId) }
                .onFailure { e -> setError(e.message) }
        }
    }

    // ── Measurement mode ──────────────────────────────────────────────────────

    fun onStartMeasurement(attachToId: EntityId) {
        _uiState.update {
            it.copy(placementMode = PlacementMode.Measuring(attachToId, null))
        }
    }

    fun onMeasurementPointTapped(worldPosition: Position3D) {
        val mode = _uiState.value.placementMode as? PlacementMode.Measuring ?: return
        if (mode.pointA == null) {
            _uiState.update { it.copy(placementMode = mode.copy(pointA = worldPosition)) }
        } else {
            // Both points collected — create measurement
            viewModelScope.launch {
                runCatching {
                    measureDistance(mode.attachToId, mode.pointA, worldPosition)
                    _uiState.update { it.copy(placementMode = PlacementMode.Idle) }
                }.onFailure { e -> setError(e.message) }
            }
        }
    }

    // ── Catalogue ─────────────────────────────────────────────────────────────

    fun onCatalogueSearchChanged(query: String) {
        _catalogueState.update { it.copy(query = query) }
        viewModelScope.launch {
            val results = searchCatalogue(query)
            _catalogueState.update { it.copy(items = results) }
        }
    }

    // ── BIM / CAD import ──────────────────────────────────────────────────────

    fun onImportFile(fileUri: String) {
        viewModelScope.launch {
            importBimFile(fileUri)
                .collect { progress ->
                    when {
                        progress.hasFailed   -> {
                            setError("Import failed: ${progress.error?.message}")
                            _uiState.update { it.copy(importProgress = null) }
                        }
                        progress.isComplete  -> _uiState.update { it.copy(importProgress = null) }
                        else                 -> _uiState.update { it.copy(importProgress = progress.fraction) }
                    }
                }
        }
    }

    // ── Scene persistence ─────────────────────────────────────────────────────

    fun onSaveScene(name: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            runCatching { saveScene(name) }
                .onFailure { e -> setError(e.message) }
            _uiState.update { it.copy(isSaving = false) }
        }
    }

    fun onLoadScene(snapshotId: EntityId) {
        viewModelScope.launch {
            runCatching {
                loadScene(snapshotId)
                _uiState.update { it.copy(placementMode = PlacementMode.Idle) }
            }.onFailure { e -> setError(e.message) }
        }
    }

    // ── Error handling ────────────────────────────────────────────────────────

    fun onErrorDismissed() {
        _uiState.update { it.copy(error = null) }
    }

    private fun setError(message: String?) {
        _uiState.update { it.copy(error = message ?: "An unknown error occurred") }
    }
}
