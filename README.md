# SceneLens

SceneLens is a privacy-first Android visual assistant built with Kotlin and Jetpack Compose. The app analyzes a camera or gallery image entirely on-device, identifies visual labels and objects, extracts readable text, answers follow-up questions locally, and exposes results through accessible text, tappable detections, and system text-to-speech.

The project deliberately has no `INTERNET` permission. No account, image upload, telemetry, or cloud inference is required.

![SceneLens detecting three apples on a phone, alongside its on-device AI engines and LiteRT-LM acceleration options](docs/images/scenelens-overview.png)

## Architecture Overview

```mermaid
flowchart TB
    subgraph UI["Presentation & Feature Modules (Jetpack Compose)"]
        APP[":app\nComposition & DI Shell"]
        SL[":feature:scenelens\nCoordinator & ViewModel"]
        HOME[":feature:home\nEntry Screen"]
        CAM[":feature:camera\nCameraX Capture"]
        MOD[":feature:models\nEngine & CPU/GPU/NPU Switcher"]
        RES[":feature:results\nOverlay, Breakdown, TTS & Q&A"]
        CORE[":core:ui\nTheme, Strings & Tokens"]
    end

    DOM[":domain\nPure Kotlin Models & Use Cases"]

    subgraph DATA["On-Device Inference & Storage Modules"]
        ANA[":data:analysis\nCompositeSceneAnalyzer, ML Kit & LocalModelStore"]
        MIR[":data:mirage\nC++ JNI Bridge + Cactus 4.2.2 libcactus.a"]
        LLM[":data:litertlm\nLiteRT-LM SDK, ModelInfo & Accelerator Guard"]
    end

    APP --> SL
    APP --> ANA
    APP --> MIR
    APP --> LLM

    SL --> HOME
    SL --> CAM
    SL --> MOD
    SL --> RES
    SL --> DOM

    HOME --> CORE
    CAM --> CORE
    MOD --> CORE
    RES --> CORE

    ANA --> DOM
    ANA --> MIR
    ANA --> LLM
    MIR --> DOM
    LLM --> DOM
```

### On-Device Analysis & Hardware Acceleration Flow

```mermaid
flowchart LR
    IMG["CameraX Capture\nor Photo Picker"] --> DEC["BitmapImageDecoder\n(on-device)"]
    DEC --> ROUTER{"Selected Engine"}

    ROUTER -->|"ML Kit"| MLK["ML Kit Vision + Latin OCR\n(Built-in)"]
    ROUTER -->|"Mirage (Cactus)"| CACT["Mirage (mirage.cact)\nvia C++ JNI · arm64-v8a"]
    ROUTER -->|"Mirage + LiteRT-LM"| COMBO["Mirage Boxes & OCR\n+ LiteRT-LM Summary & Q&A"]
    ROUTER -->|"LiteRT-LM Only"| VLM["Direct Multimodal VLM\n(.litertlm native vision)"]

    COMBO --> ACCEL
    VLM --> ACCEL

    subgraph ACCEL["Hardware Accelerator Selection"]
        CHECK["Device + ModelInfo Capability Check"]
        CHECK --> NPU["NPU\n(when dispatch runtime & model SoC match)"]
        CHECK --> GPU["GPU\n(OpenCL / OpenGL ES 3.1+)"]
        CHECK --> CPU["CPU\n(XNNPACK fallback)"]
    end

    MLK --> OUT["SceneAnalysis\nSummary · Detections · OCR · TTS · Local Q&A"]
    CACT --> OUT
    ACCEL --> OUT
```

## Current capabilities

- Camera capture with contextual camera permission rationale
- Android system photo picker without broad storage permission
- Runtime model switcher supporting four offline engines:
  - **ML Kit On-Device** (built-in object detection, image labeling, and Latin OCR)
  - **Mirage (Cactus)** (`mirage.cact` via C++ JNI + Cactus `4.2.2` `libcactus.a` on `arm64-v8a`)
  - **Mirage + LiteRT-LM** (Mirage bounding boxes + OCR combined with a local `.litertlm` model—using direct image input for native vision models like Gemma 4 E2B or structured Mirage JSON for text-only models like Gemma 3 1B IT—plus streaming follow-up Q&A)
  - **LiteRT-LM Only** (runs a native multimodal `.litertlm` vision model directly on the image without Mirage for visual summaries and follow-up Q&A)
- **Hardware acceleration selector (`CPU` / `GPU` / `NPU`)** in Model Settings:
  - Inspects both device capabilities (OpenCL/OpenGL ES, LiteRT NPU dispatch runtime, SoC vendor/model, and emulator compatibility) and imported `.litertlm` `ModelInfo` capabilities (`supportedBackends`, `npuBrand`, `socName`)
  - Enables only acceleration modes supported by both the device and the imported model, explains why unavailable modes are disabled, and falls back gracefully (`NPU → GPU → CPU`)
- Offline local model file import via Android Storage Access Framework (`OpenDocument`) into app-private `files/models/` (or via `adb push` to `files/models/mirage/` and `files/models/litertlm/`)
- Concise scene summary, detailed confidence-aware results, and collapsible Mirage JSON inspector
- Tappable detected-item chips and bounding-box highlights
- Text-to-speech with an immediate stop action
- `48dp`+ controls, heading semantics, live-region progress, and descriptive labels
- Camera captures deleted from app-private cache after analysis
- Device backups and image-data transfer disabled

## Tech stack

<p align="center">
  <img src="docs/images/scenelens-tech-stack.png" width="600" alt="SceneLens Android stack: Kotlin, Jetpack Compose, CameraX, ML Kit, Mirage with Cactus, LiteRT-LM, hardware acceleration, and build and testing tools">
</p>

## Product documents

- [Phased implementation plan](docs/IMPLEMENTATION_PLAN.md)
- [UX and accessibility recommendations](docs/UX_RECOMMENDATIONS.md)
- [Android architecture and package boundaries](docs/ARCHITECTURE.md)
- [Reusable QA images and manual test matrix](qa/test-images/README.md)

## Build

Requirements:

- JDK 17
- Android SDK 37 + NDK `28.2.13676358` + CMake
- Android device or emulator running API 26+ (`arm64-v8a` required for Cactus Mirage native inference)

```bash
./gradlew assembleDebug
./gradlew testDebugUnitTest
```

The project uses 11 Gradle modules: `domain`, `data:mirage`, `data:litertlm`,
`data:analysis`, `core:ui`, `feature:camera`, `feature:home`, `feature:models`,
`feature:results`, `feature:scenelens`, and the `app` composition shell.
Module dependencies enforce that ML Kit, Cactus JNI, and LiteRT-LM infrastructure
cannot leak into feature presentation code.

## Privacy posture

SceneLens does not declare network access in `AndroidManifest.xml`. Selected images remain in memory for analysis. Camera captures use app-private cache files and are deleted after processing. There is no local history in the MVP.

Future capabilities that need model downloads, saved history, voice permissions, face/person context, or optional cloud processing must be added as explicit, separately gated phases. They must not weaken the no-upload default.

## Safety

Results are probabilistic visual interpretations. SceneLens is not an authoritative source for medical, food-allergy, traffic, accessibility-navigation, or emergency decisions. The UI labels uncertainty and directs users to verify important information independently.

## License

Apache-2.0. See [LICENSE](LICENSE).
