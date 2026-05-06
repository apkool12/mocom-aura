# Aura 상용화 확장 가이드

## 1) 기술 안정화 (지금 코드에서 바로 진행 가능)
- MediaPipe Hands 실제 연결: `MediaPipeHandLandmarkSource`의 fallback 로직을 MediaPipe 추론 결과 매핑으로 교체
- 좌표 보정: 기기/거리별 sensitivity 캘리브레이션 화면 추가
- KPI 대시보드: 인식률, 클릭 성공률, p95 지연, 프레임 드랍률 수집
- Vision 입력 모드(FAST/BALANCED/QUALITY) 실험 데이터 기반 기본값 고정

## 2) 제품 경험 강화
- 온보딩: 권한 요청 + 최적 조명/거리 안내
- 튜토리얼: 손 자세/핀치 동작 실시간 가이드
- 설정 화면: 민감도, 클릭 유지 시간, 커서 크기/색상 사용자 조절

## 3) 수익화 준비
- 프리미엄 기능 후보
  - 고급 제스처(더블핀치, 롱핀치, 스와이프)
  - 앱별 제스처 프로필
  - 클라우드 매크로 백업/동기화
- 결제: Google Play Billing 구독 모델 도입

## 4) 엔터프라이즈/상용 배포 관점
- 개인정보 정책: 카메라 프레임 온디바이스 처리 원칙 명시
- 보안: 로그 익명화, 민감 데이터 미저장 정책
- 접근성: 큰 포인터 모드, 색약 친화 테마, 진동/음성 피드백

## 5) 출시 운영
- 베타 트랙 운영(Closed testing): 기기별 호환성 매트릭스 구축
- Crash/ANR 모니터링: Firebase Crashlytics 도입
- 실험 운영: feature flag + 원격 설정으로 알고리즘 A/B 테스트
- 세션 요약 KPI(`duration_sec`, `click_count`, `hand_lost_count`, `tracked_frames`) 주간 리포트 자동화
- Firebase 설정/운영 절차는 `docs/FIREBASE_SETUP.md` 기준으로 고정
- 운영 진단 UI: 설정 화면에서 REMOTE/LOCAL/적용값 3열 비교를 상시 노출해 오버라이드 오작동을 즉시 탐지
- Remote Config 가용성 게이트: `remoteConfigAvailable=false`일 때 릴리즈 배포 전 점검 체크리스트 항목으로 강제
- 설정 진단 히스토리: 최근 세션 5회 KPI를 앱 내에서 확인해 현장 QA/데모 중 즉시 회귀 탐지
- 진단 사용성: 히스토리 항목 탭 상세(perfByMode)와 초기화 확인 다이얼로그를 기본 UX로 유지
- 운영 연속성: 세션 히스토리를 DataStore에 영속화해 앱 재시작 이후에도 QA 근거를 보존
- 운영 가시성: 선택 히스토리 하이라이트와 mode stats 가로 스크롤로 모바일 화면에서도 진단 정보 누락을 방지
- 기기군별 프리셋 가이드: 저가형 `보수`, 중급형 `균형`, 고성능형 `민감`을 기본값으로 시작하고 현장 로그로 보정
- 운영 지표: `perf_threshold_preset_applied.changed=false` 비율을 추적해 무의미 재적용 행동을 관리
