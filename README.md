<div align="center">

# Aura

**카메라로 손 제스처를 인식하는 비접촉 에어 터치 Android 앱**

화면을 직접 터치하지 않아도 **검지 구부리기** 제스처로 클릭할 수 있습니다.  
Jetpack Compose, CameraX, MediaPipe Hand Landmarker로 구현한 온디바이스 손 추적 MVP입니다.

[![Android](https://img.shields.io/badge/Android-15+-3DDC84?logo=android&logoColor=white)](https://developer.android.com/about/versions/15)
[![minSdk](https://img.shields.io/badge/minSdk-26-3DDC84)](https://developer.android.com/distribute/best-practices/develop/target-sdk)
[![Kotlin](https://img.shields.io/badge/Kotlin-1.9.24-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-2024.06-4285F4?logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)
[![CameraX](https://img.shields.io/badge/CameraX-1.4.0-3DDC84?logo=android&logoColor=white)](https://developer.android.com/training/camerax)
[![MediaPipe](https://img.shields.io/badge/MediaPipe-0.10.26.1-FF6F00)](https://ai.google.dev/edge/mediapipe/solutions/vision/hand_landmarker)
[![16KB Page Size](https://img.shields.io/badge/16KB%20Page%20Size-Compatible-2EA44F)](https://developer.android.com/guide/practices/page-sizes)
[![License](https://img.shields.io/badge/License-MIT-blue.svg)](#-license)

</div>

---

## ✨ 주요 특징

- **비접촉 클릭**: 검지를 구부렸다 펴는 제스처를 인식해 화면 터치 없이 클릭하거나 매크로를 실행합니다.
- **온디바이스 처리**: MediaPipe Hand Landmarker(`hand_landmarker.task`)로 손을 추적하며, 카메라 프레임은 기기 밖으로 전송하지 않습니다.
- **부드러운 커서**: `LowPassFilter2D`와 `animateFloatAsState`로 손 떨림을 줄이고, 검지 구부림/클릭 단계별 시각 피드백을 제공합니다.
- **사용자 캘리브레이션**: 중앙 고정 → 가장자리 트레이스 2-step 위저드로 손과 화면의 좌표 매핑을 보정합니다. (`offset/scale` DataStore 저장)
- **Vision 모드 전환**: 실행 중에도 `FAST / BALANCED / QUALITY` 입력 모드를 바꾸고, 모드별 성능 메트릭(`p95 ms`, drop)을 수집합니다.
- **동적 분석 주기**: 손 감지 상태와 처리 시간 EMA에 따라 분석 간격을 조절해 큐 적체와 발열을 줄입니다.
- **내부/외부 공통 제어 엔진**: 앱 내부 실행과 외부 앱 오버레이 실행이 같은 `AirTouchEngine`을 사용해 커서 튜닝, 캘리브레이션, 성능 보호 정책을 공유합니다.
- **운영을 고려한 구조**: 단일 `AuraUiState`와 `StateFlow` 기반 단방향 흐름, Firebase Analytics/Crashlytics/Remote Config 연동, 프리셋 기반 성능 튜닝을 지원합니다.

---

## 🎯 데모 시나리오

| 상황 | 사용 흐름 |
|------|-----------|
| 요리 중 레시피 조작 | 손이 젖어 있어도 카메라 앞에서 검지를 구부렸다 펴서 버튼을 누릅니다. |
| 발표 중 슬라이드 조작 | 폰을 거치해 두고 손을 들어 활성화 → 커서 이동 → 검지 구부리기 탭으로 조작합니다. |
| 책상 앞 원거리 조작 | 화면을 직접 만지지 않고 커서 위치를 확인한 뒤 검지 구부리기 탭을 실행합니다. |

---

## 🧠 동작 원리

```mermaid
flowchart LR
  Cam[CameraX<br/>ImageAnalysis<br/>RGBA 960×540] --> Analyzer[HandLandmarkAnalyzer<br/>주기 제한 / 메트릭]
  Analyzer --> Mp[MediaPipeHandLandmarkSource<br/>VIDEO + GPU/CPU 폴백<br/>풀 프레임 + rotationDegrees]
  Mp --> Engine[AirTouchEngine<br/>튜닝 / 캘리브레이션 / 성능 보호<br/>ProcessHandLandmarksUseCase]
  Engine --> VM[AuraViewModel<br/>StateFlow&lt;AuraUiState&gt;]
  Engine --> Service[AuraOverlayService<br/>ForegroundService + WindowManager]
  VM --> UI[Compose UI<br/>Cursor / PiP / 진단 패널]
  Service --> External[외부 앱 위 커서<br/>Accessibility 터치 주입]
```

핵심 설계 방향은 다음과 같습니다.

> **풀 프레임 + 회전 보정**으로 손 검출률을 먼저 확보하고, **EMA 기반 적응형 분석 주기**로 발열과 프레임 드랍을 줄입니다.

앱 내부 화면과 외부 앱 제어는 Android 생명주기 때문에 실행 표면이 다릅니다. 내부 실행은 Compose와 `CameraPipSection`을 사용하고, 외부 실행은 ForegroundService와 `WindowManager` 오버레이를 사용합니다. 대신 손맛을 결정하는 커서 프리셋, 스무딩, 검지 구부리기 탭 판정, 캘리브레이션, 축 반전, 자동 성능 보호 정책은 `AirTouchEngine`으로 모아 두 경로가 같은 튜닝을 따릅니다.

---

## 🏗️ 아키텍처 (Clean + MVVM)

```
presentation  ──▶  domain  ◀──  data
   (Compose)      (정책/유즈케이스)   (Camera/Vision/Storage)
```

| 레이어 | 역할 |
|--------|------|
| `ui/` | Compose 화면, ViewModel, 단일 `AuraUiState` |
| `domain/` | `AirTouchEngine`, `IndexTapGestureDetector`, `GestureStateMachine`, `LowPassFilter2D`, `ProcessHandLandmarksUseCase` |
| `data/` | `MediaPipeHandLandmarkSource`, `DataStoreSettingsRepository`, Firebase 연동, Remote Config |
| `camera/` | `CameraPreviewController`, `HandLandmarkAnalyzer` |
| `service/` | 외부 앱 제어용 ForegroundService, 시스템 오버레이 커서 |

확장 포인트:

- `HandLandmarkSource` 인터페이스를 통해 MediaPipe 외 다른 손 추적 모델로 교체할 수 있습니다.
- `TelemetryLogger` 추상화로 Logcat, Firebase, 자체 분석 시스템을 함께 사용할 수 있습니다.
- `RuntimeConfigProvider` 병합 계층에서 Local 설정과 Firebase Remote Config의 우선순위를 관리합니다.

---

## 🛠️ 기술 스택

- **언어/플랫폼**: Kotlin 1.9, AGP 8.4, JVM 17, `minSdk 26 / target 34`
- **UI**: Jetpack Compose (BOM 2024.06.00), Material 3
- **카메라**: AndroidX **CameraX 1.4.0** (16KB 페이지 정렬 대응)
- **비전**: **MediaPipe Tasks Vision 0.10.26.1** Hand Landmarker (VIDEO 모드, GPU 실패 시 CPU 폴백)
- **저장소/설정**: AndroidX DataStore Preferences
- **운영**: Firebase Analytics / Crashlytics / Remote Config (선택)
- **테스트**: JUnit4 단위 테스트(검지 구부리기 탭, 필터 핵심 동작)

---

## 🚀 시작하기

### 요구사항

- Android Studio Koala 2024.1+ 또는 Hedgehog 이상
- JDK 17
- Android SDK 34, NDK 불필요

### 빌드 & 실행

```bash
git clone https://github.com/apkool12/mocom-aura.git
cd mocom-aura
./gradlew :app:assembleDebug
```

> 첫 빌드에서는 `preBuild` 단계에서 `hand_landmarker.task` 모델을 자동으로 내려받습니다. (`app/build.gradle.kts`의 `downloadHandLandmarkerModel` 태스크)

### 디바이스에서 확인

1. 카메라 권한을 허용합니다.
2. 중앙 원형 버튼을 눌러 **에어 터치**를 활성화합니다.
3. 상단 카메라 PiP에서 손이 인식되는지 확인합니다. (검지 라인 표시)
4. 검지를 구부렸다 펴며 **검지 구부리기 탭**을 테스트합니다.
5. 필요하면 설정에서 캘리브레이션, 민감도, 진단 패널을 확인합니다.

### 외부 앱에서 사용

1. 설정에서 **실제 터치 실행**을 켜고 Android 접근성 설정에서 `Aura Air Touch`를 활성화합니다.
2. 설정에서 **외부 앱에서 사용**을 켭니다. Android가 요청하면 “다른 앱 위에 그리기” 권한을 허용합니다.
3. 중앙 원형 버튼으로 에어 터치를 켜면 `AuraOverlayService`가 시작되고, 홈 화면이나 다른 앱 위에서도 같은 `AirTouchEngine` 튜닝으로 커서를 제어합니다.
4. 외부 오버레이가 실행 중일 때 앱 내부 PiP/Compose 커서는 숨겨져 커서가 중복 표시되지 않습니다.

---

## 📊 정량 지표 (운영 기준)

`AnalyzerMetrics`는 45프레임마다 텔레메트리를 남기며, 아래 지표를 P0 운영 기준으로 관리합니다.

| 지표 | 목표 | 의미 |
|------|------|------|
| 분석 처리 `p95 ms` | < 35ms | 손 검출 1회에 걸리는 처리 시간의 95퍼센타일 |
| `drop / frame` | < 0.05 | 큐 적체로 프레임이 버려지는 비율 (낮을수록 부드럽게 보임) |
| 클릭 성공률 | ≥ 95% | 의도한 검지 구부리기 탭이 클릭으로 이어지는 비율 |
| `NO_HAND` 회복 | < 1.5s | 손이 다시 화면에 들어왔을 때 인식이 회복되는 평균 시간 |

> 임계값은 설정 화면의 **보수 / 균형 / 민감** 프리셋으로 바로 바꿀 수 있으며, 변경값은 DataStore에 저장됩니다.

---

## 🔬 신뢰성 설계 포인트

- **단방향 흐름**: 손 좌표, 인식 상태, 세션 KPI는 모두 `StateFlow<AuraUiState>`를 통해 발행됩니다.
- **Lifecycle 안전성**: `ON_PAUSE/ON_RESUME` 시 Analyzer를 즉시 unbind/rebind해 백그라운드 누수를 막습니다.
- **Fail-safe**:
  - 카메라 바인딩에 실패하면 전면 카메라에서 후면 카메라로 폴백하고, 에뮬레이터 설정 안내를 표시합니다.
  - `noHandThresholdFrames`를 넘으면 `NO_HAND` 상태로 전환해 의도하지 않은 클릭을 막습니다.
- **16KB 페이지 정렬**: Android 15+ 기기 호환을 위해 CameraX 1.4.0 + MediaPipe 0.10.26.1 조합에서 ELF `PT_LOAD p_align ≥ 16KB`를 충족하도록 검증했습니다.
- **누적 트러블슈팅 로그**: 모든 P0/P1 이슈는 `docs/TROUBLESHOOTING.md`에 ID, 원인, 해결, 검증, 회귀 방지, Go/No-Go 기준으로 기록합니다.

---

## 🗂️ 프로젝트 구조

```text
Aura/
├── app/
│   └── src/main/java/com/eunsik/aura/
│       ├── MainActivity.kt
│       ├── camera/         # CameraPreviewController, HandLandmarkAnalyzer
│       ├── data/
│       │   ├── hand/       # MediaPipeHandLandmarkSource, DummyHandLandmarkSource
│       │   ├── settings/   # DataStore 기반 사용자 설정
│       │   ├── config/     # Local + Firebase Remote Config 병합
│       │   └── telemetry/  # Logcat / Firebase / Composite logger
│       ├── domain/
│       │   ├── airtouch/   # AirTouchEngine, 내부/외부 공통 튜닝 엔진
│       │   ├── gesture/    # IndexTapGestureDetector, GestureStateMachine
│       │   ├── filter/     # LowPassFilter2D
│       │   ├── usecase/    # ProcessHandLandmarksUseCase
│       │   └── model/      # HandLandmarks, VisionInputMode 등
│       ├── service/        # AuraOverlayService, AuraCursorOverlayView
│       └── ui/
│           ├── screen/     # AuraApp, CameraPipSection, DiagnosticsPanel
│           ├── viewmodel/  # AuraViewModel, AuraUiState
│           └── theme/
└── docs/
    ├── PRD.md                       # 제품 기획서
    ├── TECH_SPEC.md                 # 프로덕션 지향 기술 설계
    ├── TROUBLESHOOTING.md           # 누적 트러블슈팅 로그
    ├── RISK_AND_FAILURE_ANALYSIS.md
    ├── EXECUTION_DOC.md
    ├── COMMERCIALIZATION_NEXT_STEPS.md
    └── FIREBASE_SETUP.md
```

---

## 🧭 로드맵

- [x] CameraX + MediaPipe Hand Landmarker 온디바이스 추론
- [x] 검지 구부리기 히스테리시스 + debounce 클릭
- [x] 2-step 캘리브레이션, 커서 스무딩, 디버그 진단 패널
- [x] 카메라 PiP 오버레이 + 손 파이프 시각화
- [x] Android 15+ 16KB 페이지 정렬 대응
- [x] 내부 실행과 외부 앱 오버레이 실행의 공통 `AirTouchEngine` 튜닝 공유
- [ ] 매크로 재생 시 Accessibility 기반 **실제 OS 터치 입력**
- [ ] OneEuro 필터 옵션 / 저조도 모드 자동 전환
- [ ] 앱별 매크로 프로필 / 클라우드 동기화 (`docs/COMMERCIALIZATION_NEXT_STEPS.md`)

---

## 📚 추가 문서

| 문서 | 내용 |
|------|------|
| [`docs/PRD.md`](docs/PRD.md) | 제품 기획·KPI·MVP/확장 범위 |
| [`docs/TECH_SPEC.md`](docs/TECH_SPEC.md) | 아키텍처, 성능, 안정성 정책 |
| [`docs/TROUBLESHOOTING.md`](docs/TROUBLESHOOTING.md) | 발생 이슈 누적 로그(원인·해결·회귀방지) |
| [`docs/RISK_AND_FAILURE_ANALYSIS.md`](docs/RISK_AND_FAILURE_ANALYSIS.md) | 정확도/발열/배터리/권한 UX 리스크와 완화책 |
| [`docs/COMMERCIALIZATION_NEXT_STEPS.md`](docs/COMMERCIALIZATION_NEXT_STEPS.md) | 상용화 확장 로드맵 |
| [`docs/FIREBASE_SETUP.md`](docs/FIREBASE_SETUP.md) | Firebase 연동 가이드(선택) |

---

## 🔐 프라이버시

- 카메라 프레임은 **온디바이스 추론**에만 사용하며, 원본 이미지는 저장하거나 전송하지 않습니다.
- Firebase 연동(Analytics/Crashlytics/Remote Config)은 선택 사항이며, 설정하지 않아도 Logcat 기반 로깅으로 자동 폴백됩니다.

---

## 🤝 기여

이슈와 PR을 환영합니다. 동작이나 성능 문제를 보고할 때는 `docs/TROUBLESHOOTING.md`의 템플릿(증상, 재현 방법, 원인, 해결, 검증, 회귀 방지, Go/No-Go)에 맞춰 남겨 주시면 더 빠르게 확인할 수 있습니다.

---

## 📝 License

이 프로젝트는 학술/포트폴리오 목적의 MVP입니다. 별도 명시가 없다면 [MIT License](https://opensource.org/licenses/MIT)에 준해 개인 학습용으로 자유롭게 참고할 수 있습니다.

---

<div align="center">

**Aura**: 손을 들면 화면이 따라옵니다.  
Made with Jetpack Compose · CameraX · MediaPipe.

</div>
