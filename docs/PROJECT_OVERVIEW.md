# Aura Project Overview

> Android Clean Architecture + MVVM 기반으로 정리한 Aura 프로젝트 구조 요약입니다.  
> 발표용 시각화는 [`docs/artifacts/project-overview.html`](artifacts/project-overview.html)에서 확인할 수 있습니다.

## Android Architecture

```text
Aura/
├── app/                         # Android application module
│   └── src/main/
│       ├── AndroidManifest.xml  # 권한, Activity, Service, Accessibility 설정
│       ├── assets/              # MediaPipe hand_landmarker.task
│       ├── res/                 # 아이콘, 문자열, XML 리소스
│       └── java/com/eunsik/aura/
│           ├── MainActivity.kt  # Compose entry point
│           ├── camera/          # CameraX preview/analyzer
│           ├── data/            # 외부 SDK, 저장소, 시스템 API adapter
│           ├── domain/          # 순수 정책, 모델, 유즈케이스
│           ├── service/         # 외부 앱 오버레이/포그라운드 서비스
│           └── ui/              # Compose 화면, ViewModel, theme
├── docs/                        # PRD, 기술 설계, 운영/장애 기록
├── scripts/                     # 문서 빌드, 훅 설치, 최적화 루프
└── gradle/                      # Gradle wrapper
```

## Layer Map

| 레이어 | 폴더 | 책임 |
| --- | --- | --- |
| App shell | `MainActivity.kt`, `AndroidManifest.xml` | 앱 진입점, 권한, Service/Accessibility 선언 |
| Presentation | `ui/` | Compose UI, `AuraViewModel`, 단일 `AuraUiState`, 사용자 설정 화면 |
| Domain | `domain/` | `AirTouchEngine`, 제스처 판정, 커서 보정, 성능 보호 정책 |
| Data | `data/` | MediaPipe, DataStore, Firebase, Accessibility, 설치 앱 조회 adapter |
| Camera | `camera/` | CameraX Preview/ImageAnalysis, frame drop/latency metrics |
| Runtime service | `service/` | 외부 앱 위 커서 오버레이, ForegroundService, WindowManager |
| Docs/Ops | `docs/`, `scripts/` | PRD, 기술 명세, 트러블슈팅, artifact 생성 자동화 |

## Domain Breakdown

```text
domain/
├── airtouch/   # 내부/외부 실행이 공유하는 AirTouchEngine
├── config/     # 분석 주기, 성능 임계값 등 도메인 설정
├── filter/     # LowPassFilter2D
├── gesture/    # tap, pinch-scroll, macro gesture detector
├── macro/      # 매크로 모델/action/trigger
├── model/      # HandLandmarks, TrackingMode, PerformanceState
├── touch/      # TouchInjector interface
└── usecase/    # ProcessHandLandmarksUseCase
```

`domain/`은 Android SDK, MediaPipe, Firebase 세부 구현에 직접 의존하지 않도록 유지하는 것이 핵심입니다. 손 좌표에서 커서/제스처/성능 상태를 계산하는 정책은 이 레이어에 모으고, 실제 카메라와 시스템 터치 주입은 `data/`, `camera/`, `service/`에서 연결합니다.

## Core Flow

```mermaid
flowchart LR
  Camera["CameraX<br/>Preview + ImageAnalysis"] --> Analyzer["HandLandmarkAnalyzer<br/>interval + metrics"]
  Analyzer --> Source["HandLandmarkSource<br/>MediaPipe / Dummy"]
  Source --> Engine["AirTouchEngine<br/>calibration + gesture + perf policy"]
  Engine --> VM["AuraViewModel<br/>StateFlow<AuraUiState>"]
  VM --> UI["Compose UI<br/>main/settings/diagnostics"]
  Engine --> Overlay["AuraOverlayService<br/>WindowManager cursor"]
  Overlay --> Touch["AccessibilityTouchInjector<br/>OS touch dispatch"]
```

## 핵심 설계 포인트

### 비접촉 입력 엔진

- `AirTouchEngine`이 내부 앱 실행과 외부 오버레이 실행의 공통 제어 로직을 담당합니다.
- 커서 보정, 축 반전, smoothing, tap/scroll 감도, 성능 보호 정책을 한 곳에서 관리합니다.
- `ProcessHandLandmarksUseCase`는 손 landmark를 tracking decision으로 바꾸는 도메인 유즈케이스입니다.

### 카메라/비전

- CameraX `Preview` + `ImageAnalysis`로 프레임을 받고 MediaPipe Hand Landmarker로 손 landmark를 추출합니다.
- `HandLandmarkSource` 인터페이스를 두어 실제 MediaPipe와 Dummy/Synthetic 입력을 교체할 수 있습니다.
- frame count, dropped frame, processing EMA를 수집해 진단 패널과 성능 정책에 사용합니다.

### 상태 관리

- UI는 `AuraViewModel`의 `StateFlow<AuraUiState>`를 구독하는 단방향 흐름입니다.
- DataStore는 사용자 설정, 캘리브레이션, 성능 임계값, 세션 기록을 저장합니다.
- Firebase Remote Config는 로컬 설정과 병합되어 운영 중 기본값/실험 플래그를 조정할 수 있습니다.

### 외부 앱 제어

- `AuraOverlayService`는 ForegroundService + WindowManager로 외부 앱 위에 커서를 표시합니다.
- 실제 터치 실행은 `TouchInjector` 인터페이스와 `AccessibilityTouchInjector` 구현으로 분리되어 있습니다.
- 설치 앱 조회와 허용 앱 제한은 `data/app` 영역에서 관리합니다.

### UX/운영

- Compose 화면은 main/settings/diagnostics/components로 분리되어 설정, 캘리브레이션, 진단을 제공합니다.
- 성능 상태는 `NORMAL/WARM/HOT/CRITICAL`로 나뉘며 입력 모드와 오버레이 상세도를 자동 조정합니다.
- `docs/TROUBLESHOOTING.md`와 artifact HTML을 통해 반복 이슈, 원인, 검증 기준을 누적 관리합니다.

## Test Scope

```text
app/src/test/java/com/eunsik/aura/
├── domain/filter/LowPassFilter2DTest.kt
├── domain/gesture/*DetectorTest.kt
├── domain/gesture/PinchScrollDispatchAccumulatorTest.kt
└── domain/usecase/ProcessHandLandmarksUseCaseTest.kt
```

현재 테스트는 도메인 로직 중심입니다. UI/Camera/Service는 기기와 Android framework 영향이 크므로, 추후 instrumentation test 또는 manual QA 체크리스트로 보완하는 편이 좋습니다.

