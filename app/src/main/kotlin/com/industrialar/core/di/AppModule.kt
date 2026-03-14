package com.industrialar.core.di

import android.content.Context
import com.industrialar.data.repository.EquipmentCatalogueRepositoryImpl
import com.industrialar.data.repository.SceneRepositoryImpl
import com.industrialar.data.source.remote.CatalogueApiService
import com.industrialar.domain.repository.EquipmentCatalogueRepository
import com.industrialar.domain.repository.SceneRepository
import com.industrialar.platform.openxr.XrRenderer
import com.industrialar.platform.openxr.XrSession
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import javax.inject.Singleton

// ─────────────────────────────────────────────────────────────────────────────
// Network
// ─────────────────────────────────────────────────────────────────────────────

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    @Provides
    @Singleton
    fun provideOkHttp(): OkHttpClient = OkHttpClient.Builder()
        .addInterceptor(
            HttpLoggingInterceptor().apply {
                level = HttpLoggingInterceptor.Level.BODY
            }
        )
        .build()

    @Provides
    @Singleton
    fun provideRetrofit(okHttp: OkHttpClient): Retrofit = Retrofit.Builder()
        .baseUrl("https://api.your-bim-backend.com/v1/")   // replace with real URL
        .client(okHttp)
        .addConverterFactory(MoshiConverterFactory.create())
        .build()

    @Provides
    @Singleton
    fun provideCatalogueApi(retrofit: Retrofit): CatalogueApiService =
        retrofit.create(CatalogueApiService::class.java)
}

// ─────────────────────────────────────────────────────────────────────────────
// Repository bindings (interface → implementation)
// ─────────────────────────────────────────────────────────────────────────────

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    @Singleton
    abstract fun bindEquipmentCatalogueRepository(
        impl: EquipmentCatalogueRepositoryImpl,
    ): EquipmentCatalogueRepository

    @Binds
    @Singleton
    abstract fun bindSceneRepository(
        impl: SceneRepositoryImpl,
    ): SceneRepository
}

// ─────────────────────────────────────────────────────────────────────────────
// Platform bindings — one module per product flavor
//
// The tablet flavor provides: ARCoreXrSession, FilamentXrRenderer
// The quest  flavor provides: QuestXrSession,  FilamentXrRenderer
//
// Each flavor's DI module is placed in its own flavor source set:
//   app/src/tablet/kotlin/com/industrialar/core/di/PlatformModule.kt
//   app/src/quest/kotlin/com/industrialar/core/di/PlatformModule.kt
//
// This file is the SHARED template — do not place in commonMain.
// ─────────────────────────────────────────────────────────────────────────────

// Example tablet flavor module (place in src/tablet/kotlin/...):
//
// @Module
// @InstallIn(SingletonComponent::class)
// abstract class PlatformModule {
//
//     @Binds @Singleton
//     abstract fun bindXrSession(impl: ARCoreXrSession): XrSession
//
//     @Binds @Singleton
//     abstract fun bindXrRenderer(impl: FilamentXrRenderer): XrRenderer
// }

// Example quest flavor module (place in src/quest/kotlin/...):
//
// @Module
// @InstallIn(SingletonComponent::class)
// abstract class PlatformModule {
//
//     @Binds @Singleton
//     abstract fun bindXrSession(impl: QuestXrSession): XrSession
//
//     @Binds @Singleton
//     abstract fun bindXrRenderer(impl: FilamentXrRenderer): XrRenderer
// }
