package com.industrialar.data.source.remote

import com.industrialar.domain.model.BoundingBox
import com.industrialar.domain.model.EntityId
import com.industrialar.domain.model.EquipmentCategory
import com.industrialar.domain.model.EquipmentType
import com.industrialar.domain.model.Position3D
import com.industrialar.domain.repository.ImportProgress
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query
import java.io.File

// ─────────────────────────────────────────────────────────────────────────────
// Remote API
// ─────────────────────────────────────────────────────────────────────────────

interface CatalogueApiService {

    @GET("equipment")
    suspend fun listEquipment(): List<EquipmentTypeDto>

    @GET("equipment/{id}")
    suspend fun getEquipment(@Path("id") id: String): EquipmentTypeDto

    @GET("equipment/search")
    suspend fun searchEquipment(@Query("q") query: String): List<EquipmentTypeDto>
}

// ─────────────────────────────────────────────────────────────────────────────
// DTO — what the API returns
// ─────────────────────────────────────────────────────────────────────────────

@JsonClass(generateAdapter = true)
data class EquipmentTypeDto(
    val id: String,
    val name: String,
    val category: String,
    val manufacturer: String,
    @Json(name = "model_number") val modelNumber: String,
    @Json(name = "asset_url") val assetUrl: String,
    @Json(name = "thumbnail_url") val thumbnailUrl: String?,
    val specifications: Map<String, String> = emptyMap(),
    @Json(name = "bounding_box") val boundingBox: BoundingBoxDto,
)

@JsonClass(generateAdapter = true)
data class BoundingBoxDto(
    @Json(name = "min_x") val minX: Float,
    @Json(name = "min_y") val minY: Float,
    @Json(name = "min_z") val minZ: Float,
    @Json(name = "max_x") val maxX: Float,
    @Json(name = "max_y") val maxY: Float,
    @Json(name = "max_z") val maxZ: Float,
)

fun EquipmentTypeDto.toDomain(): EquipmentType = EquipmentType(
    id = EntityId(id),
    name = name,
    category = EquipmentCategory.entries.firstOrNull { it.name == category.uppercase() }
        ?: EquipmentCategory.OTHER,
    manufacturer = manufacturer,
    modelNumber = modelNumber,
    assetUri = assetUrl,
    thumbnailUri = thumbnailUrl,
    specifications = specifications,
    boundingBox = BoundingBox(
        min = Position3D(boundingBox.minX, boundingBox.minY, boundingBox.minZ),
        max = Position3D(boundingBox.maxX, boundingBox.maxY, boundingBox.maxZ),
    ),
)

// ─────────────────────────────────────────────────────────────────────────────
// BIM / CAD file importer
//
// Supported formats:
//   • IFC (Industry Foundation Classes) — via IfcOpenShell JNI or server-side conversion
//   • STEP (.stp / .step)              — converted to glTF via Open CASCADE JNI
//   • glTF / GLB                       — loaded directly by Filament
//   • OBJ                              — converted at runtime by a lightweight parser
//
// The importer converts everything to glTF 2.0 (the internal format) and
// emits progress updates so the UI can show a progress bar.
// ─────────────────────────────────────────────────────────────────────────────

/**
 * Parses a BIM/CAD file and produces a list of [EquipmentType] entries
 * (one per logical assembly in the source file).
 *
 * This is intentionally a thin shell — real IFC/STEP parsing requires
 * native code (IfcOpenShell, Open CASCADE). The extension point is the
 * [parseNative] function below.
 */
class BimFileImporter {

    fun import(fileUri: String): Flow<ImportProgress> = flow {
        emit(ImportProgress(0f, "Opening file…"))

        val file = File(fileUri)
        if (!file.exists()) {
            emit(ImportProgress(0f, "File not found", error = IllegalArgumentException("File not found: $fileUri")))
            return@flow
        }

        val extension = file.extension.lowercase()
        emit(ImportProgress(0.1f, "Detected format: $extension"))

        val types: List<EquipmentType> = when (extension) {
            "gltf", "glb" -> {
                emit(ImportProgress(0.5f, "Loading glTF asset…"))
                parseGltf(file)
            }
            "ifc" -> {
                emit(ImportProgress(0.2f, "Parsing IFC schema…"))
                parseIfc(file) { progress ->
                    emit(ImportProgress(0.2f + progress * 0.6f, "Parsing IFC…"))
                }
            }
            "stp", "step" -> {
                emit(ImportProgress(0.2f, "Parsing STEP file…"))
                parseStep(file) { progress ->
                    emit(ImportProgress(0.2f + progress * 0.6f, "Converting STEP → glTF…"))
                }
            }
            "obj" -> {
                emit(ImportProgress(0.5f, "Parsing OBJ…"))
                parseObj(file)
            }
            else -> {
                emit(ImportProgress(0f, "Unsupported format: $extension",
                    error = UnsupportedOperationException("Format .$extension is not supported")))
                return@flow
            }
        }

        emit(ImportProgress(1f, "Import complete", importedCount = types.size))
    }

    // ── Format-specific parsers ───────────────────────────────────────────────

    /**
     * glTF / GLB: Filament can load these directly; we just need to
     * extract metadata (name, bounding box) from the JSON manifest.
     */
    private fun parseGltf(file: File): List<EquipmentType> {
        // Production: read glTF JSON, extract scene nodes with KHR_xmp_json_ld
        // metadata (manufacturer, model, etc.) and Filament's asset bounds API.
        return listOf(placeholderEquipmentType(file.nameWithoutExtension, file.toURI().toString()))
    }

    /**
     * IFC: Requires IfcOpenShell (via JNI) or an off-device conversion service.
     * Call System.loadLibrary("ifcopenshell") in the companion object if using JNI.
     */
    private suspend fun parseIfc(
        file: File,
        onProgress: suspend (Float) -> Unit,
    ): List<EquipmentType> {
        // Delegate to native: val result = IfcOpenShellBridge.parse(file.path)
        // For now return placeholder
        onProgress(1f)
        return listOf(placeholderEquipmentType(file.nameWithoutExtension, file.toURI().toString()))
    }

    /** STEP: Requires Open CASCADE (via JNI) for parsing + glTF export. */
    private suspend fun parseStep(
        file: File,
        onProgress: suspend (Float) -> Unit,
    ): List<EquipmentType> {
        onProgress(1f)
        return listOf(placeholderEquipmentType(file.nameWithoutExtension, file.toURI().toString()))
    }

    /** OBJ: Simple wavefront parser — no dependencies. */
    private fun parseObj(file: File): List<EquipmentType> {
        // Compute AABB from vertex data in the .obj file
        var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE; var minZ = Float.MAX_VALUE
        var maxX = Float.MIN_VALUE; var maxY = Float.MIN_VALUE; var maxZ = Float.MIN_VALUE

        file.forEachLine { line ->
            if (line.startsWith("v ")) {
                val parts = line.split(" ")
                if (parts.size >= 4) {
                    val x = parts[1].toFloatOrNull() ?: return@forEachLine
                    val y = parts[2].toFloatOrNull() ?: return@forEachLine
                    val z = parts[3].toFloatOrNull() ?: return@forEachLine
                    if (x < minX) minX = x; if (x > maxX) maxX = x
                    if (y < minY) minY = y; if (y > maxY) maxY = y
                    if (z < minZ) minZ = z; if (z > maxZ) maxZ = z
                }
            }
        }

        return listOf(
            EquipmentType(
                id = EntityId.new(),
                name = file.nameWithoutExtension,
                category = EquipmentCategory.OTHER,
                manufacturer = "Imported",
                modelNumber = "OBJ",
                assetUri = file.toURI().toString(),
                boundingBox = BoundingBox(
                    min = Position3D(minX, minY, minZ),
                    max = Position3D(maxX, maxY, maxZ),
                ),
            )
        )
    }

    private fun placeholderEquipmentType(name: String, uri: String) = EquipmentType(
        id = EntityId.new(),
        name = name,
        category = EquipmentCategory.OTHER,
        manufacturer = "Imported",
        modelNumber = "Unknown",
        assetUri = uri,
        boundingBox = BoundingBox(
            min = Position3D(-0.5f, 0f, -0.5f),
            max = Position3D(0.5f, 1f, 0.5f),
        ),
    )
}
