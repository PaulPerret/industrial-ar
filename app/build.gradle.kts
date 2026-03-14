plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.kapt")
    id("com.google.dagger.hilt.android")
}

android {
    namespace = "com.industrialar"
    compileSdk = Versions.compileSdk

    defaultConfig {
        applicationId = "com.industrialar.app"
        minSdk = Versions.minSdk
        targetSdk = Versions.targetSdk
        versionCode = 1
        versionName = "0.1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Filament requires 64-bit ABI
        ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        debug {
            isDebuggable = true
            applicationIdSuffix = ".debug"
        }
    }

    // Separate source sets let us compile ARCore vs Quest-specific code
    // without shipping both runtimes in a single APK.
    // Use product flavors for store distribution; for dev, use debug/release.
    flavorDimensions += "platform"
    productFlavors {
        create("tablet") {
            dimension = "platform"
            // ARCore (Android tablets)
        }
        create("quest") {
            dimension = "platform"
            // Meta Quest via OpenXR
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    buildFeatures {
        viewBinding = true
        compose = true
    }
    composeOptions { kotlinCompilerExtensionVersion = "1.5.14" }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    // ── Core ──────────────────────────────────────────────────────────────────
    implementation(Deps.coreKtx)
    implementation(Deps.appcompat)
    implementation(Deps.activityKtx)
    implementation(Deps.fragmentKtx)
    implementation(Deps.constraintLayout)
    implementation(Deps.material)
    implementation(Deps.lifecycleViewModel)
    implementation(Deps.lifecycleRuntime)

    // ── Compose ───────────────────────────────────────────────────────────────
    val composeBom = platform(Deps.composeBom)
    implementation(composeBom)
    implementation(Deps.composeUi)
    implementation(Deps.composeMaterial3)
    debugImplementation(Deps.composePreview)

    // ── AR / 3D ───────────────────────────────────────────────────────────────
    // SceneView bundles Filament + ARCore integration; add directly for tablet flavor
    "tabletImplementation"(Deps.sceneviewAr)
    "tabletImplementation"(Deps.arcore)

    // For Quest flavor, OpenXR loader is pulled in via the Meta XR SDK AAR
    // (add aar to libs/ and reference via: questImplementation(files("libs/metaxr.aar")))
//    implementation(Deps.filamentAndroid)
//    implementation(Deps.filamentGltfio)
//    implementation(Deps.filamentUtils)

    // ── Coroutines ────────────────────────────────────────────────────────────
    implementation(Deps.coroutinesCore)
    implementation(Deps.coroutinesAndroid)

    // ── DI ────────────────────────────────────────────────────────────────────
    implementation(Deps.hilt)
    kapt(Deps.hiltCompiler)

    // ── Network ───────────────────────────────────────────────────────────────
    implementation(Deps.okhttp)
    implementation(Deps.okhttpLogging)
    implementation(Deps.retrofit)
    implementation(Deps.retrofitMoshi)
    implementation(Deps.moshi)
    kapt(Deps.moshiCodegen)

    // ── Local storage ─────────────────────────────────────────────────────────
    implementation(Deps.roomRuntime)
    implementation(Deps.roomKtx)
    kapt(Deps.roomCompiler)

    // ── Tests ─────────────────────────────────────────────────────────────────
    testImplementation(Deps.junit)
    testImplementation(Deps.mockk)
    testImplementation(Deps.turbine)
    testImplementation(Deps.coroutinesTest)
}

// Hilt requires kapt to process generated sources
kapt { correctErrorTypes = true }
