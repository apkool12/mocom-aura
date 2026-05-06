# Aura (MVP)

대학 모바일 컴퓨팅 과제 시연용 `Aura` 앱입니다.  
Jetpack Compose UI + 더미/카메라 모드 전환 + CameraX 분석 구조 + 제스처 안정화 로직을 포함합니다.

## 프로젝트 구조

```text
Aura/
├── settings.gradle.kts
├── build.gradle.kts
├── gradle.properties
└── app/
    ├── build.gradle.kts
    ├── proguard-rules.pro
    └── src/main/
        ├── AndroidManifest.xml
        └── java/com/eunsik/aura/
            ├── MainActivity.kt
            ├── camera/
            │   ├── CameraPreviewController.kt
            │   └── HandLandmarkAnalyzer.kt
            ├── data/hand/
            │   ├── DummyHandLandmarkSource.kt
            │   ├── HandLandmarkSource.kt
            │   └── MediaPipeHandLandmarkSource.kt
            ├── data/settings/
            │   ├── DataStoreSettingsRepository.kt
            │   ├── SettingsRepository.kt
            │   └── UserSettings.kt
            ├── data/config/
            │   ├── FirebaseRemoteConfigProvider.kt
            │   ├── LocalRuntimeConfigProvider.kt
            │   ├── MergedRuntimeConfigProvider.kt
            │   └── RuntimeConfigProvider.kt
            ├── data/telemetry/
            │   ├── CompositeTelemetryLogger.kt
            │   ├── FirebaseTelemetryLogger.kt
            │   ├── LogcatTelemetryLogger.kt
            │   └── TelemetryLogger.kt
            ├── domain/
            │   ├── config/AuraConfigs.kt
            │   ├── filter/LowPassFilter2D.kt
            │   ├── gesture/GestureDetector.kt
            │   ├── gesture/GestureStateMachine.kt
            │   └── model/HandLandmarks.kt
            │   └── usecase/ProcessHandLandmarksUseCase.kt
            └── ui/
                ├── viewmodel/AuraViewModel.kt
                ├── screen/AuraApp.kt
                ├── theme/Color.kt
                ├── theme/Theme.kt
                └── theme/Type.kt
        └── test/java/com/eunsik/aura/
            └── domain/gesture/GestureDetectorTest.kt
        └── assets/README_HAND_LANDMARKER.md
└── docs/
    ├── COMMERCIALIZATION_NEXT_STEPS.md
    ├── EXECUTION_DOC.md
    ├── PRD.md
    ├── RISK_AND_FAILURE_ANALYSIS.md
    └── TECH_SPEC.md
```

## 파일별 역할

- `MainActivity.kt`: 앱 진입점, Compose `AuraApp()` 실행.
- `ui/screen/AuraApp.kt`: 메인 화면 UI, 활성화 버튼, 하단 카드 버튼, 커서 오버레이, 상태 바, 카메라 권한 요청.
- `ui/viewmodel/AuraViewModel.kt`: 에어 터치 on/off, 더미/카메라 모드 전환, 손 좌표/클릭 상태 관리.
- `domain/gesture/GestureDetector.kt`: 히스테리시스 + 안정성 검증 + 홀드 클릭 + debounce 처리.
- `domain/gesture/GestureStateMachine.kt`: 제스처 상태 전이 규칙 관리.
- `domain/filter/LowPassFilter2D.kt`: 커서 저역통과 필터(흔들림 완화).
- `domain/usecase/ProcessHandLandmarksUseCase.kt`: 랜드마크를 UI 상태 결정으로 변환하는 도메인 유즈케이스.
- `domain/model/HandLandmarks.kt`: 손 좌표/손 인식 상태 데이터 모델.
- `data/hand/DummyHandLandmarkSource.kt`: 발표용 가짜 손 좌표 생성.
- `data/hand/MediaPipeHandLandmarkSource.kt`: MediaPipe Hand Landmarker(`hand_landmarker.task`) 추론, 모델 없을 때만 밝기 데모 fallback.
- `domain/macro/AuraMacro.kt`: 에어 클릭 좌표 시퀀스 매크로 JSON 직렬화.
- `data/settings/*`: DataStore 기반 사용자 설정(onboarding, 추적 모드) 영속화.
- `data/settings/*`: DataStore 기반 사용자 설정(onboarding, 추적 모드, 클릭 hold, 스무딩, 캘리브레이션 오프셋/스케일) 영속화.
- `data/telemetry/*`: 운영 이벤트 로깅 추상화 및 기본 Logcat 구현.
- `data/telemetry/*`: Logcat + Firebase sink를 묶는 복합 텔레메트리 계층.
- `data/config/*`: 로컬/원격 확장 가능한 런타임 설정 프로바이더.
- `data/config/*`: Local + Firebase Remote Config 병합 기반 런타임 설정 계층.
- `camera/HandLandmarkAnalyzer.kt`: CameraX `ImageAnalysis` + 동적 주기 제한 + ROI 추적 + 성능 메트릭 로그.
- `camera/CameraPreviewController.kt`: Compose에서 CameraX Preview + Analyzer 바인딩.
- `ui/theme/*`: 다크 테마/색상 정의.
- `GestureDetectorTest.kt`: 클릭/디바운스 핵심 동작 단위 테스트.
- `docs/COMMERCIALIZATION_NEXT_STEPS.md`: 상용화 확장 로드맵.
- `docs/EXECUTION_DOC.md`: 서비스 수준 개발 실행 가이드.
- `docs/TECH_SPEC.md`: 프로덕션 지향 기술 설계 문서.
- `docs/PRD.md`: 제품 기획서(PRD).
- `docs/RISK_AND_FAILURE_ANALYSIS.md`: 냉정한 리스크/실패 가능성 분석.
- `.cursor/rules/aura-production-delivery.mdc`: Aura 프로젝트 전반에 적용되는 Cursor 룰.

## 현재 MVP 동작

- 다크 테마 Aura 메인 UI
- 중앙 원형 활성화 버튼 (활성화 시 글로우)
- 상단 도움말/메뉴 아이콘, 하단 카드 버튼 2개
- 메뉴 진입 설정 화면(실험 Vision 토글/기본 모드 선택/원격-로컬 비교)
- 카메라 권한 요청
- 플로팅 손 인식 상태 바
- 더미 모드 / 카메라 모드 전환 (FilterChip)
- 온보딩 완료 여부 및 추적 모드 DataStore 저장/복원
- 클릭 유지시간/커서 스무딩 설정값 실시간 조절 + 저장
- 캘리브레이션 모드(중앙 유지 샘플링)로 커서 오프셋 자동 보정
- X/Y 스케일 슬라이더로 캘리브레이션 2.0 미세조정
- 캘리브레이션 리셋 버튼 제공(오프셋/스케일 초기화)
- 캘리브레이션 2-step 위저드(중앙 고정 -> 가장자리 트레이스) 지원
- Vision 입력 모드 FAST/BALANCED/QUALITY 전환 지원
- Vision 모드별 성능 샘플 이벤트(`analyzer_metrics_sample`) 수집
- 세션 종료 시 mode별 성능 요약(perf_summary) 이벤트 포함
- 세션 종료 요약이 진단 패널에도 멀티라인으로 표시
- 세션 히스토리(최근 5회) DataStore 영속화 + 앱 재시작 복원
- 세션 히스토리 모드 필터(ALL/DUMMY/CAMERA) 지원
- 세션 히스토리 정렬 옵션(최신순/오래된순) 및 필터 결과 건수 표시
- 세션 히스토리 필터/선택 상태 유지(`rememberSaveable`) 및 필터 변경 시 인덱스 안전 보정
- 히스토리 항목 클릭 시 햅틱 피드백 + 선택 항목 배경 하이라이트 제공
- 성능 경고 임계치(avg/drop) 설정 슬라이더 + 샘플 칩 미리보기 제공
- 임계치 프리셋(보수/균형/민감) 선택과 `CUSTOM` 상태 표시 지원
- 기기군별 권장 시작 프리셋(저가형=보수, 중급형=균형, 고성능형=민감) 가이드 반영
- pinch 히스테리시스 + 0.5초 홀드 클릭 + debounce
- CameraX 분석 주기 제한(추적 여부 기반) + ROI 적응형 갱신 + 디버그 지표 표시
- lifecycle 대응(앱 pause/resume 시 세션 정리/재개)
- 세션 KPI 요약 로그(사용시간/클릭 수/손 미검출 횟수) 수집
- 세션 KPI에 tracked frame 수 포함
- Firebase Analytics/Crashlytics sink 연동(설정 미완료 시 자동 안전 fallback)
- Remote Config 가용 상태(`remoteConfigAvailable`) 기반 설정 화면 경고 표시
- 세션 히스토리 저장 포맷 JSON 직렬화 적용
- perf 요약 파싱 실패 시 `PARSE_ERR` fallback 칩으로 이상 데이터 탐지
- `perf_parse_error` telemetry에 화면/필터/정렬 메타데이터 포함
- mode stats 칩에 지연/드롭 임계치 기반 경고 색상 적용
- 임계치 값은 DataStore에 저장되어 재실행 후에도 유지
- 프리셋 적용 이벤트 `perf_threshold_preset_applied` 수집
- 프리셋 적용 시 스낵바 스타일 피드백 + 적용 전/후 임계치 diff 텍스트 표시
- 프리셋 재적용으로 값 변화가 없으면 `변경 없음` 중립 색상 피드백 제공
- 프리셋 버튼 연타는 500ms rate-limit으로 제한되며, 제한 시 남은 대기(ms) 안내 + `perf_preset_rate_limited`(remaining_ms) telemetry
- 프리셋 성공 적용 직후 500ms 동안 보수/균형/민감 칩 비활성화로 연타 방지

## 디버그 검증 시나리오

1. 앱 실행 후 카메라 권한 허용
2. 중앙 버튼으로 에어터치 활성화
3. 모드 칩을 눌러 `더미 모드 ↔ 실좌표 모드(카메라)` 전환
4. 하단 인디케이터에서 `손 인식 중/클릭 준비/클릭 실행` 상태 변화 확인
5. 디버그 텍스트에서 `frame/drop/ms/roi`가 갱신되는지 확인

## MediaPipe 모델

- `app/src/main/assets/hand_landmarker.task` — 빌드 시 없으면 `downloadHandLandmarkerModel` 태스크가 자동 다운로드(`preBuild` 연동).
- 카메라 모드에서 모델 로드 여부가 메인 화면에 표시됩니다.

## 매크로

- 「매크로 등록하기」에서 기록 시작 → 에어 클릭으로 탭 위치 누적 → 이름 입력 후 저장(DataStore `macros_json`).
- 재생: 커서가 저장 좌표를 순서대로 이동하며 클릭 플래시(실제 OS 터치 주입은 미포함).

## 다음 단계

1. 기기별 성능 튜닝(ROI 크기, confidence, 분석 주기, 전면 카메라 회전 보정)
2. 매크로 재생 시 Accessibility/GestureDescription 등 실제 터치 시뮬 검토
3. `docs/COMMERCIALIZATION_NEXT_STEPS.md` 순서로 제품화 확장
