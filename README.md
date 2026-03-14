# IndustrialAR

Android AR application for visualising large industrial equipment placement in real space.
Targets Android tablets (ARCore) and Meta Quest headsets (OpenXR).

---

## Architecture overview

```
┌─────────────────────────────────────────────────────────┐
│                    Presentation layer                    │
│  ArViewModel  ←  Use cases  ←  Repository interfaces   │
│  ArSceneManager  (domain ↔ renderer bridge)             │
│  Fragments / Compose screens                            │
└────────────────────┬────────────────────────────────────┘
                     │  interfaces only
┌────────────────────▼────────────────────────────────────┐
│                      Domain layer                        │
│  Models  •  Repository interfaces  •  Use cases         │
│  (pure Kotlin — zero Android / AR imports)              │
└────────────────────┬────────────────────────────────────┘
          ┌──────────┴───────────┐
┌─────────▼──────────┐  ┌───────▼──────────────────────┐
│    Data layer       │  │       Platform layer          │
│  RepositoryImpls    │  │  XrSession (ARCore / Quest)  │
│  Room database      │  │  XrRenderer (Filament)       │
│  Retrofit API       │  │  BimFileImporter             │
│  BIM importers      │  └──────────────────────────────┘
└────────────────────┘
```

### Key design decisions

| Decision | Rationale |
|---|---|
| **Clean Architecture** | Domain layer has zero platform imports — fully unit-testable with JVM only |
| **OpenXR abstraction** (`XrSession` / `XrRenderer`) | Swap ARCore ↔ Quest without touching business logic |
| **Product flavors** (`tablet` / `quest`) | Platform DI modules compiled per-flavor; no runtime `if (isQuest)` branches |
| **glTF 2.0 as internal format** | Universal, supports PBR, exported by all major BIM tools |
| **Repository pattern** | `SceneRepository` hot `StateFlow` feeds both the renderer and the UI at render rate |
| **ECS-lite** | `PlacedEquipment` = entity; `Transform`, `Annotation`, `BoundingBox` = components |

---

## Project structure

```
app/src/main/kotlin/com/industrialar/
│
├── core/
│   └── di/                     # Hilt modules (AppModule, RepositoryModule, NetworkModule)
│
├── domain/                     # ★ Pure Kotlin — no Android imports ★
│   ├── model/                  # Models.kt  (EntityId, Transform, PlacedEquipment, …)
│   ├── repository/             # Repository interfaces
│   └── usecase/                # All business logic (one class per use case)
│
├── data/
│   ├── repository/             # Repository implementations
│   ├── source/
│   │   ├── local/              # Room: ArDatabase, DAOs, entities
│   │   └── remote/             # Retrofit: CatalogueApiService, BimFileImporter
│   └── mapper/                 # DTO ↔ Domain mappers
│
├── platform/
│   ├── openxr/                 # XrSession, XrRenderer interfaces + shared types
│   ├── arcore/                 # ARCoreXrSession (tablet flavor)
│   └── quest/                  # QuestXrSession  (quest flavor)
│
└── presentation/
    ├── scene/                  # ArSceneManager (domain ↔ renderer bridge)
    ├── viewmodel/              # ArViewModel + UI state types
    └── ui/
        ├── screens/            # ArViewerFragment, CataloguePanelFragment, …
        └── components/         # Reusable Compose / View components
```

---

## Platform flavors

### Tablet (ARCore)

```
app/src/tablet/kotlin/com/industrialar/core/di/PlatformModule.kt
```

Binds:
- `XrSession` → `ARCoreXrSession`
- `XrRenderer` → `FilamentXrRenderer`

ARCore is configured with:
- Plane finding: horizontal + vertical
- Light estimation: environmental HDR
- Depth: automatic (if device supports it)

### Meta Quest (OpenXR)

```
app/src/quest/kotlin/com/industrialar/core/di/PlatformModule.kt
```

Binds:
- `XrSession` → `QuestXrSession`
- `XrRenderer` → `FilamentXrRenderer`

Additional setup needed:
1. Add `meta-xr-sdk.aar` to `app/libs/`
2. Add the native OpenXR bridge C++ source to `app/src/main/cpp/`
3. Configure `CMakeLists.txt` for the JNI build
4. Set `com.oculus.intent.category.VR_APPLICATION` in the quest flavor manifest

---

## BIM / CAD import

Supported input formats → internal format (glTF 2.0):

| Format | Parser | Notes |
|---|---|---|
| **glTF / GLB** | Direct (Filament native) | Preferred; zero conversion |
| **OBJ** | Built-in pure-Kotlin parser | AABB computed from vertex data |
| **IFC** | IfcOpenShell (JNI) | Stub provided — wire up native lib |
| **STEP / STP** | Open CASCADE (JNI) | Stub provided — wire up native lib |

To add a new format: implement a parser in `BimFileImporter` and add a branch
in the `when (extension)` block. No other files change.

---

## Extending the app

### Add a new annotation type
1. Add a subclass to `sealed class Annotation` in `Models.kt`
2. Add a use case in `UseCases.kt` (or reuse `AddAnnotationUseCase`)
3. Add a renderer billboard in `ArSceneManager`

### Add a new equipment action (e.g. duplicate)
1. Create `DuplicateEquipmentUseCase` in `UseCases.kt`
2. Add a method to `ArViewModel` that calls the use case
3. Wire up a button in the selection panel UI

### Add a new data source (e.g. cloud BIM platform)
1. Implement `EquipmentCatalogueRepository` with the new source
2. Bind it in a Hilt module (or add it as a secondary source in `EquipmentCatalogueRepositoryImpl`)

### Add a new platform (e.g. HoloLens via OpenXR)
1. Implement `XrSession` in `platform/hololens/`
2. Create a new product flavor `hololens`
3. Add a `PlatformModule` in the flavor source set — done

---

## Running the tests

```bash
# Unit tests (JVM only — no device needed)
./gradlew :app:testTabletDebugUnitTest

# Instrumented tests
./gradlew :app:connectedTabletDebugAndroidTest
```

---

## Key dependencies

| Library | Purpose |
|---|---|
| **ARCore 1.42** | Plane detection, hit testing, tracking (tablet) |
| **SceneView 2.2** | ARCore + Filament integration layer |
| **Filament 1.50** | PBR renderer (both flavors) |
| **Filament glTF I/O** | Load glTF 2.0 assets at runtime |
| **Hilt 2.50** | Dependency injection |
| **Room 2.6** | Local scene + catalogue persistence |
| **Retrofit + Moshi** | Remote catalogue API |
| **Coroutines + Flow** | Async / reactive data |
| **MockK + Turbine** | Unit testing |

---

## Minimum requirements

| Platform | Requirement |
|---|---|
| Android tablet | Android 10 (API 29), ARCore-compatible, OpenGL ES 3.0 |
| Meta Quest | Quest 2 / 3 / Pro, Meta XR SDK, OpenXR 1.0 |
