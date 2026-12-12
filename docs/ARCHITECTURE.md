# SceneLens Android architecture

SceneLens uses Gradle modules so dependency direction is enforced by the build system.

## Module graph

```text
:app
├── :feature:scenelens
│   ├── :feature:camera
│   │   └── :core:ui
│   ├── :feature:home
│   │   └── :core:ui
│   ├── :feature:models
│   │   ├── :domain
│   │   └── :core:ui
│   ├── :feature:results
│   │   ├── :domain
│   │   └── :core:ui
│   ├── :core:ui
│   └── :domain
├── :data:analysis
│   ├── :data:mirage
│   │   └── :domain
│   ├── :data:litertlm
│   │   └── :domain
│   └── :domain
├── :core:ui
└── :domain
```

The graph has one composition root (`:app`) and no feature-to-feature dependency cycle.

## Module responsibilities

### `:app`

- Android `Application` and launcher activity
- Process-level dependency container (`DefaultAppContainer`)
- Manifest, launcher resources, backup policy, and packaging

The app shell does not contain camera, ML, Cactus JNI, LiteRT-LM, or result-screen implementation. It wires `AnalyzeSceneUseCase`, `AskSceneQuestionUseCase`, `ModelRepository`, and `EnginePreferencesRepository` into `:feature:scenelens`.

### `:domain`

- Scene analysis models (`SceneAnalysis`, `DetectedItem`, `SceneAnalysisEngine`)
- Model provisioning and hardware backend contracts (`ModelSlot`, `ModelProvisioningState`, `AcceleratorBackend`, `SceneQuestionAnswer`)
- Use cases (`AnalyzeSceneUseCase`, `AskSceneQuestionUseCase`) and repositories (`ModelRepository`, `EnginePreferencesRepository`)

This module has no dependency on ML Kit, Cactus, LiteRT-LM, CameraX, Compose, or application code.

### `:data:mirage`

- Native C++ JNI bridge (`mirage_jni.cpp` + `CMakeLists.txt`) linked against Cactus `4.2.2` `libcactus.a` on `arm64-v8a` (with a safe stub on non-arm64 ABIs)
- Single-thread mutex-guarded `CactusMirageEngine`
- `Bitmap` and CameraX `RGBA_8888` to packed `RGB888` converter (`BitmapRgbConverter`)
- Structured Mirage JSON parser (`MirageJsonParser`) mapping `0..1000` boxes to `NormalizedRect` and stripping `reasoning` traces before LLM forwarding

### `:data:litertlm`

- LiteRT-LM Android Kotlin SDK (`litertlm-android:0.20.1`) wrapper (`LiteRtLmTextEngine`)
- Device and model accelerator capability inspection (`LiteRtLmRuntimeCompatibility`, `LiteRtLmModelInspector`) for CPU, GPU, and NPU with automatic fallback (`NPU -> GPU -> CPU`) and `<uses-native-library>` declarations for `libOpenCL.so` and `libvndksupport.so`
- Single-thread engine/conversation lifecycle management and streaming `Flow<String>` answers
- Grounded JSON-only prompt templates (`ScenePromptFormatter`)

### `:data:analysis`

- Image decoding, EXIF orientation, and downsampling
- ML Kit object detection, image labeling, and OCR (`MlKitSceneAnalyzer`)
- Multi-engine router (`CompositeSceneAnalyzer`) coordinating ML Kit, Mirage, Mirage + LiteRT-LM, and standalone LiteRT-LM Only (direct multimodal vision) while releasing LLM memory when switching back to lighter engines
- Offline SAF model importer and app-private `files/models/` store (`LocalModelStore`)
- Persisted engine and accelerator preferences (`SharedPrefsEnginePreferences`)

### `:core:ui`

- Material theme and shared typography/colors
- Shared touch-target/action-size tokens
- Resource-backed confidence and engine labels/copy
- TTS and clipboard adapters
- Reusable camera-permission rationale UI

### `:feature:camera`

- CameraX lifecycle and preview UI
- In-memory capture state
- Temporary photo-file lifecycle and capture errors
- Camera manifest feature and permission declarations

### `:feature:home`

- Start experience with an injectable `engineSelector` slot
- Camera/gallery actions
- Capability and privacy explanations

### `:feature:models`

- `ActiveEngineCard` banner for the home screen
- `ModelSwitcherSheet` modal bottom sheet for switching between ML Kit, Mirage (Cactus), Mirage + LiteRT-LM, and LiteRT-LM Only, selecting CPU/GPU/NPU acceleration based on device and model support, and importing/removing local `.cact` and `.litertlm` files

### `:feature:results`

- Analyzed image and bounding-box overlay
- Active engine badge with quick switcher access
- Summary and TTS controls
- Tappable detections and confidence cards
- Streaming LiteRT-LM follow-up Q&A card (`SceneQuestionCard`) and collapsible Mirage JSON inspector (`MirageJsonCard`)
- OCR copy UI

### `:feature:scenelens`

- Product flow coordination
- `SceneLensViewModel` and immutable `SceneLensUiState`
- Camera, photo-picker, and SAF document (`OpenDocument`) launchers for local model import
- Top-bar `Models` switcher, home/progress/result screen switching, and Q&A streaming state

The coordinator depends on domain interfaces and sibling UI features, not on `:data:*` or `SceneLensApplication`.

## Dependency rules

- `:domain` depends on no project module.
- `:data:*` and `:feature:*` may depend on `:domain`; `:domain` never depends back.
- Features do not depend on `:app`.
- Features do not instantiate ML Kit clients.
- Only `:app` knows the concrete data implementation and composes dependencies.
- Shared system/UI adapters belong in `:core:ui`; they must not depend on a feature.

## State and data flow

```text
camera or photo-picker event
    -> :feature:scenelens
    -> SceneLensViewModel
    -> AnalyzeSceneUseCase
    -> :data:analysis
    -> immutable SceneLensUiState
    -> camera/home/results composables
```

New analysis cancels the previous job. UI composables receive state and callbacks rather than coordinating image decoding or model clients.

## Testing ownership

- `:feature:scenelens` owns ViewModel and coordinator Compose tests.
- Add pure ML mapping/composition tests to `:data:analysis`.
- Add camera lifecycle tests to `:feature:camera` only when they are device-oriented.
- Move tests with the implementation they verify instead of keeping a centralized app test directory.

## Extending the structure

Add a new vertical feature as `:feature:<name>`. It can depend on `:domain` and `:core:ui`; it should not depend on unrelated features. Add `:feature:food` for dish/ingredient recognition when its model and safety evaluation are ready, backed by either an additional `:data:food` adapter or a domain implementation registered in `:app`.

Future pure business logic can be moved into Kotlin/JVM modules after Android `Uri`/`Bitmap` dependencies are replaced by platform-neutral input and image abstractions.
