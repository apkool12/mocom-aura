# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Build Commands

```bash
# Build debug APK
./gradlew :app:assembleDebug

# Build and install on connected device
./gradlew :app:installDebug

# Run unit tests
./gradlew :app:testDebugUnitTest

# Run a single test class
./gradlew :app:testDebugUnitTest --tests "com.eunsik.aura.domain.gesture.IndexTapGestureDetectorTest"

# Lint
./gradlew :app:lint

# Clean build
./gradlew clean :app:assembleDebug
```

First build auto-downloads `hand_landmarker.task` (~25MB) via the `downloadHandLandmarkerModel` Gradle task — requires internet access.

## Architecture

Clean Architecture + MVVM with strict unidirectional data flow:

```
Camera Frame (CameraX)
    ↓ HandLandmarkAnalyzer (adaptive EMA-based frame scheduling)
    ↓ MediaPipeHandLandmarkSource (VIDEO mode, GPU/CPU fallback)
    ↓ ProcessHandLandmarksUseCase (gesture pipeline: tap + scroll + filter)
    ↓ AirTouchEngine (calibration, smoothing, performance protection)
    ↓ AuraViewModel.AuraUiState (StateFlow)
    ↓ Compose UI / AuraOverlayService (external app overlay)
```

**Three layers, enforced:**
- `presentation/` (`ui/`) — Compose screens + ViewModel
- `domain/` — gesture detectors, use cases, models, config; no Android imports
- `data/` — camera, MediaPipe inference, DataStore persistence, Firebase, touch injection

## Key Components

| Component | Role |
|-----------|------|
| `AirTouchEngine` | Shared core: calibration, EMA smoothing, perf state machine (NORMAL→WARM→HOT→CRITICAL). Used by both internal UI and external overlay. |
| `ProcessHandLandmarksUseCase` | Gesture pipeline: coordinates all detectors, applies cursor filter. |
| `GestureStateMachine` | Explicit state transitions (NO_HAND → TRACKING → CLICK_READY → CLICKED). |
| `HandLandmarkAnalyzer` | CameraX `ImageAnalysis` callback with adaptive frame interval based on processing EMA. |
| `AuraOverlayService` | Foreground service for external app cursor control via `WindowManager` overlay. |
| `DataStoreSettingsRepository` | Persists calibration offset/scale, tuning preset, vision mode. |
| `DiagnosticsPanel` | Real-time metrics: p95ms, drop/frame, click success %, hand-lost recovery. |

**Gesture detectors** (`domain/gesture/`):
- `IndexTapGestureDetector` — index curl/release ratio (hand-size normalized), debounce + tremor tolerance
- `ThumbIndexPinchTapDetector` — thumb+index pinch distance threshold
- `PinchScrollGestureDetector` — index+middle pinch + hand translation → scroll velocity

**Interfaces for extensibility:**
- `HandLandmarkSource` — swap MediaPipe for any other model
- `TouchInjector` — swap accessibility injection
- `TelemetryLogger` — composed via `CompositeTelemetryLogger` (Logcat always active, Firebase optional)
- `RuntimeConfigProvider` — local defaults merged with Firebase Remote Config

## Production Standards (from `.cursor/rules/`)

- All proposals must target **repeatable reliability**, not demo success.
- Any technical claim must include a quantitative metric (click success rate, p95 latency, drop/frame, battery).
- Camera/privacy features: on-device processing and no-storage principle first.
- Accuracy, thermal, battery, and permission UX are **P0 risks** — always include mitigation.
- Separate MVP scope from extension scope when proposing new features.
- Maintain layer separation (presentation/domain/data) and interface-based extensibility on every Android change.
- Handle exception paths (permission denied, camera bind failure) — never omit them.

## Troubleshooting Log

When any error, performance issue, compatibility problem, or P0 risk (camera, permissions, frame drops, thermal, battery) is observed and resolved, **add an entry to `docs/TROUBLESHOOTING.md`** using the template:

```
ID / 증상 / 영향 / 재현 / 원인 / 해결 / 검증 / 회귀 방지 / Go-No-Go
```

- Include at least one quantitative metric.
- If the fix is a dependency version change, record the artifact coordinates and reason (e.g., Android 15 16KB alignment).
- After editing `TROUBLESHOOTING.md`, regenerate the blog HTML:
  ```bash
  python3 docs/artifacts/build_troubleshooting_blog.py
  # or
  scripts/sync-troubleshooting-blog.sh
  ```
- Stage the updated HTML alongside `TROUBLESHOOTING.md` when committing (pre-commit hook handles this if `scripts/install-githooks.sh` was run).

## Performance Targets

| Metric | Target |
|--------|--------|
| p95 processing ms | < 35ms |
| drop/frame | < 0.05 |
| click success | ≥ 95% |
| NO_HAND recovery | < 1.5s |

Thresholds are configurable in `DiagnosticsPanel` and stored via `DataStoreSettingsRepository`. Adaptive scheduling in `HandLandmarkAnalyzer` scales analysis interval based on processing EMA to stay within targets.

## Testing Without Hardware

Set `TrackingMode.DUMMY` in the ViewModel to use `DummyHandLandmarkSource` (synthetic landmark generator) — no physical camera or hand required. Unit tests in `app/src/test/` cover all gesture detectors, the filter, and the full use case pipeline.

## External App Control

`AuraOverlayService` is a foreground service requiring the Accessibility Service to be enabled in Android settings (`AuraAccessibilityService`). Touch injection goes through `AccessibilityTouchInjector`. This mode runs the same `AirTouchEngine` as the in-app mode.
