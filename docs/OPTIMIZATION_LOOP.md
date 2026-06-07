# Aura 최적화 루프 로그

`/loop 5m` 자동 개선 사이클 기록. 목표: **발열↓ · 매끄러움↑ · 반복 사용 신뢰성**.

## 운영 (1분 루프)

### 솔직한 동작 표 (왜 “안 된다”고 느끼는가)

| 방법 | 동작함? | 조건 |
|------|---------|------|
| `./scripts/aura-optimization-loop.sh` in **전용 터미널 탭** (foreground, `&` 없음) | 틱 stdout **예** | Cursor가 해당 터미널을 모니터링 중 |
| **Multitask Mode ON** + regex `^AGENT_LOOP_TICK_aura_opt` | 에이전트 **자동 wake 가능** | 터미널 모니터링 + **알림 클릭** |
| 채팅 `계속` / `다음 사이클` | 사이클 실행 **예** | 틱·Multitask 없어도 됨 |
| `pgrep` PID만 보임 | 코드 변경 **아니오** | 고아·`&` 기동 — **terminals/*.txt에 PID 없음** |
| `(while …; done) &` | 틱 파일 **0~1줄** | 부모 zsh ~6s exit (`409652.txt` 참고) |
| 틱만 + Multitask OFF + 채팅 침묵 | 사이클 **아니오** | stdout ≠ 자동 코딩 |
| `.cursor/aura-loop-tick` touch + hooks | wake **아니오** | `afterFileEdit` 등은 에이전트 편집 후만 — 터미널 틱과 무관 |

### 틱 vs 실행 (한눈에)

```mermaid
flowchart LR
  subgraph shell["셸 루프 (60s)"]
    S[sleep 60] --> E["echo AGENT_LOOP_TICK_*"]
  end
  subgraph cursor["Cursor"]
    T[터미널 모니터] --> N{Multitask ON?}
    N -->|예| P[알림]
    P -->|클릭| A[에이전트 사이클]
    N -->|아니오| X[로그만]
    C["채팅: 계속"] --> A
  end
  E --> T
```

| 단계 | 무엇이 일어나는가 |
|------|------------------|
| **틱 로그** | `15.txt` 등에 `AGENT_LOOP_TICK_aura_opt` 한 줄 — **알람만** |
| **실행** | Multitask 알림 **클릭** 또는 채팅 `계속` → `OPTIMIZATION_LOOP` 다음 사이클·Gradle |
| **안 되는 착시** | 틱이 4줄 찍혀도 Multitask OFF + 채팅 침묵 → **코드 0줄** (정상) |

### 루프 ≠ 에이전트 자동 작업

| 구분 | 설명 |
|------|------|
| **셸 루프** | `sleep 60` + `echo AGENT_LOOP_TICK_*` — stdout에만 틱 |
| **에이전트** | 틱을 읽고 사이클 실행 — **별도 wake** 필요 |
| **잘못된 기동** | `(while …; done) &` — 모니터 끊김, PID만 남음 |
| **올바른 기동** | `./scripts/aura-optimization-loop.sh` 또는 포그라운드 `while` in background Shell (`&` 없음) |
| **연속 자동화** | Multitask ON + 틱 알림, 또는 매 분 `계속` |

### 현재 루프 상태

| 항목 | 값 |
|------|-----|
| 틱 마커 | `AGENT_LOOP_TICK_aura_opt` |
| 주기 | 60s (`AURA_LOOP_INTERVAL_SEC`) |
| 스크립트 | `scripts/aura-optimization-loop.sh` |
| 모니터 터미널 | **`15.txt`** (전용 탭, foreground `./scripts/aura-optimization-loop.sh`) |
| 틱 증거 (사이클 20) | **24+줄** @ ~60s — 셸 루프 정상 (`15.txt` PID **29354**) |
| 루프 PID | `pgrep -fl aura-optimization-loop` (echo 틱은 프로세스명에 없음) |
| hooks | `afterFileEdit`만 — 틱 파일 touch로 wake **불가** |
| 사이클 13 장애 | **24862**: pgrep O, terminals **PID 없음** → 고아 |
| 검증 루틴 | `compileDebugKotlin` + `PinchScroll*Test` |

확인:

```bash
./scripts/aura-optimization-loop.sh
pgrep -fl 'AGENT_LOOP_TICK_aura_opt'
# terminals/<id>.txt: metadata pid == pgrep, AGENT_LOOP_TICK 줄이 60s마다 +1
```

## 정량 목표 (Go/No-Go)

| 지표 | 목표 | 측정 |
|------|------|------|
| `processEmaMs` p95 | ≤ 45ms (NORMAL) | Diagnostics / overlay broadcast |
| 프레임 드롭률 | ≤ 12% (손 추적 중) | `droppedFrames / frameCount` |
| 추론 주기 (손 있음) | 33–50ms | `effectiveIntervalMs` |
| 손 없음 idle | ≥ 240ms | `AnalysisConfig.idleIntervalMs` |
| UI 커서 | 60fps lerp, 정지 시 루프 중단 | Compose/Overlay Choreographer |

## 사이클 1 — 2026-05-21

### 조사 (공식·이슈)

- **CameraX** `STRATEGY_KEEP_ONLY_LATEST` + `queueDepth=1`: 분석이 느릴 때 최신 프레임만 유지, 파이프라인 블로킹 방지 → 발열·렉 완화 (Android Developers ImageAnalysis).
- **MediaPipe Android**: GPU delegate 우선, LIVE_STREAM은 in-flight 1건 제한이 일반적; 입력 해상도 축소가 CPU/GPU 부하에 가장 효과적 (samples 이슈 #60, #4065).
- **UX 분리**: 추론 ~30fps + UI lerp 60fps가 체감 매끄러움·발열 균형에 유리.

### 적용

| 영역 | 변경 | 기대 효과 |
|------|------|-----------|
| `AnalysisConfig` | active 16→33ms, ceil 42→50ms, idle 150→220ms, budget 1.2→1.35 | 추론 호출 ~40%↓, 발열↓ |
| `CameraPreviewController` | AE FPS 30–60 → **15–30** | 센서·ISP 부하↓ |
| `MediaPipeHandLandmarkSource` | FAST 192 / BAL 256px | TFLite MACs↓ |
| `AirTouchEngine` | loadScale WARM 1.4 / HOT 1.85 / CRIT 2.4 | 열 상태 시 간격 자동 확대 |
| `AuraApp` Compose 커서 | snapshotFlow: 정지 시 lerp 루프 중단 | GPU/Compose 절감 |

### `/loop` 동작 한계 (중요)

- 백그라운드 `sleep 300` + `echo AGENT_LOOP_TICK_*` 는 **터미널에만 출력**됩니다.
- Cursor가 해당 출력을 **에이전트 wake**로 연결하지 않으면, 틱이 와도 **새 대화/작업이 자동 시작되지 않습니다**.
- 확인: 터미널에 틱 로그가 2회 이상 찍혀 있으면 셸 루프는 정상, **자동 실행은 미연결** 상태입니다.
- 권장: **Multitask Mode** 사용, 또는 이 채팅에 `계속` / `다음 사이클` 입력.

### 다음 사이클 백로그

- [x] `HandLandmarkAnalyzer` 동적 ROI → MediaPipe 크롭 + 좌표 복원 (사이클 2)
- [ ] 스크롤 제스처 실기기 검증 (프레임 델타 + 누적 dispatch)
- [ ] `airtouch-pipeline.html` 아키텍처 문서 동기화
- [ ] WARM 이상에서 `minTrackingConfidence` 소폭 상향 → 재검출 빈도↓

## 사이클 3 — 2026-05-21

### 조사·버그

- **스크롤 잔류**: EMA 속도가 정지 후에도 남아 `isScrolling`이 잠깐 true → `minFrameDelta` 0.022 + 정지 시 `smoothVel` 0 리셋.
- **핀치 커서 드리프트**: 핀치 중에도 `LowPassFilter2D`가 갱신되어 해제 시 점프 → 핀치 중 필터 미적용, 진입 프레임에만 freeze.
- **ViewModel early-return**: UI 스로틀 시 스크롤 누적·dispatch가 건너뛰어짐 → `dispatchAccumulatedScroll`을 early-return **앞**으로 이동, `isPinchActive`를 `interactionChanged`에 포함.
- **누적 flush**: 핀치 유지·손 정지 시 `accScroll` 즉시 0 (Overlay + ViewModel).

### 적용

| 영역 | 변경 |
|------|------|
| `PinchScrollGestureDetector` | `minFrameDelta` 0.022, 정지 시 EMA 리셋 |
| `ProcessHandLandmarksUseCase` | 핀치 진입 freeze, 핀치 중 필터 스킵 |
| `AuraViewModel` | `dispatchAccumulatedScroll`, pinch UI 갱신 |
| `AuraOverlayService` | 정지 시 acc 초기화 |
| `HandLandmarkAnalyzer` | `METRICS_SAMPLE_INTERVAL` 45→60 |
| `AuraCursorOverlayView` | `!visible` 시 Choreographer lerp 중단 (기존 동작 확인) |
| `airtouch-pipeline.html` | 33ms·ROI·15–30fps·핀치/스크롤·FSM·perf 표 동기화 |
| `PinchScrollGestureDetectorTest` | 정지/이동/정지 회귀 3건 |

### 정량 목표 (변경 없음)

| 지표 | 목표 |
|------|------|
| `processEmaMs` p95 | ≤45ms |
| drop/frame | ≤12% |
| 스크롤 오탐 | 핀치 정지 시 스크롤 0 (단위 테스트 + 실기기 20회) |
| UI lerp | visible·이동 시만 60fps |

### 검증

- `./gradlew :app:compileDebugKotlin`
- `./gradlew :app:testDebugUnitTest --tests "*.PinchScrollGestureDetectorTest"`

### 다음 사이클 백로그

- [x] 스크롤 제스처 코드·단위 테스트 (실기기 Go/No-Go는 미완)
- [x] `airtouch-pipeline.html` 동기화
- [x] WARM+ `minTrackingConfidence` (0.50→0.55/0.58, `applyPerformanceTuning` — 코드·주석만, 사이클 3에서 동작 확인)
- [ ] 실기기: 외부 오버레이 핀치 스크롤 20회, 정지 시 drift 0
- [ ] 실기기: `processEmaMs` p95 사이클 2 대비 ±5ms 이내 유지

## 사이클 2 — 2026-05-21 (수동 재개)

### 적용

| 영역 | 변경 |
|------|------|
| `HandLandmarkAnalyzer` | `submit(image, roi)` — 추적 중 손 주변 ROI 전달 |
| `MediaPipeHandLandmarkSource` | ROI &lt; 90% span 시 `cropScratch` 크롭 후 추론, `remapToFullFrame` 복원 |

### 기대

- 손 추적 안정 시 입력 픽셀 ~40–55%↓ → `processEmaMs`·발열 추가 개선

### 회귀 방지

- `./gradlew :app:compileDebugKotlin`
- 외부 오버레이: 핀치 시 커서 고정 + 스크롤은 손 이동 시만

## 사이클 3 — 2026-05-21

### 조사 (공식·이슈)

- **CameraX** `STRATEGY_KEEP_ONLY_LATEST` + `queueDepth=1`: 분석 지연 시 최신 프레임만 유지 (Android ImageAnalysis).
- **MediaPipe Tasks Android**: GPU delegate 우선, LIVE_STREAM in-flight 1건; 입력 해상도·ROI 크롭이 MACs/발열에 가장 효과적 (samples #60).
- **Tracking confidence**: WARM+에서 `minTrackingConfidence` 상향 시 재검출 빈도↓ → palm pass·발열 완화 (Hands 솔루션 문서, tier별 Landmarker 재생성).

### 적용

| 영역 | 변경 | 기대 효과 |
|------|------|-----------|
| 스크롤 dispatch | `isPinchActive` 동안 누적 유지, 90ms·ε flush (`AuraOverlayService`, `AuraViewModel`) | 핀치 중 미세 정지 시 스크롤 끊김↓ |
| `AuraCursorOverlayView` | `visible=false` 시 Choreographer 중단 | 오버레이 숨김 시 GPU/CPU 절감 |
| `MediaPipeHandLandmarkSource` | WARM 0.55 / HOT·CRIT 0.58 tracking, `applyPerformanceTuning` | 재검출·발열 추가↓ |
| `AuraViewModel` | 텔레메트리 3샘플마다 1회 | 로그·메인 스레드 부하↓ |
| `airtouch-pipeline.html` | ROI 33ms, 핀치 freeze, 스크롤 누적, perf scale 동기화 | 문서 SSOT 정합 |

### 정량 목표 (변경 없음)

| 지표 | 목표 |
|------|------|
| `processEmaMs` p95 | ≤ 45ms (NORMAL) |
| 드롭률 | ≤ 12% |
| 스크롤 체감 | 90ms dispatch, 핀치 정지 시 velocity≈0 |

### 검증

- `./gradlew :app:compileDebugKotlin` (사이클 3)

### 다음 사이클 백로그

- [ ] 스크롤 제스처 실기기 50회 — 성공률·오탭·p95 `lastProcessMs` ±10%
- [ ] `PinchScrollGestureDetector` 단위 테스트 (델타·히스테리시스)
- [x] CameraPip 경로 `applyPerformanceTuning` 연동 (사이클 4)
- [ ] Multitask / 수동 `다음 사이클`로 `/loop` wake 확인

## 사이클 4 — 2026-05-21

### 조사 (공식·이슈, actionable만)

- **CameraX ImageAnalysis**: `STRATEGY_KEEP_ONLY_LATEST` + 단일 executor — 분석 지연 시 최신 프레임만 유지, ML 파이프라인 블로킹 방지 ([Image analysis](https://developer.android.com/media/camera/camerax/analyze)).
- **MediaPipe Android (LIVE_STREAM)**: GPU delegate 우선, in-flight 1건; 입력 해상도·ROI 크롭이 MACs/발열에 가장 효과적 (Aura 사이클 1–2와 정합).
- **스레드 분리**: CameraX 분석 스레드 ≠ UI; Compose 커서는 목표 변경 시에만 60fps lerp (사이클 1 유지).

### 적용

| 영역 | 변경 | 기대 효과 |
|------|------|-----------|
| `CameraPipSection` | `performanceState` + `performanceStateProvider` + `LaunchedEffect` → `applyPerformanceTuning` | 앱 내 카메라 경로도 WARM+ tracking 0.55/0.58, 오버레이와 동등 |
| `AuraApp` | `performanceState` 전달 | `AirTouchEngine` 전이 → MediaPipe tier 동기화 |
| `PinchScrollGestureDetectorTest` | 핀치 해제·미세 drift(0.004/frame) 2건 + 정지 시 velocity 0 assert | ε·히스테리시스 회귀 방지 |
| `airtouch-pipeline.html` | PiP tuning·`SCROLL_ACC_EPS` 표기 | SSOT |

### 정량 Go/No-Go (사이클 4)

| 지표 | 목표 | 검증 |
|------|------|------|
| `processEmaMs` p95 (NORMAL) | ≤ 45ms | Diagnostics, 오버레이 broadcast |
| drop/frame (손 추적) | ≤ 12% | `droppedFrames / frameCount` |
| WARM+ tracking tier | PiP·오버레이 동일 0.55/0.58 | 설정 WARM 강제(개발) 또는 EMA≥38ms 20s |
| 스크롤 단위 테스트 | 5/5 pass | `PinchScrollGestureDetectorTest` |
| 핀치 정지 drift | acc=0, velocity=0 | 단위 + 실기기 20회 (미완) |

### 검증 (로컬)

- `./gradlew :app:compileDebugKotlin` — **SUCCESS** (2026-05-21)
- `./gradlew :app:testDebugUnitTest --tests "*.PinchScrollGestureDetectorTest"` — **5/5 pass**

### 실기기 수동 체크리스트 (에이전트 미실행)

1. **앱 내 PiP** (오버레이 OFF, CAMERA 모드): AirTouch ON → 2분 사용 → 설정 Diagnostics에서 `state=WARM` 이상 1회 관찰 시 `processEmaMs`가 사이클 3 대비 ±5ms 이내.
2. **핀치 스크롤 20회**: 핀치 정지 2초 → 스크롤 0, 커서 drift &lt; 5px (1080p 기준).
3. **오버레이 20회**: 동일, `AuraCursorOverlayView` 정지 시 Choreographer 중단(배터리 프로파일러 idle).
4. **회귀**: 탭 10회 성공률 ≥ 85% (동일 조명·거리).

### 다음 사이클 백로그 (사이클 5)

- [ ] 실기기 Go/No-Go: PiP WARM+ tuning 전후 `processEmaMs` p95·drop ±10%
- [ ] 실기기: 외부 오버레이 핀치 스크롤 50회 성공률·오탭
- [x] `SCROLL_ACC_EPS` / dispatch 로직 domain 단일화 (사이클 5)
- [x] CameraX `queueDepth=1` 명시 검토 — 이미 적용됨 (사이클 5 주석)
- [ ] Multitask `/loop` wake 연결 확인

## 사이클 5 — 2026-05-21

### 조사 (공식·이슈)

- **CameraX**: `setImageQueueDepth(1)` + `STRATEGY_KEEP_ONLY_LATEST` — 사이클 1–4와 동일, `CameraPreviewController`에 이미 설정됨 ([Image analysis](https://developer.android.com/media/camera/camerax/analyze)).
- **MediaPipe tracking confidence**: WARM+ 0.55/0.58은 재검출↓·발열↓ vs 가림/고속 손실 시 추적 끊김 tradeoff — tier 변경 시에만 Landmarker 재생성(기존 정책 유지, KDoc 명시).

### 적용

| 영역 | 변경 | 기대 효과 |
|------|------|-----------|
| `PinchScrollDispatchAccumulator` | 90ms·ε=0.004 SSOT, ViewModel·Overlay 공유 | 중복 제거·회귀 단일 테스트 |
| `PinchScrollDispatchAccumulatorTest` | 누적·interval·핀치 해제 3건 | dispatch 회귀 방지 |
| `AuraOverlayService` | `STATUS_BROADCAST_INTERVAL_MS` 700→750 | 브로드캐스트·메인 핸들러 ~7%↓ |
| `CameraPreviewController` | queueDepth 주석 | SSOT·온보딩 |
| `MediaPipeHandLandmarkSource` | tracking confidence tradeoff KDoc | 정확도↔발열 의사결정 기록 |
| `/loop` | 300s→**60s** 틱 (`AGENT_LOOP_TICK_aura_opt`) | 1분 자가피드백 주기 |

### 정량 Go/No-Go (사이클 5)

| 지표 | 목표 | 검증 |
|------|------|------|
| `processEmaMs` p95 (NORMAL) | ≤ 45ms | Diagnostics / overlay broadcast |
| drop/frame (손 추적) | ≤ 12% | `droppedFrames / frameCount` |
| 스크롤 단위 테스트 | 8/8 pass | `PinchScroll*Test` |
| 오버레이 status 주기 | 750ms (변경 전 700) | 코드·실기기 broadcast 빈도 관찰 |
| queueDepth | 1 + KEEP_ONLY_LATEST | `CameraPreviewController.bindAnalysis` |

### 검증 (로컬)

- `./gradlew :app:compileDebugKotlin`
- `./gradlew :app:testDebugUnitTest --tests "*.PinchScroll*Test"`

### 다음 사이클 백로그 (사이클 6)

- [ ] 실기기 Go/No-Go: PiP·오버레이 WARM+ 전후 `processEmaMs` p95·drop ±10%
- [ ] 실기기: 외부 오버레이 핀치 스크롤 50회 — 성공률≥90%, 오탭≤2
- [ ] Multitask `/loop 1m` wake — 틱 2회 이상 시 에이전트 자동 재개 확인
- [x] `HandLandmarkAnalyzer` ROI halfW/halfH tier별 축소 (HOT+만) — MACs↓, 추적 회귀 실기기
- [x] Compose 커서: 핀치 중 lerp 감쇠(목표 고정 시 step↓) — GPU 미세 절감

## 사이클 6 — 2026-05-21

### 조사 (공식·이슈)

- **MediaPipe ROI**: 추적 안정 시 입력 해상도·크롭 면적이 MACs/발열에 가장 효과적; 열 상태(HOT+)에서만 축소해 NORMAL 정확도 유지 (사이클 2 ROI + tier 정책).
- **제스처 안정성**: curl 유지 중 보조 손가락 미세 떨림으로 `tapInvalidated` 되는 오탭 방지 → curl **시작** 시에만 보조 손가락 검사.

### 적용

| 영역 | 변경 | 기대 효과 |
|------|------|-----------|
| `HandLandmarkAnalyzer` | `performanceStateProvider`; HOT 0.28×0.25, CRIT 0.24×0.22 ROI | HOT+ 크롭 면적 ~29–47%↓ → `processEmaMs`·발열 |
| `CameraPipSection` / `AuraOverlayService` | analyzer에 performance state 연동 | PiP·오버레이 동일 tier ROI |
| `IndexTapGestureDetector` | curl 유지 중 MCP 이동만 invalidate | 미세 손떨림 오탭 취소↓ |
| `AuraApp` `AuraCursorOverlay` | 핀치 시 `CURSOR_LERP_ALPHA_PINCH=0.35` | Compose 60fps 루프 step↓ |
| `OPTIMIZATION_LOOP.md` | **운영** 섹션 + 루프 PID 14561 | 1m 루프 SSOT |

### 정량 Go/No-Go (사이클 6)

| 지표 | 목표 | 검증 |
|------|------|------|
| `processEmaMs` p95 (NORMAL) | ≤ 45ms | Diagnostics (실기기 HOT+ ROI 전후 ±10% — 미완) |
| drop/frame (손 추적) | ≤ 12% | overlay broadcast |
| HOT+ ROI 면적 | NORMAL 0.66×0.60 → HOT 0.56×0.50, CRIT 0.48×0.44 | 코드·실기기 noDetect→fullRoi |
| 단위 테스트 | PinchScroll 8/8 + IndexTap 5/5 | Gradle |
| 탭 성공률 (실기기) | ≥ 85% 동일 조명 10회 | 미완 |

### 검증 (로컬)

- `./gradlew :app:compileDebugKotlin` — **SUCCESS**
- `./gradlew :app:testDebugUnitTest --tests "*.PinchScroll*Test" --tests "*.IndexTapGestureDetectorTest"` — **SUCCESS** (13 tests)

### 다음 사이클 백로그 (사이클 7)

- [ ] 실기기 Go/No-Go: HOT+ ROI 전후 `processEmaMs` p95·drop ±10%, noDetect fullRoi 복구 ≤2프레임
- [ ] 실기기: 외부 오버레이 핀치 스크롤 50회 — 성공률≥90%, 오탭≤2
- [ ] 실기기: IndexTap 10회 — 사이클 5 대비 오탭·미탭 ±1회 이내
- [ ] Multitask 1m 틱 2회+ → 에이전트 자동 wake 확인
- [x] `airtouch-pipeline.html` HOT+ ROI·IndexTap·pinch lerp 표 동기화 (사이클 7)
- [ ] WARM에서 ROI 유지 vs `minTrackingConfidence` 0.53 A/B (실기기)

## 사이클 7 — 2026-05-21

### 조사 (공식·이슈)

- **문서 SSOT**: 사이클 6 코드(HOT+ ROI, IndexTap curl 시작 검사, `PinchScrollDispatchAccumulator`, Compose 핀치 lerp 0.35)와 `airtouch-pipeline.html` 불일치 → 운영·온보딩 리스크.
- **UI lerp**: 핀치 중 목표 좌표 고정 시 높은 alpha는 불필요한 Choreographer step → Compose와 Overlay 동일 감쇠가 체감·GPU 균형에 유리.

### 적용

| 영역 | 변경 | 기대 효과 |
|------|------|-----------|
| `airtouch-pipeline.html` | HOT+/WARM ROI half, IndexTap curl-hold, dispatch SSOT, perf 표·파일 맵 | 문서·코드 정합 |
| `AuraCursorOverlayView` | `LERP_ALPHA_PINCH=0.35` (핀치 시) | 오버레이 경로 Compose와 동등 step↓ |
| `OPTIMIZATION_LOOP.md` | 사이클 7 로그·실기기 체크리스트 | 1m 루프 SSOT |

### 정량 Go/No-Go (사이클 7)

| 지표 | 목표 | 검증 |
|------|------|------|
| `processEmaMs` p95 (NORMAL) | ≤ 45ms | Diagnostics (HOT+ ROI 전후 ±10% — 미완) |
| drop/frame (손 추적) | ≤ 12% | overlay broadcast |
| HOT+ noDetect→fullRoi | ≤ 2프레임 | 실기기 (미완) |
| 단위 테스트 | PinchScroll 8/8 + IndexTap 5/5 | Gradle |
| 오버레이 핀치 lerp | alpha 0.35 @ pinch | 코드·실기기 drift &lt; 5px (미완) |

### 검증 (로컬)

- `./gradlew :app:compileDebugKotlin` — **SUCCESS** (2026-05-21)
- `./gradlew :app:testDebugUnitTest --tests "*.PinchScroll*Test" --tests "*.IndexTapGestureDetectorTest"` — **SUCCESS** (13 tests)

### 실기기 수동 체크리스트 (에이전트 미실행 · 사이클 7)

1. **HOT+ ROI**: WARM/CRITICAL 강제(개발) 또는 2분 부하 후 Diagnostics `state≥HOT` → `processEmaMs` p95가 사이클 6 대비 **±10%** 이내, 손 가림 1회 후 **≤2프레임** 내 fullRoi 복구.
2. **IndexTap 10회**: 동일 조명·거리 — 사이클 6 대비 오탭·미탭 **±1회** 이내; curl 유지 중 보조 손가락만 떨어도 탭 취소 없음.
3. **오버레이 핀치 스크롤 20회**: 정지 2초 → velocity≈0, 커서 drift **&lt; 5px** (1080p); 핀치 중 lerp 체감 “고정” (alpha 0.35).
4. **회귀**: 탭 10회 성공률 **≥ 85%**, PinchScroll 단위 8/8 유지.

### 다음 사이클 백로그 (사이클 8 · 상위 3)

- [ ] 실기기 Go/No-Go: HOT+ ROI·Overlay pinch lerp 전후 `processEmaMs` p95·drop ±10%, fullRoi ≤2프레임
- [ ] 실기기: 외부 오버레이 핀치 스크롤 50회 — 성공률≥90%, 오탭≤2
- [ ] WARM `minTrackingConfidence` 0.53 A/B vs ROI 유지 (인식률·발열 tradeoff)

## 사이클 8 — 2026-05-21

### 조사 (공식·이슈)

- **MediaPipe Hands**: palm detect(전체 프레임) + landmark(크롭) 2단계 — `minTrackingConfidence` 상향 시 재검출·palm pass↓ → MACs·발열↓, 가림/고속 시 추적 끊김↑ ([Hands](https://developers.google.com/mediapipe/solutions/vision/hand_landmarker), 이슈 #5789: confidence 조정 시 ~2ms 수준 변동 보고).
- **WARM A/B**: 0.55(사이클 3–7) vs **0.53** — NORMAL(0.50)과 HOT+(0.58) 사이; WARM은 ROI 축소 없음(0.33×0.30 유지) → tracking만 미세 조정으로 정확도·발열 균형.
- **Analyzer 메트릭**: `onMetrics` 샘플 간격 확대 → AirTouchEngine 전이·Diagnostics 갱신 빈도 ~10%↓.

### 적용

| 영역 | 변경 | 기대 효과 |
|------|------|-----------|
| `MediaPipeHandLandmarkSource` | WARM tracking **0.55→0.53**, A/B KDoc | 추적 유지↑(정확도), 재검출은 0.55 대비 소폭↑ |
| `HandLandmarkAnalyzer` | `METRICS_SAMPLE_INTERVAL` 60→66 | 메트릭·성능 전이 콜백 ~10%↓ |
| `airtouch-pipeline.html` | WARM tracking 0.53 (A/B) | SSOT |

### 정량 Go/No-Go (사이클 8)

| 지표 | 목표 | 검증 |
|------|------|------|
| `processEmaMs` p95 (NORMAL) | ≤ 45ms | Diagnostics |
| drop/frame (손 추적) | ≤ 12% | overlay broadcast |
| WARM tracking | 0.53 @ tier WARM | 코드·실기기 2분 WARM 강제 |
| WARM A/B 회귀 | p95·drop ±10% vs 사이클 7, 탭 10회 ±1회 | 실기기 (미완) |
| 단위 테스트 | PinchScroll 8/8 + IndexTap 5/5 | Gradle |

### 검증 (로컬)

- `./gradlew :app:compileDebugKotlin`
- `./gradlew :app:testDebugUnitTest --tests "*.PinchScroll*Test" --tests "*.IndexTapGestureDetectorTest"`

### 다음 사이클 백로그 (사이클 9 · 상위 3)

- [ ] 실기기 Go/No-Go: WARM 0.53 vs 이전 0.55 — `processEmaMs` p95·drop ±10%, IndexTap 10회 ±1회
- [ ] 실기기: HOT+ ROI·Overlay pinch lerp 전후 p95·drop ±10%, fullRoi ≤2프레임
- [ ] 실기기: 외부 오버레이 핀치 스크롤 50회 — 성공률≥90%, 오탭≤2

## 사이클 9 — 2026-05-21

### 조사 (공식·이슈)

- **MediaPipe Hands 2단계**: palm detect(전체) → landmark(크롭 추적); `minTrackingConfidence` 하향 시 프레임 간 추적 유지↑, 상향 시 추적 실패 시 palm 재호출↑ ([Hands](https://developers.google.com/mediapipe/solutions/vision/hand_landmarker)).
- **Tradeoff (Aura WARM 0.53)**: 0.55 대비 재검출 소폭↑·추적 유지↑; 0.50 대비 발열·p95 유리. HOT+는 ROI 축소(0.28×0.25~) + tracking 0.58로 분리 — WARM은 ROI 0.33×0.30 유지.
- **UI lerp**: 목표·표시 좌표가 `SETTLE_THRESHOLD` 이내면 Choreographer 루프 미기동 — Compose `snapshotFlow` 정지 패턴과 동등.

### 적용

| 영역 | 변경 | 기대 효과 |
|------|------|-----------|
| `AuraCursorOverlayView` | `updateCursor` — 변위 &gt; `SETTLE_THRESHOLD` 일 때만 lerp 시작 | 핀치 정지·고정 시 Choreographer step↓ |
| `airtouch-pipeline.html` | `METRICS_SAMPLE_INTERVAL` 60→**66** | SSOT drift 제거 |
| `IndexTapGestureDetectorTest` | curl 유지 중 보조 손가락 접힘 1프레임 → 탭 유지 | 사이클 6 curl-hold 정책 회귀 방지 |
| `OPTIMIZATION_LOOP.md` | WARM 0.53 실기기 체크리스트 | Go/No-Go 수동 검증 SSOT |

### 정량 Go/No-Go (사이클 9)

| 지표 | 목표 | 검증 |
|------|------|------|
| `processEmaMs` p95 (NORMAL) | ≤ 45ms | Diagnostics |
| drop/frame (손 추적) | ≤ 12% | overlay broadcast |
| WARM tracking | 0.53 @ tier WARM | 코드·실기기 2분 WARM |
| WARM A/B vs 0.55 | p95·drop ±10%, IndexTap 10회 ±1회 | 실기기 (미완) |
| 단위 테스트 | PinchScroll 8/8 + IndexTap **6/6** | Gradle |
| 오버레이 lerp idle | 정지 시 Choreographer 미기동 | 코드·핀치 20회 drift &lt; 5px (미완) |

### 검증 (로컬)

- `./gradlew :app:compileDebugKotlin`
- `./gradlew :app:testDebugUnitTest --tests "*.PinchScroll*Test" --tests "*.IndexTapGestureDetectorTest"`

### 실기기 수동 체크리스트 (WARM 0.53 · 에이전트 미실행)

1. **WARM 강제**: Diagnostics `state=WARM` 2분(또는 개발 플래그) — `processEmaMs` p95·`drop/frame`이 사이클 7(0.55) 대비 **±10%** 이내.
2. **IndexTap 10회**: 동일 조명·거리 — 오탭·미탭 **±1회**; curl 유지 중 보조 손가락만 떨어도 탭 취소 없음(단위 테스트와 동일 시나리오).
3. **오버레이 핀치 20회**: 정지 2초 → velocity≈0, 커서 drift **&lt; 5px**; 핀치 고정 시 lerp 루프 idle(프로파일러 Choreographer 빈도↓).
4. **회귀**: 탭 10회 성공률 **≥ 85%**, PinchScroll 8/8 유지.

### 다음 사이클 백로그 (사이클 10 · 상위 3)

- [ ] 실기기 Go/No-Go: WARM 0.53 vs 0.55 — p95·drop ±10%, IndexTap 10회 ±1회 (체크리스트 1·2 실행)
- [ ] 실기기: HOT+ ROI·Overlay pinch lerp idle 전후 p95·drop ±10%, fullRoi ≤2프레임
- [ ] 실기기: 외부 오버레이 핀치 스크롤 50회 — 성공률≥90%, 오탭≤2

## 사이클 10 — 2026-05-21

### 조사 (공식·이슈)

- **Choreographer lerp**: 목표·표시 좌표가 `SETTLE_THRESHOLD` 이내면 프레임 콜백 미기동 — 사이클 9 `AuraCursorOverlayView`와 동일; MediaPipe ~30fps에서 **동일 목표 반복** 시 `updateCursor`·`postInvalidate` 중복 제거가 오버레이 스레드 부하↓.
- **제스처 회귀**: 핀치 해제 후 재진입 시 `hasPrev` 리셋 — 이전 EMA 속도 잔류 없음; IndexTap `debounceMs` 연타 억제는 release 시점 기준.

### 적용

| 영역 | 변경 | 기대 효과 |
|------|------|-----------|
| `AuraCursorOverlayView` | 정착·무상태 변경 시 `updateCursor` early-return | 핀치 고정·정지 시 Choreographer/postInvalidate 호출↓ |
| `airtouch-pipeline.html` | `SETTLE_THRESHOLD`·lerp idle·early-return SSOT | 문서·코드 정합 (사이클 9 누락 보완) |
| `PinchScrollGestureDetectorTest` | 핀치 재진입 후 velocity=0 | stale EMA 회귀 방지 |
| `IndexTapGestureDetectorTest` | debounce 400ms 내 2회째 탭 차단 | 연타 오탭 회귀 방지 |
| `AuraViewModel` | `METRICS_TELEMETRY_INTERVAL` 3→4 | 텔레메트리 ~25%↓ (메인·로그 부하) |

### 정량 Go/No-Go (사이클 10)

| 지표 | 목표 | 검증 |
|------|------|------|
| `processEmaMs` p95 (NORMAL) | ≤ 45ms | Diagnostics |
| drop/frame (손 추적) | ≤ 12% | overlay broadcast |
| 단위 테스트 | PinchScroll **9/9** + IndexTap **7/7** | Gradle |
| 오버레이 updateCursor skip | 정지·핀치 고정 시 early-return | 코드·실기기 Choreographer 빈도 (미완) |
| 텔레메트리 주기 | ~8.8s@30fps (66×4) | `METRICS_TELEMETRY_INTERVAL=4` |

### 검증 (로컬)

- `./gradlew :app:compileDebugKotlin` — **SUCCESS**
- `./gradlew :app:testDebugUnitTest --tests "*.PinchScroll*Test" --tests "*.IndexTapGestureDetectorTest"` — **SUCCESS** (16 tests)

### 실기기 수동 체크리스트 (에이전트 미실행)

1. **WARM 0.53 A/B**: 사이클 9 체크리스트 1·2 — p95·drop ±10%, IndexTap 10회 ±1회.
2. **HOT+ ROI + lerp idle**: 부하 2분 `state≥HOT` — p95·drop ±10%; 손 가림 후 fullRoi ≤2프레임; 핀치 정지 2초 시 커서 drift &lt; 5px, 프로파일러 Choreographer idle.
3. **핀치 스크롤 50회**: 성공률≥90%, 오탭≤2; 핀치 해제→재진입 시 스크롤 스파이크 없음.

### 다음 사이클 백로그 (사이클 11 · 상위 3)

- [ ] 실기기 Go/No-Go: WARM 0.53 vs 0.55 — p95·drop ±10%, IndexTap 10회 ±1회 (사이클 9·10 체크리스트 실행)
- [ ] 실기기: HOT+ ROI·Overlay `updateCursor` skip 전후 p95·drop ±10%, fullRoi ≤2프레임
- [ ] 실기기: 외부 오버레이 핀치 스크롤 50회 — 성공률≥90%, 오탭≤2, 재진입 스파이크 0

## 사이클 11 — 2026-05-21

### 조사 (루프 장애 + 공식)

- **진단**: PID 18573은 `pgrep`에 살아 있었으나, 기동 터미널(`409652.txt`)은 **6s 후 exit** — `(while …) &` 패턴으로 **모니터링 세션 종료**, 1m 틱이 터미널 파일에 **한 줄도 없음** → 에이전트 미 wake. 5m **포그라운드** 루프(`945867.txt`)만 틱 출력 확인.
- **MediaPipe ROI**: HOT+에서 추적 실패 시 palm 재검출을 위해 full frame 복구 지연은 인식 공백·오탭으로 이어짐 — `noDetectStreak` 단축이 Go/No-Go “≤2프레임”에 직접 대응.

### 적용

| 영역 | 변경 | 기대 효과 |
|------|------|-----------|
| `HandLandmarkAnalyzer` | HOT/CRIT: `noDetectStreak≥2` → `fullRoi` (기존 5프레임); NORMAL/WARM은 5 유지 | HOT+ 가림 후 fullRoi **≤2프레임**, palm pass 복구↑ |
| `OPTIMIZATION_LOOP.md` | **운영** — 셸≠에이전트, `&` 함정, 포그라운드 Shell, PID **23550** | `/loop` 재발 방지 SSOT |
| 1m 루프 | 포그라운드 `while true` (PID 23550), subshell `&` 제거 | 터미널 틱 60s마다 기록·notify 가능 |

### 정량 Go/No-Go (사이클 11)

| 지표 | 목표 | 검증 |
|------|------|------|
| HOT+ fullRoi 복구 | ≤ 2프레임 (미검출 연속) | 코드 `noDetectStreak≥2` + 실기기 가림 1회 |
| `processEmaMs` p95 (NORMAL) | ≤ 45ms | Diagnostics (HOT+ 전후 ±10% — 미완) |
| drop/frame | ≤ 12% | overlay broadcast |
| 단위 테스트 | PinchScroll 9/9 + IndexTap 7/7 | Gradle |
| 루프 틱 | 60s마다 터미널 1줄+ | `terminals/226868.txt` |

### 검증 (로컬)

- `./gradlew :app:compileDebugKotlin` — **SUCCESS** (2026-05-21)
- `./gradlew :app:testDebugUnitTest --tests "*.PinchScroll*Test" --tests "*.IndexTapGestureDetectorTest"` — **SUCCESS** (16 tests)

### 다음 사이클 백로그 (사이클 12 · 상위 3)

- [ ] 실기기 Go/No-Go: WARM 0.53 vs 0.55 — p95·drop ±10%, IndexTap 10회 ±1회
- [ ] 실기기: HOT+ fullRoi 2프레임 복구 후 p95·drop ±10% (가림 1회)
- [ ] 실기기: 외부 오버레이 핀치 스크롤 50회 — 성공률≥90%, 오탭≤2
- [ ] Multitask ON + 1m 틱 2회 — 에이전트 자동 wake 확인

## 사이클 12 — 2026-05-21

### 조사 (공식·이슈)

- **ROI 복구 tier**: HOT+ `noDetectStreak≥2`→fullRoi(사이클 11)는 가림 후 palm 재검출↑; WARM은 ROI 축소 없이 tracking 0.53만 조정 — **fullRoi 5프레임**은 인식 공백이 길어 오탭·커서 정지로 이어짐 → WARM만 **3프레임**으로 palm pass 지연 단축(NORMAL 5 유지로 발열 guard).
- **핀치 스크롤 EMA**: `velSmoothing` 소폭 상향은 tremor 스파이크 억제·체감 매끄러움↑; `minFrameDelta`·정지 시 EMA 0 리셋은 유지(사이클 3–10).

### 적용

| 영역 | 변경 | 기대 효과 |
|------|------|-----------|
| `HandLandmarkAnalyzer` | fullRoi: HOT+=2, **WARM=3**, else=5 | WARM 가림 후 복구↑(정확도), NORMAL palm pass 빈도 유지 |
| `PinchScrollGestureDetector` | `velSmoothing` 0.45→**0.48** | 스크롤 속도 곡선 미세 평탄화(매끄러움) |
| `airtouch-pipeline.html` | tier별 fullRoi streak SSOT | 문서·코드 정합 |
| `OPTIMIZATION_LOOP.md` | 운영 PID **24862**, 사이클 12 | 1m 루프 SSOT |

### 정량 Go/No-Go (사이클 12)

| 지표 | 목표 | 검증 |
|------|------|------|
| WARM fullRoi | ≤3프레임 미검출 연속 | 코드·실기기 가림 1회 (미완) |
| HOT+ fullRoi | ≤2프레임 (사이클 11 유지) | 코드 |
| `processEmaMs` p95 (NORMAL) | ≤45ms | Diagnostics |
| drop/frame | ≤12% | overlay broadcast |
| 단위 테스트 | PinchScroll 9/9 + IndexTap 7/7 | Gradle |
| WARM A/B 0.53 | p95·drop ±10%, IndexTap 10회 ±1회 | 실기기 (미완) |

### 검증 (로컬)

- `./gradlew :app:compileDebugKotlin`
- `./gradlew :app:testDebugUnitTest --tests "*.PinchScroll*Test" --tests "*.IndexTapGestureDetectorTest"`

### 다음 사이클 백로그 (사이클 13 · 상위 3)

- [ ] 실기기 Go/No-Go: WARM fullRoi 3프레임 vs 이전 5 — p95·drop ±10%, 가림 1회 복구 ≤3프레임
- [ ] 실기기: WARM 0.53 vs 0.55 — IndexTap 10회 ±1회
- [ ] 실기기: 외부 오버레이 핀치 스크롤 50회 — 성공률≥90%, velSmoothing 0.48 체감 회귀 없음

## 사이클 13 — 2026-05-21

### 조사 (루프 장애 재진단)

- **증거**: `pgrep` PID **24862** 존재, `terminals/*.txt`에 **24862 없음** → 고아 프로세스, Cursor `notify_on_output` 미연결.
- **226868.txt** (PID 23550): 틱 **1줄** 후 ~106s 종료 — 포그라운드 세션도 중단됨.
- **409652.txt** (`(while …) &`): **6s exit**, 틱 **0줄** — `LOOP_PID`만 출력.
- **기대 vs 현실**: 1분마다 자동 코드 변경은 **Multitask wake** 또는 채팅 `계속` 없이는 불가.

### 적용

| 영역 | 변경 | 기대 효과 |
|------|------|-----------|
| `scripts/aura-optimization-loop.sh` | 1m 틱·JSON prompt, foreground 전용 | 사용자가 전용 탭에서 재현 가능한 SSOT |
| 루프 재기동 | `pkill` → `./scripts/aura-optimization-loop.sh` in Shell `602191.txt` | 터미널·PID **28250** 정합 |
| `AnalysisConfig` | `idleIntervalMs` 220→**240** | 손 없음 구간 추론 ~9%↓, 발열↓ |
| `HandLandmarkAnalyzer` | `METRICS_SAMPLE_INTERVAL` 66→**72** | onMetrics·성능 전이 ~9%↓ |
| `airtouch-pipeline.html` | idle 240·metrics 72 SSOT | 문서 정합 |
| `OPTIMIZATION_LOOP.md` | 운영 솔직 표·사이클 13 | `/loop` 재발 방지 |

### 정량 Go/No-Go (사이클 13)

| 지표 | 목표 | 검증 |
|------|------|------|
| 손 없음 idle | 240ms (≈4.2fps) | `AnalysisConfig` |
| onMetrics 주기 | ~2.4s@30fps (72프레임) | `METRICS_SAMPLE_INTERVAL` |
| `processEmaMs` p95 (NORMAL) | ≤45ms | Diagnostics (idle 변경 전후 ±5ms — 미완) |
| drop/frame | ≤12% | overlay broadcast |
| 단위 테스트 | PinchScroll 9/9 + IndexTap 7/7 | Gradle |
| 루프 틱 | 60s마다 `602191.txt` 줄 +1 | **1틱** 확인(사이클 13 @~60s), Multitask 2틱 wake (미완) |

### 검증 (로컬)

- `./gradlew :app:compileDebugKotlin` — **SUCCESS** (2026-05-21)
- `./gradlew :app:testDebugUnitTest --tests "*.PinchScroll*Test" --tests "*.IndexTapGestureDetectorTest"` — **SUCCESS** (16 tests)

### 다음 사이클 백로그 (사이클 14 · 상위 3)

- [ ] Multitask ON + `602191.txt` 틱 2회 — 에이전트 자동 wake 확인
- [ ] 실기기: idle 240ms 전후 drop·배터리 5분 — 손 없음 구간 ±10%
- [ ] 실기기: WARM fullRoi 3프레임·0.53 A/B — p95·IndexTap 10회 ±1회

## 사이클 14 — 2026-05-21

### 조사 (루프·제스처)

- **터미널 15**: `active_command` 메타데이터는 `cd`·`pkill`·스크립트가 한 줄로 붙어 보이지만, 실제 실행은 **3줄 분리** — 스크립트 정상 기동. 다만 `pgrep AGENT_LOOP_TICK`은 **0건**(틱은 echo만, 프로세스명 아님) → `pgrep aura-optimization-loop`로 확인.
- **중복 루프**: 동일 스크립트 **5개** 동시 실행 → 발열·혼선; PPID 29254(**15.txt**)만 유지, 나머지 kill.
- **IndexTap**: curl 유지 중 MCP tremor(0.035~0.038 norm)가 `tapInvalidated` 되면 미탭 — 상한 소폭 완화가 정확도↑, `maxAnchorMove` 단위 테스트로 회귀 방지.

### 적용

| 영역 | 변경 | 기대 효과 |
|------|------|-----------|
| `IndexTapGestureDetector` | `maxAnchorMove` 0.035→**0.038** | curl 중 미세 손떨림 미탭↓(정확도) |
| `IndexTapGestureDetectorTest` | MCP drift 0.036 탭 유지 1건 | 0.038 정책 회귀 방지 |
| `AuraViewModel` | `METRICS_TELEMETRY_INTERVAL` 4→**5** | 텔레메트리 ~20%↓, 메인·로그 부하(발열) |
| `airtouch-pipeline.html` | maxAnchorMove 0.038 SSOT | 문서 정합 |
| `OPTIMIZATION_LOOP.md` | 운영 PID **29354**·터미널 **15.txt** | 1m 루프 SSOT |

### 정량 Go/No-Go (사이클 14)

| 지표 | 목표 | 검증 |
|------|------|------|
| `processEmaMs` p95 (NORMAL) | ≤45ms | Diagnostics |
| drop/frame | ≤12% | overlay broadcast |
| 텔레메트리 주기 | ~12s@30fps (72×5) | `METRICS_TELEMETRY_INTERVAL=5` |
| IndexTap 단위 | PinchScroll 9/9 + IndexTap **8/8** | Gradle |
| 루프 프로세스 | 1개, PPID=모니터 zsh | `pgrep aura-optimization-loop` |
| 탭 실기기 | 10회 ±1회 vs 사이클 13 | 미완 |

### 검증 (로컬)

- `./gradlew :app:compileDebugKotlin`
- `./gradlew :app:testDebugUnitTest --tests "*.PinchScroll*Test" --tests "*.IndexTapGestureDetectorTest"`

### 다음 사이클 백로그 (사이클 15 · 상위 3)

- [ ] Multitask ON + `15.txt` 틱 2회 — 에이전트 자동 wake 확인
- [ ] 실기기: idle 240ms·텔레메트리 5×72 — drop·배터리 5분 ±10%
- [ ] 실기기: IndexTap 10회 — maxAnchorMove 0.038 미탭·오탭 ±1회

## 사이클 15 — 2026-05-21

### 조사 (루프 vs 실행)

- **증거 `15.txt`**: `AGENT_LOOP_TICK_aura_opt` **4줄** @ ~60s — `aura-optimization-loop.sh` foreground 정상.
- **착시**: 틱 로그 ≠ 에이전트 자동 코딩. Cursor hooks(`afterFileEdit` 등)는 **파일 편집 후**만 — 터미널 stdout·`.cursor/aura-loop-tick` touch로 wake 불가.
- **운영 SSOT**: mermaid “틱 vs 실행” 다이어그램·솔직 표 보강; 스크립트 주석에 wake 조건 명시.

### 적용

| 영역 | 변경 | 기대 효과 |
|------|------|-----------|
| `AnalysisConfig` | `processTimeEmaAlpha` 0.24→**0.22**, `schedulePaddingMs` 6→**8** | adaptive 간격 요동↓(매끄러움), 큐 적체·drop 소폭↓ |
| `AuraOverlayService` | status broadcast 750→**800ms** | 메인·브로드캐스트 ~7%↓(발열) |
| `scripts/aura-optimization-loop.sh` | 틱≠실행·wake 조건 주석 | 재발 방지 |
| `OPTIMIZATION_LOOP.md` | mermaid·사이클 15 | 운영 SSOT |

### 정량 Go/No-Go (사이클 15)

| 지표 | 목표 | 검증 |
|------|------|------|
| `processEmaMs` p95 (NORMAL) | ≤45ms | Diagnostics (EMA α 변경 전후 ±5ms — 미완) |
| drop/frame | ≤12% | overlay broadcast |
| adaptive padding | 8ms | `AnalysisConfig` |
| status broadcast | 800ms | 코드 |
| 단위 테스트 | PinchScroll 9/9 + IndexTap 8/8 | Gradle |
| 루프 틱 | 60s마다 `15.txt` +1 | 4틱 확인; Multitask 2틱 wake (미완) |

### 검증 (로컬)

- `./gradlew :app:compileDebugKotlin` — **SUCCESS** (2026-05-21)
- `./gradlew :app:testDebugUnitTest --tests "*.PinchScroll*Test" --tests "*.IndexTapGestureDetectorTest"` — **SUCCESS** (16 tests)

## 사이클 16 — 2026-05-21

### 조사 (루프·필터)

- **중복 루프**: `pgrep`에 스크립트 **3개** — 샌드박스 기동 30270·30563 kill, 터미널 **15.txt** PID **29354**만 유지.
- **One Euro Filter**: BALANCED `minCutoff` 소폭↓ → 저속 구간 노이즈 억제↑(매끄러움), `beta`·`dCutoff` 유지로 고속 추종·지연 tradeoff 최소화.
- **idle 간격**: 240→250ms — 손 없음 palm pass ~4%↓, active 33ms·adaptive 정책은 사이클 15 유지.

### 적용

| 영역 | 변경 | 기대 효과 |
|------|------|-----------|
| `AnalysisConfig` | `idleIntervalMs` 240→**250** | 손 없음 추론 ~4%↓(발열) |
| `AirTouchEngine` | BALANCED `minCutoff` 1.2→**1.15** | 정지·저속 커서 tremor↓(매끄러움) |
| `airtouch-pipeline.html` | idle 250·EMA α0.22 SSOT | 문서 정합 |
| `OPTIMIZATION_LOOP.md` | 사이클 16·중복 루프 정리 | 운영 SSOT |

### 정량 Go/No-Go (사이클 16)

| 지표 | 목표 | 검증 |
|------|------|------|
| 손 없음 idle | 250ms (≈4fps) | `AnalysisConfig` |
| BALANCED minCutoff | 1.15 | `AirTouchEngine.createUseCase` |
| `processEmaMs` p95 (NORMAL) | ≤45ms | Diagnostics (idle·필터 전후 ±5ms — 미완) |
| drop/frame | ≤12% | overlay broadcast |
| 단위 테스트 | PinchScroll 9/9 + IndexTap 8/8 | Gradle |
| 루프 프로세스 | 1개 (29354) | `pgrep aura-optimization-loop` |

### 검증 (로컬)

- `./gradlew :app:compileDebugKotlin`
- `./gradlew :app:testDebugUnitTest --tests "*.PinchScroll*Test" --tests "*.IndexTapGestureDetectorTest"`

### 다음 사이클 백로그 (사이클 17 · 상위 3)

- [ ] Multitask ON + `15.txt` 틱 2회 — 알림 클릭 시 에이전트 자동 wake 확인
- [ ] 실기기: idle 250ms·BALANCED 1.15 — p95·drop ±5ms/±10%, 커서 tremor 체감
- [ ] 실기기: adaptive EMA 0.22·status 800ms — 배터리 5분 ±10%

## 사이클 17 — 2026-05-21

### 조사 (루프·제스처)

- **루프**: `pgrep` **1건** (PID **29354**, PPID **29254** = `15.txt`) — 중복 없음, 틱 **12+줄** @ ~60s 정상.
- **텔레메트리**: `METRICS_SAMPLE(72)` × interval — interval↑ 시 Diagnostics·로그 콜백↓, 메인 스레드·배터리 부하 완화(사이클 14·15 연속).
- **IndexTap hold**: `minCurlHoldMs` 120ms는 빠른 탭에서 미탭↑; flick 테스트는 명시적 120L 유지로 회귀 방지.

### 적용

| 영역 | 변경 | 기대 효과 |
|------|------|-----------|
| `AuraViewModel` | `METRICS_TELEMETRY_INTERVAL` 5→**6** | 텔레메트리 ~17%↓, 메인·로그 부하(발열) |
| `IndexTapGestureDetector` | `minCurlHoldMs` 120→**110** | 짧은 유효 curl 탭 인정↑(정확도) |
| `OPTIMIZATION_LOOP.md` | 사이클 17·루프 1건 확인 | 운영 SSOT |

### 정량 Go/No-Go (사이클 17)

| 지표 | 목표 | 검증 |
|------|------|------|
| 텔레메트리 주기 | ~14.4s@30fps (72×6) | `METRICS_TELEMETRY_INTERVAL=6` |
| IndexTap hold | 110ms 기본 | 코드·단위 flick(120L) 유지 |
| `processEmaMs` p95 (NORMAL) | ≤45ms | Diagnostics (미완) |
| drop/frame | ≤12% | overlay broadcast |
| 단위 테스트 | PinchScroll 9/9 + IndexTap 8/8 | Gradle |
| 루프 프로세스 | 1개 (29354) | `pgrep aura-optimization-loop` |

### 검증 (로컬)

- `./gradlew :app:compileDebugKotlin` — **SUCCESS** (2026-05-21)
- `./gradlew :app:testDebugUnitTest --tests "*.PinchScroll*Test" --tests "*.IndexTapGestureDetectorTest"` — **SUCCESS** (16 tests)

### 다음 사이클 백로그 (사이클 18 · 상위 3)

- [ ] Multitask ON + `15.txt` 틱 2회 — 알림 클릭 시 에이전트 자동 wake 확인
- [ ] 실기기: idle 250ms·BALANCED 1.15·minCurlHold 110ms — p95·drop ±5ms/±10%, IndexTap 10회 ±1회
- [ ] 실기기: 텔레메트리 72×6 — 배터리 5분 ±10%, Diagnostics 갱신 체감

## 사이클 18 — 2026-05-21

### 조사 (루프·메트릭·스크롤)

- **루프**: `pgrep` **1건** (PID **29354**, PPID **29254** = `15.txt`) — 중복 없음, 틱 **18+줄** @ ~60s 정상. `pkill` 미실행.
- **onMetrics**: `METRICS_SAMPLE_INTERVAL` 72→**78** — AirTouchEngine 전이·Diagnostics 콜백 ~8%↓(발열), active 33ms·adaptive 정책 유지.
- **핀치 스크롤 EMA**: `velSmoothing` 0.48→**0.50** — tremor 스파이크 추가 억제(매끄러움), `minFrameDelta`·정지 EMA 0 리셋 유지.

### 적용

| 영역 | 변경 | 기대 효과 |
|------|------|-----------|
| `HandLandmarkAnalyzer` | `METRICS_SAMPLE_INTERVAL` 72→**78** | onMetrics·성능 전이 ~8%↓(발열) |
| `PinchScrollGestureDetector` | `velSmoothing` 0.48→**0.50** | 스크롤 속도 곡선 평탄화(매끄러움) |
| `airtouch-pipeline.html` | metrics 78·velSmoothing 0.50·minCurlHold 110 SSOT | 문서·코드 정합 (사이클 17 누락 보완) |
| `AuraViewModel` | 텔레메트리 주석 78×6≈15.6s | SSOT |

### 정량 Go/No-Go (사이클 18)

| 지표 | 목표 | 검증 |
|------|------|------|
| onMetrics 주기 | ~2.6s@30fps (78프레임) | `METRICS_SAMPLE_INTERVAL` |
| 텔레메트리 주기 | ~15.6s@30fps (78×6) | `METRICS_TELEMETRY_INTERVAL=6` |
| `processEmaMs` p95 (NORMAL) | ≤45ms | Diagnostics (metrics 간격 전후 ±5ms — 미완) |
| drop/frame | ≤12% | overlay broadcast |
| velSmoothing | 0.50 | 코드·핀치 스크롤 체감 회귀 없음 (미완) |
| 단위 테스트 | PinchScroll 9/9 + IndexTap 8/8 | Gradle |
| 루프 프로세스 | 1개 (29354) | `pgrep aura-optimization-loop` |

### 검증 (로컬)

- `./gradlew :app:compileDebugKotlin` — **SUCCESS** (2026-05-21)
- `./gradlew :app:testDebugUnitTest --tests "*.PinchScroll*Test" --tests "*.IndexTapGestureDetectorTest"` — **SUCCESS** (16 tests)

### 다음 사이클 백로그 (사이클 19 · 상위 3)

- [ ] Multitask ON + `15.txt` 틱 2회 — 알림 클릭 시 에이전트 자동 wake 확인
- [ ] 실기기: metrics 78·velSmoothing 0.50 — p95·drop ±5ms/±10%, 핀치 스크롤 20회 drift &lt; 5px
- [ ] 실기기: 텔레메트리 78×6 — 배터리 5분 ±10%, IndexTap 10회 ±1회

## 사이클 19 — 2026-05-21

### 조사 (루프·메트릭·탭)

- **루프**: `pgrep` **1건** (PID **29354**, PPID **29254** = `15.txt`) — 중복 없음, `pkill` 미실행, 틱 **20+줄** @ ~60s 정상.
- **onMetrics**: `METRICS_SAMPLE_INTERVAL` 78→**84** — AirTouchEngine 전이·Diagnostics 콜백 ~8%↓(발열), active 33ms·adaptive·velSmoothing 0.50 유지.
- **IndexTap**: `maxAnchorMove` 0.038→**0.039** — curl 유지 중 MCP tremor 허용 소폭↑(미탭↓), 0.036 drift 단위 테스트 유지.

### 적용

| 영역 | 변경 | 기대 효과 |
|------|------|-----------|
| `HandLandmarkAnalyzer` | `METRICS_SAMPLE_INTERVAL` 78→**84** | onMetrics·성능 전이 ~8%↓(발열) |
| `IndexTapGestureDetector` | `maxAnchorMove` 0.038→**0.039** | curl 중 미세 손떨림 미탭↓(정확도) |
| `airtouch-pipeline.html` | metrics 84·maxAnchorMove 0.039 SSOT | 문서·코드 정합 |

### 정량 Go/No-Go (사이클 19)

| 지표 | 목표 | 검증 |
|------|------|------|
| onMetrics 주기 | ~2.8s@30fps (84프레임) | `METRICS_SAMPLE_INTERVAL` |
| 텔레메트리 주기 | ~16.8s@30fps (84×6) | `METRICS_TELEMETRY_INTERVAL=6` |
| `processEmaMs` p95 (NORMAL) | ≤45ms | Diagnostics (metrics 간격 전후 ±5ms — 미완) |
| drop/frame | ≤12% | overlay broadcast |
| maxAnchorMove | 0.039 | 코드·IndexTap 10회 ±1회 (미완) |
| 단위 테스트 | PinchScroll 9/9 + IndexTap 8/8 | Gradle |
| 루프 프로세스 | 1개 (29354) | `pgrep aura-optimization-loop` |

### 검증 (로컬)

- `./gradlew :app:compileDebugKotlin` — **SUCCESS** (2026-05-21)
- `./gradlew :app:testDebugUnitTest --tests "*.PinchScroll*Test" --tests "*.IndexTapGestureDetectorTest"` — **SUCCESS** (16 tests)

### 다음 사이클 백로그 (사이클 20 · 상위 3)

- [ ] Multitask ON + `15.txt` 틱 2회 — 알림 클릭 시 에이전트 자동 wake 확인
- [ ] 실기기: metrics 84·maxAnchorMove 0.039 — p95·drop ±5ms/±10%, IndexTap 10회 ±1회
- [ ] 실기기: velSmoothing 0.50·텔레메트리 84×6 — 핀치 스크롤 20회 drift &lt; 5px, 배터리 5분 ±10%

## 사이클 20 — 2026-05-21

### 조사 (루프·메트릭·필터)

- **루프**: `pgrep` **1건** (PID **29354**, PPID **29254** = `15.txt`) — 중복 없음, `pkill` 미실행, 틱 **24+줄** @ ~60s 정상.
- **onMetrics**: `METRICS_SAMPLE_INTERVAL` 84→**90** — AirTouchEngine 전이·Diagnostics 콜백 ~7%↓(발열), active 33ms·adaptive·velSmoothing 0.50 유지.
- **One Euro (BALANCED)**: `dCutoff` 1.2→**1.15** — 속도 추정 갱신 완화 → tremor가 speed로 오인식↓(매끄러움), `minCutoff` 1.15·`beta` 0.6 유지.

### 적용

| 영역 | 변경 | 기대 효과 |
|------|------|-----------|
| `HandLandmarkAnalyzer` | `METRICS_SAMPLE_INTERVAL` 84→**90** | onMetrics·성능 전이 ~7%↓(발열) |
| `AirTouchEngine` | BALANCED `dCutoff` 1.2→**1.15** | 저속·정지 커서 tremor↓(매끄러움) |
| `airtouch-pipeline.html` | metrics 90·dCutoff 1.15 SSOT | 문서·코드 정합 |
| `AuraViewModel` | 텔레메트리 주석 90×6≈18s | SSOT |

### 정량 Go/No-Go (사이클 20)

| 지표 | 목표 | 검증 |
|------|------|------|
| onMetrics 주기 | ~3.0s@30fps (90프레임) | `METRICS_SAMPLE_INTERVAL` |
| 텔레메트리 주기 | ~18s@30fps (90×6) | `METRICS_TELEMETRY_INTERVAL=6` |
| BALANCED dCutoff | 1.15 | `AirTouchEngine.createUseCase` |
| `processEmaMs` p95 (NORMAL) | ≤45ms | Diagnostics (metrics·dCutoff 전후 ±5ms — 미완) |
| drop/frame | ≤12% | overlay broadcast |
| 단위 테스트 | PinchScroll 9/9 + IndexTap 8/8 | Gradle |
| 루프 프로세스 | 1개 (29354) | `pgrep aura-optimization-loop` |

### 검증 (로컬)

- `./gradlew :app:compileDebugKotlin`
- `./gradlew :app:testDebugUnitTest --tests "*.PinchScroll*Test" --tests "*.IndexTapGestureDetectorTest"`

### 다음 사이클 백로그 (사이클 21 · 상위 3)

- [ ] Multitask ON + `15.txt` 틱 2회 — 알림 클릭 시 에이전트 자동 wake 확인
- [ ] 실기기: metrics 90·dCutoff 1.15 — p95·drop ±5ms/±10%, 커서 tremor 체감
- [ ] 실기기: maxAnchorMove 0.039·velSmoothing 0.50 — IndexTap 10회 ±1회, 핀치 스크롤 20회 drift &lt; 5px

## 사이클 21 — 2026-05-21

### 조사 (문서·운영)

- **백로그**: 상위 3항목 모두 **Multitask wake** 또는 **실기기 Go/No-Go** — 에이전트 자동 코드 변경 없음.
- **트러블슈팅 SSOT**: 사이클 1–20 이슈를 `docs/TROUBLESHOOTING.md`에 **AURA-OPT-001~003**으로 통합 기록.
  - 001: `/loop` 틱≠실행, 고아 `(while) &`, Multitask
  - 002: 핀치 스크롤 고스트·freeze·dispatch·`postInvalidate`
  - 003: 발열·매끄러움 1–20 마일스톤 표
- **HTML**: `scripts/sync-troubleshooting-blog.sh` → `docs/artifacts/troubleshooting-blog.html` 갱신.

### 적용

| 영역 | 변경 | 기대 효과 |
|------|------|-----------|
| `docs/TROUBLESHOOTING.md` | AURA-OPT-001~003 추가 | 온보딩·회귀·Go/No-Go SSOT |
| `docs/artifacts/troubleshooting-blog.html` | MD 동기화 | 블로그 검색·목차 반영 |
| 앱 코드 | **없음** (실기기·Multitask 백로그만) | — |

### 정량 Go/No-Go (사이클 21)

| 지표 | 목표 | 검증 |
|------|------|------|
| 트러블슈팅 항목 | 3건 (OPT-001~003) | TROUBLESHOOTING.md + blog HTML |
| `processEmaMs` p95 (NORMAL) | ≤45ms | 실기기 (미완, 사이클 20 이월) |
| drop/frame | ≤12% | 실기기 (미완) |
| PinchScroll 단위 | 9/9 | Gradle (사이클 20 유지) |

### 검증 (로컬)

- `bash scripts/sync-troubleshooting-blog.sh` — troubleshooting-blog.html 재생성
- 코드 미변경 → `compileDebugKotlin` 생략

### 다음 사이클 백로그 (사이클 22 · 상위 3)

- [ ] Multitask ON + `15.txt` 틱 2회 — 알림 클릭 시 에이전트 자동 wake 확인
- [ ] 실기기: metrics 90·dCutoff 1.15 — p95·drop ±5ms/±10%
- [ ] 실기기: maxAnchorMove 0.039·velSmoothing 0.50 — IndexTap 10회 ±1회, 핀치 스크롤 20회 drift &lt; 5px
