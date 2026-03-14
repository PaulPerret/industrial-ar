package com.industrialar.data.repository

import com.industrialar.data.source.local.ArDatabase
import com.industrialar.data.source.local.PlacedEquipmentEntity
import com.industrialar.data.source.remote.BimFileImporter
import com.industrialar.data.source.remote.CatalogueApiService
import com.industrialar.data.source.remote.toDomain
import com.industrialar.domain.model.EntityId
import com.industrialar.domain.model.EquipmentType
import com.industrialar.domain.repository.EquipmentCatalogueRepository
import com.industrialar.domain.repository.ImportProgress
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class EquipmentCatalogueRepositoryImpl @Inject constructor(
    private val api: CatalogueApiService,
    private val db: ArDatabase,
    private val importer: BimFileImporter,
) : EquipmentCatalogueRepository {

    private val moshi = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
    private val adapter = moshi.adapter(EquipmentType::class.java)

    // ── Observe ───────────────────────────────────────────────────────────────

    override fun observeAll(): Flow<List<EquipmentType>> =
        db.equipmentTypeDao()
            .observeAll()
            .map { entities -> entities.mapNotNull { it.toDomain() } }
            .onStart { syncRemoteSilently() }

    // ── Get by ID ─────────────────────────────────────────────────────────────

    override suspend fun getById(id: EntityId): EquipmentType? =
        db.equipmentTypeDao().getById(id.value)?.toDomain()

    // ── Search ────────────────────────────────────────────────────────────────

    override suspend fun search(query: String): List<EquipmentType> =
        db.equipmentTypeDao().search(query).mapNotNull { it.toDomain() }

    // ── BIM import ────────────────────────────────────────────────────────────

    override fun importFromFile(fileUri: String): Flow<ImportProgress> =
        importer.import(fileUri)

    // ── Remote sync ───────────────────────────────────────────────────────────

    override suspend fun syncRemote() {
        val dtos = api.listEquipment()
        val entities = dtos.map { dto ->
            val domain = dto.toDomain()
            PlacedEquipmentEntity(
                id = domain.id.value,
                name = domain.name,
                category = domain.category.name,
                assetUri = domain.assetUri,
                metaJson = adapter.toJson(domain),
            )
        }
        db.equipmentTypeDao().insertAll(entities)
    }

    // ── Private helpers ───────────────────────────────────────────────────────

    private suspend fun syncRemoteSilently() {
        try { syncRemote() } catch (_: Exception) { /* offline — use cached data */ }
    }

    private fun PlacedEquipmentEntity.toDomain(): EquipmentType? =
        runCatching { adapter.fromJson(metaJson) }.getOrNull()
}
