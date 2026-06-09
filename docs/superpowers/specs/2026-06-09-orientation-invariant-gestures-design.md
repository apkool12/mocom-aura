# 자세 불변 제스처 인식 + V↔스크롤 분리 — 설계

- 날짜: 2026-06-09
- 브랜치: `feat/orientation-invariant-gestures`
- 상태: 승인됨 (사용자 확정)

## 문제 정의

사용자 보고:

1. 손을 옆으로 눕히거나(인-플레인 회전), 손바닥을 앞뒤로 기울이거나(out-of-plane / foreshortening), 폰을 기울이거나 가로로 들거나, 손이 화면 중앙을 벗어나면 인식이 잘 안 된다 — **정면일 때만 잘 된다.**
2. V 제스처(매크로 트리거)가 검지+중지 스크롤과 겹쳐서 애매하게 오발동한다.

## 근본 원인

- 모든 제스처 기하 계산이 **2D 화면 투영 좌표**(`FingerPoint(x,y)`)로만 이뤄진다. `MediaPipeHandLandmarkSource.parseResult`가 MediaPipe의 `worldLandmarks()`(미터 단위 3D, hand-center 원점)를 **버리고** x,y만 파싱한다.
- 손 크기(`손목↔검지MCP`), 핀치 거리, 손가락 펴짐 비율이 전부 2D 투영값 → 손바닥이 카메라와 평행한 "정면"에서만 실제 기하와 일치. 기울이거나 회전하면 투영이 왜곡되어 임계값이 깨진다.
- 2D 거리 계산이 `scaleX`(폭)·`scaleY`(높이)로 비등방 보정되어, 손이 회전하면 같은 손가락 펼침도 다른 값으로 측정된다.
- `MacroGestureDetector`(V_SIGN = 검지+중지 펴서 **벌림**)와 `PinchScrollGestureDetector`(검지+중지 펴서 **붙임** + 던지기)가 **서로 다른 위치**(전자는 ViewModel/Service, 후자는 UseCase)에서 **배타 처리 없이 독립 실행** → 전이 구간 상호 오발동.
- 매크로 감지 코드가 `AuraViewModel`과 `AuraOverlayService`에 **중복**되어 있다.

## 채택 접근 (A): 3D world landmark 기하 + 제스처 중재 일원화

손바닥 앞뒤 기울임은 2D 투영으로는 원천적으로 복원 불가하므로, 제스처 **판정**은 3D world 좌표로, 커서 **위치**만 2D 화면 좌표로 분리한다.

### 데이터 흐름

```
MediaPipe → (2D landmarks + 3D worldLandmarks)
                 │
       ┌─────────┴──────────┐
   2D points            worldPoints(3D)
   (커서 화면 좌표)        (제스처 기하 — 자세 불변)
                 │
        HandGeometry (프레임당 1회, 3D 비율; 없으면 2D 폴백)
                 │
   ProcessHandLandmarksUseCase ← 모든 디텍터의 단일 중재점
   (tap · scroll · macro 전부 여기서 조율)
                 │
            TrackingDecision
                 │
         AirTouchEngine → ViewModel / OverlayService
```

## 컴포넌트별 변경

### (a) 데이터 모델 — `domain/model/HandLandmarks.kt`
- `data class Landmark3(val x: Float, val y: Float, val z: Float)` 신설.
- `HandLandmarks`에 `val worldPoints: List<Landmark3> = emptyList()` 추가.
- 비어 있으면 2D 폴백 신호.

### (b) MediaPipe 파싱 — `data/hand/MediaPipeHandLandmarkSource.kt`
- `parseResult`에서 `result.worldLandmarks().getOrNull(0)`을 동시 파싱하여 `worldPoints` 채움.
- world 좌표는 hand-center 원점·미터 단위 → 회전/미러 보정 불필요(거리·비율은 미러 불변). 2D points의 미러/회전 처리는 기존 유지.
- 21개 미만 또는 부재 시 `worldPoints = emptyList()`.

### (c) `HandGeometry` 신설 — `domain/geometry/HandGeometry.kt`
프레임당 1회 계산되는 값 객체. 다음을 제공:
- `is3D: Boolean`, `handScale: Float` (3D: |손목→중지MCP| 미터, 2D: |손목→검지MCP| 비등방 px).
- `normDist(i, j)`: `handScale` 정규화 거리.
- `straightness(mcp,pip,dip,tip)`: 현/호 비율(0..1) — 스케일·(3D)자세 불변.
- `extension(mcp, tip)`: `handScale` 정규화 직선 길이.
- `tipGap(i, j)`: 정규화 손끝 간격.
- 핀치 접촉거리(point-to-segment) 헬퍼.
- `companion fun of(landmarks): HandGeometry` — worldPoints 있으면 3D, 없으면 2D.
- **현재 4개 파일에 중복된** `handSize`/`hypot`/`scaleX,scaleY` 계산을 여기로 흡수.

### (d) 디텍터 리팩토링
- `ThumbIndexPinchTapDetector`, `PinchScrollGestureDetector`, `MacroGestureDetector`가 raw 좌표 대신 `HandGeometry` 소비.
- 상태머신·디바운스·히스테리시스 로직은 **유지**, 기하 계산만 교체.
- **2D 폴백 경로의 기존 임계값은 그대로 유지** → Dummy/모델없음/기존 단위테스트 무회귀. 3D 경로 임계값은 신규 튜닝 대상이며 자세 스윕 테스트로 검증.

### (e) 제스처 중재 일원화 — `domain/usecase/ProcessHandLandmarksUseCase.kt`
- `MacroGestureDetector` + `MacroGestureHold`를 UseCase로 이동(아키텍처 문서가 명시한 "UseCase가 모든 디텍터 조율"에 부합).
- `execute(landmarks, nowMs, armedTriggers: Set<MacroTriggerGesture> = emptySet())` — 바인딩된 트리거 집합만 홀드/발동(미바인딩 손모양으로 제어 마비 방지; Service 기존 동작 유지). 매크로 디버그 문자열은 항상 산출.
- `TrackingDecision`에 추가: `activeTriggerGesture`, `triggerProgress`, `triggerJustFired`, `suppressNormalInput`, `poseDebug`.
- `AuraViewModel`·`AuraOverlayService`의 **중복 매크로 감지 코드 삭제** → `decision` 필드만 소비. justFired 시 gesture→macro 매핑하여 재생.
- `AirTouchEngine.process(landmarks, nowMs, armedTriggers)`로 인자 전달.

### (f) V↔스크롤 분리 규칙 (둘 다 유지)
- **기하 히스테리시스 밴드**: 스크롤 핀치 진입 = 검지·중지 손끝 간격 `sep < S_close`; V 성립 = `sep > S_spread`; `S_close < S_spread`로 그 사이는 둘 다 무발동. (3D 정규화라 자세 무관)
- **시간적 상호 veto**: UseCase가 매크로 홀드 활성 중 tap/scroll 출력 0 억제, 스크롤 핀치 활성 중 매크로 홀드 진행 정지. (e) 일원화로 Service의 `detectAndRunMacro` 억제 로직을 UseCase가 흡수.
- V 판정에 손끝 간격 조건 추가 → 근접(스크롤 자세)이 V로 새지 않음.

## 오류/폴백 경로 (P0)

- worldPoints 부재(폴백·Dummy·모델없음) → 2D 경로, 동작 무변경.
- worldPoints degenerate(전부 0/NaN) → 해당 프레임 2D 폴백.
- 카메라 바인드/권한 경로 무수정.

## 테스트 & 측정 (무하드웨어, 결정론적)

- `data/hand/SyntheticHandLandmarks.kt`에 3D world 포즈 생성 + yaw/pitch 회전 행렬 헬퍼 추가.
- **자세 스윕 테스트**: yaw·pitch ∈ {0,±15,±30,±45}°에서 tap/scroll/V 분류 정확 — 전 케이스 통과.
- **교차 오발동 테스트**: "V+이동" → 스크롤 플링 0회; "핀치 플링" → V 발동 0회.
- **중앙 이탈 테스트**: 손 절대 위치 이동에도 제스처 동일 발동(world 좌표 위치 독립).
- 기존 2D 테스트 전부 유지(폴백 경로).

### 정량 목표
| 지표 | 목표 |
|------|------|
| yaw/pitch ±45° 클릭 성공 | ≥ 95% (자세 스윕 테스트 100% green) |
| yaw/pitch ±45° 스크롤·V 인식 | ≥ 90% |
| V↔스크롤 교차 오발동 | < 1% (테스트 0회) |
| p95 처리 ms | < 35ms 유지 (worldLandmarks는 모델이 이미 산출, 배열 읽기뿐) |
| NO_HAND 복구 | < 1.5s 유지 |

## 완료 조건

- 위 테스트 전부 green + `./gradlew :app:assembleDebug` 성공 + `./gradlew :app:testDebugUnitTest` 성공.
- `docs/TROUBLESHOOTING.md`에 인식 정확도(P0) 항목 추가 + 블로그 HTML 재생성(`python3 docs/artifacts/build_troubleshooting_blog.py`).
- 레이어 분리(presentation/domain/data) 및 인터페이스 기반 확장성 유지.
