object Versions {
    const val kotlin = "1.9.24"
    const val agp = "8.3.2"
    const val compileSdk = 34
    const val minSdk = 29          // OpenXR + ARCore floor
    const val targetSdk = 34

    // AndroidX
    const val coreKtx = "1.12.0"
    const val appcompat = "1.6.1"
    const val lifecycle = "2.7.0"
    const val activityKtx = "1.8.2"
    const val fragmentKtx = "1.6.2"
    const val constraintLayout = "2.1.4"
    const val material = "1.12.0"

    // Compose (optional UI layer)
    const val compose = "2024.02.00"

    // AR / XR
    const val arcore = "1.48.0"
    const val openxr = "1.0.34"           // Khronos OpenXR loader
    const val sceneview = "2.3.3"          // SceneView wraps Filament + ARCore

    // 3D rendering
    const val filament = "1.70.0"

    // Coroutines
    const val coroutines = "1.7.3"

    // DI
    const val hilt = "2.51.1"

    // Serialization / IO
    const val moshi = "1.15.1"
    const val okhttp = "4.12.0"
    const val retrofit = "2.9.0"

    // glTF
    const val filamentGltfio = "1.70.0"

    // Room (local caching of placed equipment)
    const val room = "2.6.1"

    // Testing
    const val junit = "4.13.2"
    const val mockk = "1.13.9"
    const val turbine = "1.0.0"
    const val coroutinesTest = "1.7.3"
}

object Deps {
    // Core
    val coreKtx          = "androidx.core:core-ktx:${Versions.coreKtx}"
    val appcompat        = "androidx.appcompat:appcompat:${Versions.appcompat}"
    val activityKtx      = "androidx.activity:activity-ktx:${Versions.activityKtx}"
    val fragmentKtx      = "androidx.fragment:fragment-ktx:${Versions.fragmentKtx}"
    val constraintLayout = "androidx.constraintlayout:constraintlayout:${Versions.constraintLayout}"
    val material        = "com.google.android.material:material:${Versions.material}"

    // Lifecycle
    val lifecycleViewModel = "androidx.lifecycle:lifecycle-viewmodel-ktx:${Versions.lifecycle}"
    val lifecycleRuntime   = "androidx.lifecycle:lifecycle-runtime-ktx:${Versions.lifecycle}"

    // Compose BOM
    val composeBom     = "androidx.compose:compose-bom:${Versions.compose}"
    val composeUi      = "androidx.compose.ui:ui"
    val composeMaterial3 = "androidx.compose.material3:material3"
    val composePreview = "androidx.compose.ui:ui-tooling-preview"

    // AR / XR
    val arcore         = "com.google.ar:core:${Versions.arcore}"
    val sceneviewAr    = "io.github.sceneview:arsceneview:${Versions.sceneview}"

    // Rendering (Filament is bundled inside SceneView; list explicitly for direct use)
    val filamentAndroid = "com.google.android.filament:filament-android:${Versions.filament}"
    val filamentGltfio  = "com.google.android.filament:gltfio-android:${Versions.filamentGltfio}"
    val filamentUtils   = "com.google.android.filament:filament-utils-android:${Versions.filament}"

    // Coroutines
    val coroutinesCore    = "org.jetbrains.kotlinx:kotlinx-coroutines-core:${Versions.coroutines}"
    val coroutinesAndroid = "org.jetbrains.kotlinx:kotlinx-coroutines-android:${Versions.coroutines}"

    // Hilt DI
    val hilt              = "com.google.dagger:hilt-android:${Versions.hilt}"
    val hiltCompiler      = "com.google.dagger:hilt-compiler:${Versions.hilt}"

    // Network / serialization
    val moshi             = "com.squareup.moshi:moshi-kotlin:${Versions.moshi}"
    val moshiCodegen      = "com.squareup.moshi:moshi-kotlin-codegen:${Versions.moshi}"
    val okhttp            = "com.squareup.okhttp3:okhttp:${Versions.okhttp}"
    val okhttpLogging     = "com.squareup.okhttp3:logging-interceptor:${Versions.okhttp}"
    val retrofit          = "com.squareup.retrofit2:retrofit:${Versions.retrofit}"
    val retrofitMoshi     = "com.squareup.retrofit2:converter-moshi:${Versions.retrofit}"

    // Room
    val roomRuntime   = "androidx.room:room-runtime:${Versions.room}"
    val roomKtx       = "androidx.room:room-ktx:${Versions.room}"
    val roomCompiler  = "androidx.room:room-compiler:${Versions.room}"

    // Test
    val junit         = "junit:junit:${Versions.junit}"
    val mockk         = "io.mockk:mockk:${Versions.mockk}"
    val turbine       = "app.cash.turbine:turbine:${Versions.turbine}"
    val coroutinesTest = "org.jetbrains.kotlinx:kotlinx-coroutines-test:${Versions.coroutinesTest}"
}