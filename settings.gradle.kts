pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // SceneView / Filament snapshots if needed
        maven("https://jitpack.io")
    }
}

rootProject.name = "IndustrialAR"
include(":app")
