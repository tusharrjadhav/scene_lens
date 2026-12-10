# SceneLens

SceneLens is a privacy-first Android visual assistant built with Kotlin and Jetpack Compose. The app analyzes a camera or gallery image entirely on-device, identifies visual labels and objects, extracts readable text, and exposes the results through accessible text, tappable detections, and system text-to-speech.

The project deliberately has no `INTERNET` permission. The current MVP bundles the ML Kit image-labeling and Latin OCR models; no account, upload, analytics, or cloud inference is required.

## Current capabilities

- Camera capture with contextual camera permission rationale
- Android system photo picker without broad storage permission
- Runtime model switcher supporting three offline engines:
  - **ML Kit On-Device** (built-in object detection, image labeling, and Latin OCR)
  - **Mirage (Cactus)** (`mirage.cact` via C++ JNI + Cactus `4.2.2` `libcactus.a` on `arm64-v8a`)
  - **Mirage + LiteRT-LM** (structured Mirage scene JSON piped into a local `.litertlm` text model such as Gemma 3 1B IT with GPU/CPU toggle and streaming follow-up Q&A)
- Offline local model file import via Android Storage Access Framework (`OpenDocument`) into app-private `files/models/` (or via `adb push` to `files/models/mirage/` and `files/models/litertlm/`)
- Concise scene summary, detailed confidence-aware results, and collapsible Mirage JSON inspector
- Tappable detected-item chips and bounding-box highlights
- Text-to-speech with an immediate stop action
- `48dp`+ controls, heading semantics, live-region progress, and descriptive labels
- Camera captures deleted from app-private cache after analysis
- Device backups and image-data transfer disabled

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
