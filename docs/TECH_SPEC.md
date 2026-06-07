# Aura TECH SPEC (Production-oriented)

## 1) 전체 아키텍처 (Clean + MVVM)
- `presentation`: Compose UI + ViewModel + UI state
- `domain`: Gesture 정책, use case, 모델, 인터페이스
- `data`: Camera/Hand source 구현, 설정 저장, 로그 수집
- 의존 방향: presentation -> domain <- data

## 2) 모듈 구조
- `app` (entry + DI wiring)
- `core-model` (HandLandmarks, state 모델)
- `core-gesture` (IndexTapGestureDetector, smoothing/hysteresis)
- `core-vision` (CameraX analyzer, hand source adapter)
- `feature-main` (Aura main + cursor overlay)
- `feature-settings` (민감도/캘리브레이션)

## 3) 주요 컴포넌트
- Camera 처리:
  - CameraX Preview + ImageAnalysis
  - 동적 분석 주기(손 탐지 유무 기반)
  - ROI 적응 갱신으로 연산량 절감
- Gesture 인식:
  - 검지 구부림/펴짐 임계값 분리
  - debounce + 안정성(이동량) 조건
- Cursor 시스템:
  - 정규화 좌표 -> 화면 좌표 변환
  - EMA/Animatable로 부드러운 추종
  - 클릭 시 시각 피드백

## 4) 데이터 흐름 (Flow)
1. CameraX frame 수신
2. Hand source(MediaPipe)에서 landmark 추출
3. Gesture use case에서 상태 계산
4. ViewModel이 UI state 발행
5. Compose가 커서/인디케이터 렌더링

**시각화 artifact (HTML, SSOT 아님):** [docs/artifacts/airtouch-pipeline.html](artifacts/airtouch-pipeline.html) — 탭·SVG·튜닝 프롬프트 복사. 로컬에서 브라우저로 열기.

## 5) 상태 관리 전략
- 단일 `AuraUiState` + `StateFlow`
- 사용자 설정은 `DataStore`로 영속화
- 비동기 분석 이벤트는 단방향 데이터 흐름으로 반영
- 세션 진단 히스토리는 JSON 직렬화 후 DataStore에 저장/복원
- 히스토리 필터/선택 상태는 `rememberSaveable`로 보존하고, 필터 변경 시 범위 밖 선택 인덱스는 자동 해제

## 6) 성능 최적화 전략
- `STRATEGY_KEEP_ONLY_LATEST` 유지
- 추론 프레임레이트 제한(기본 10~15fps)
- ROI 가변 크기/위치 업데이트
- 성능 메트릭(p95 ms/drop/frame) 주기적 수집
- 성능 경고 임계치(avg/drop)는 설정 화면에서 조절 가능하며 DataStore로 영속화
- 임계치 프리셋(Conservative/Balanced/Sensitive)과 수동 조정(CUSTOM) 상태를 함께 제공

## 7) 배터리/발열 대응 구조
- 에어터치 OFF 시 Analyzer 완전 중단
- 손 미검출 시 분석 주기 하향
- 장시간 세션 시 thermal 상태 감지 후 자동 저전력 모드

## 8) Gesture 정확도 개선 방법
- OneEuro/EMA 필터 선택 가능화
- 개인별 calibration(손 크기/거리) 저장
- low-light confidence 하락 시 보수 모드 전환

## 9) 에러 처리/안정성 전략
- 권한 거부, 카메라 바인딩 실패, analyzer 예외 코드화
- 상태 전이 가드: lifecycle 변경 시 안전 unbind/rebind
- Fail-safe: N프레임 미검출 시 `NO_HAND` 강등
- 진단 파서 실패 시 UI는 `PARSE_ERR` fallback으로 표시하고 telemetry(`perf_parse_error`)를 남겨 운영 디버깅 가능하게 유지
- 경고 색상은 임계치 기반 규칙(OK/WARN/CRIT)으로 계산하며 샘플 칩으로 즉시 검증 가능
- 프리셋 적용 시 적용 전/후 임계치 diff를 UI에 노출해 튜닝 변경 영향도를 즉시 파악
- 프리셋 적용 이벤트(`perf_threshold_preset_applied`)에는 `changed=true/false`를 포함해 무의미한 재적용과 실제 변경을 구분
- 프리셋 액션은 500ms rate-limit으로 보호하며 연타 시 남은 대기(ms) 안내 메시지와 `perf_preset_rate_limited` telemetry(`preset`, `cooldown_ms`, `remaining_ms`)를 남김
- 성공 적용 직후 동일 500ms 구간에는 보수/균형/민감 `FilterChip`을 비활성화해 UI·로직 일치

## 10) 확장성 고려 설계
- `HandLandmarkSource` 인터페이스 유지로 MediaPipe/ML Kit 교체 가능
- Feature flag로 알고리즘 실험 분기
- Telemetry 이벤트 스키마 버저닝으로 분석 시스템 확장
- 설정 진단 패널은 모드 필터(ALL/DUMMY/CAMERA)로 현장 QA 탐색성을 확보
- 프리셋 적용 이벤트(`perf_threshold_preset_applied`)로 운영 단계 튜닝 이력 추적
