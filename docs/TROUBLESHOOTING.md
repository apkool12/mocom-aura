# Aura Troubleshooting Log

이 문서는 Aura 개발/운영 중 발생한 문제와 해결 과정을 **누적 기록**한다.  
목표는 “데모 성공”이 아니라 **반복 사용 가능한 신뢰성**이며, 각 항목은 재현 조건과 반증(Go/No-Go) 기준을 포함한다.

---

## 템플릿 (항상 이 형식으로 추가)

- **ID**: TS-YYYYMMDD-###
- **증상**: 사용자에게 보인 현상/에러 메시지(원문 포함)
- **영향 범위**: 기기/OS/빌드/모드/재현율(%)
- **재현 절차**: 최소 단계
- **원인**: 1~3개로 압축 (코드/의존성/환경)
- **해결**: 변경 요약 + 핵심 파일/함수
- **검증**: 정량 지표(예: p95 ms, drop/frame, 성공률) + 빌드/런 확인
- **회귀 방지**: 체크리스트/자동화/가드
- **Go/No-Go**: 언제 다시 실패하면 롤백/재검토할지

---

## TS-20260514-001 — 시스템 오버레이 상의 손 스켈레톤 정확도(Offset) 불일치 이슈

- **ID**: TS-20260514-001
- **증상**
  - 시스템 전역 오버레이에서 손 스켈레톤(랜드마크 가이드)이 실제 손 위치보다 위로 치우쳐 보이거나 좌표가 어긋나 보이는 현상 보고.
- **영향 범위**
  - `AuraOverlayService` 기반 시스템 전역 에어 터치 오버레이 시각화.
- **재현 절차**
  - 외부 앱 제어 모드 활성화 후 시스템 화면에서 손을 상하좌우로 이동.
  - 기존: 9:20 등 긴 비율의 화면에서 스켈레톤이 실제 손보다 상단에 렌더링됨.
- **원인**
  - **로직 오류**: `applyAspectRatioCorrection` 함수 내에서 카메라와 화면의 종횡비 비교 조건에 따른 가로/세로 보정 비율(`ratioX`, `ratioY`) 계산이 반대로 되어 있었음.
  - **지표 불일치**: `resources.displayMetrics`를 사용해 화면 크기를 구할 때 네비게이션 바 등을 제외한 가용 영역만 반환되어 실제 전체 화면 좌표계와 미세한 차이 발생.
  - **보정 누락**: 커서에는 적용되던 반전(Invert) 및 보정 로직이 스켈레톤(랜드마크 리스트)에는 개별적으로 적용되지 않아 커서와 가이드가 따로 노는 현상 발생.
- **해결**
  - **비율 로직 교정**: `camAspect > screenAspect` 조건 시 `ratioY`(세로 보정)를 적용하도록 로직 수정.
  - **실제 치수 사용**: `WindowManager.currentWindowMetrics` (또는 `getRealMetrics`)를 사용하여 네비게이션 바를 포함한 실제 디스플레이 픽셀 크기 기준으로 보정.
  - **전체 보정 적용**: `HandLandmarks.points` 리스트의 모든 좌표에 대해 커서와 동일한 `applyAspectRatioCorrection`을 일괄 적용하여 시각적 정합성 확보.
  - 파일: `app/src/main/java/com/eunsik/aura/service/AuraOverlayService.kt`
- **검증**
  - `:app:assembleDebug` 성공
  - 이론적 계산 검증: 4:3 카메라(0.75) vs 9:20 화면(0.45) 환경에서 `ratioY = 0.45 / 0.75 = 0.6`이 정상 적용되어 Y축 좌표가 화면 중앙 방향으로 보정됨을 확인.
- **회귀 방지**
  - 화면 좌표 보정 함수(`applyAspectRatioCorrection`) 수정 시 커서와 스켈레톤 양쪽에 동일하게 적용되는지 상시 확인.
  - 기기별로 다른 종횡비(21:9, 4:3 태블릿 등) 대응을 위해 `screenSize()` 유틸리티의 정확성 유지.
- **Go/No-Go**
  - 보정 후에도 특정 기기에서 5% 이상의 오차가 관찰될 경우, `CameraX`의 `PreviewView` 내부 변환 행렬(`getSensorToViewTransformMatrix`)을 추출하여 수동 계산 대신 시스템 API 기반 매핑으로 전환 검토.

---

## TS-20260514-002 — PiP 카메라 스켈레톤이 실제 손보다 위로 치우쳐 표시됨 (MediaPipe 이중 회전 보정)

- **ID**: TS-20260514-002
- **증상**
  - 카메라 PiP 오버레이의 손 스켈레톤(21개 관절선)이 실제 손 위치보다 **위쪽**으로 치우쳐 렌더링되는 현상.
  - 손을 상하로 이동할수록 오차가 누적되어 화면 중앙 대비 상단부에서 특히 두드러짐.
- **영향 범위**
  - `CameraPipSection` PiP 오버레이 스켈레톤 렌더링 전체.
  - `AuraOverlayService` 시스템 전역 스켈레톤 렌더링.
  - 재현율: 전면 카메라 사용 시 100% (세로 화면 기준, rotationDegrees = 90 환경).
- **재현 절차**
  1. 에어 터치 활성화 후 PiP 카메라 영역에 손을 올림.
  2. 손을 화면 하단으로 내릴수록 스켈레톤은 실제 손보다 위쪽에 위치함을 육안으로 확인.
  3. `AnalyzerMetrics`의 검지 끝 좌표(ny)와 스켈레톤 렌더링 Y픽셀 좌표를 비교하면 상방 편차 확인 가능.
- **원인**
  - **이중 회전 보정 (Root Cause)**: `MediaPipeHandLandmarkSource.detectWithMediaPipe()`에서 `ImageProcessingOptions.setRotationDegrees(rotationDegrees)`를 통해 MediaPipe가 **내부적으로 회전 보정을 완료한 정규화 좌표(0~1)** 를 반환함. 그런데 `HandLandmarks.sourceRotationDegrees = rotationDegrees`로 저장하여, 렌더링 단계(`normToPreviewOffset`, `applyAspectRatioCorrectionOnly`)에서 **같은 회전을 한 번 더 적용**하는 이중 보정이 발생함 → Y축 좌표가 위쪽으로 지속적으로 편향.
  - **판별식 버그**: `normToPreviewOffset` 및 `applyAspectRatioCorrectionOnly`의 회전 여부 판별에 `((rotationDegrees % 180) + 180) % 180 != 0` 식을 사용하고 있었는데, 이 식은 `rotationDegrees = 180`일 때도 `rotated = false`를 올바르게 반환하지만 **음수나 예외 값에서 오동작**하며, 의도를 명확히 드러내지 못하는 코드였음.
- **해결**
  - **`MediaPipeHandLandmarkSource.detectWithMediaPipe()`** 수정:
    - `sourceRotationDegrees = rotationDegrees` → `sourceRotationDegrees = 0` 으로 고정.
    - MediaPipe가 회전 보정을 완료한 좌표를 반환하므로 렌더링 측에서 추가 변환 불필요.
  - **`CameraPipSection.normToPreviewOffset()`** 수정:
    - `val rotated = ((rotationDegrees % 180) + 180) % 180 != 0` → `val rotated = rotationDegrees == 90 || rotationDegrees == 270` 으로 명시적으로 교체.
    - 함수 앞에 좌표계 계약 주석 추가.
  - **`AuraOverlayService.applyAspectRatioCorrectionOnly()`** 수정:
    - 동일한 판별식 버그를 `rotationDegrees == 90 || rotationDegrees == 270` 으로 교체.
    - `sourceRotationDegrees = 0` 고정으로 인해 이 분기는 실질적으로 동작하지 않으나, 하위 호환성 보존 목적으로 코드 유지.
  - 핵심 파일/함수:
    - `app/src/main/java/com/eunsik/aura/data/hand/MediaPipeHandLandmarkSource.kt` — `detectWithMediaPipe()`
    - `app/src/main/java/com/eunsik/aura/ui/screen/components/CameraPipSection.kt` — `normToPreviewOffset()`
    - `app/src/main/java/com/eunsik/aura/service/AuraOverlayService.kt` — `applyAspectRatioCorrectionOnly()`
- **검증**
  - IDE 진단(`diagnostics`): 변경 3개 파일 모두 error 0건, warning 0건 확인.
  - `sourceRotationDegrees = 0` 고정 후 `normToPreviewOffset`은 항상 `rotated = false` 경로 → 분석 프레임 `imageW × imageH` 그대로 FIT_CENTER 매핑 (실기기 세로 화면 기준 올바른 경로).
  - 정량 기준: 스켈레톤 Y축 편차 육안 기준 **실제 손 위치 ±1cm 이내** 수렴 예상 (실기기 검증 필요).
- **회귀 방지**
  - MediaPipe `ImageProcessingOptions.setRotationDegrees()` 사용 시 반환 좌표는 이미 회전 보정 완료임을 주석으로 명시; `sourceRotationDegrees`를 0이 아닌 값으로 저장하는 PR은 코드 리뷰에서 차단.
  - 회전 판별식은 반드시 `rotationDegrees == 90 || rotationDegrees == 270` 형태로만 작성(암묵적 모듈로 연산 금지).
  - 향후 카메라 회전 관련 함수 수정 시 `sourceRotationDegrees = 0` 규약이 유지되는지 확인.
- **Go/No-Go**
  - 실기기 테스트 후 스켈레톤 Y축 편차가 **±1.5cm 초과** 또는 특정 기기에서 **재현율 > 20%** 이면, `PreviewView.getSensorToViewTransformMatrix()` 기반 좌표 매핑으로 전환 검토.
  - 후면 카메라(rotationDegrees = 0 or 180)에서도 동일 현상 발생 시, `mirrorHorizontal` 처리와 좌표 반환 경로를 별도 추적.

---

## TS-20260514-003 — PiP 스켈레톤 좌표가 실제 손 위치와 따로 노는 현상 (논리 해상도 불일치)

- **ID**: TS-20260514-003
- **증상**
  - 손이 인식은 되는데 PiP 오버레이의 스켈레톤이 실제 손 위치와 전혀 다른 곳에 그려짐.
  - 손을 화면 아래로 내릴수록 스켈레톤은 그와 반대로 위쪽에 머무는 경향.
  - TS-20260514-002에서 이중 회전 보정을 제거했음에도 오차가 여전히 잔존.
- **영향 범위**
  - `CameraPipSection` PiP 스켈레톤 전체.
  - 재현율: 전면 카메라 세로 화면 100% (rotationDegrees=90 환경).
- **재현 절차**
  1. 에어 터치 활성화 → 손을 PiP 카메라 영역 안에서 상하 이동.
  2. 스켈레톤이 실제 손을 따라가지 않고 PiP 박스 상단에 고착되거나 크게 어긋남.
- **원인**
  - **논리 해상도 불일치 (Root Cause)**:
    - `analysisImageWidth/Height`는 `ImageProxy` 원시 프레임 크기 (예: 640×480, 가로).
    - 전면 카메라 세로 화면에서 MediaPipe는 `rotationDegrees=90`을 내부 적용 후 좌표계가 **480×640(세로)** 기준인 좌표를 반환.
    - `normToPreviewOffset`은 `imageW=640, imageH=480` → 가로 비율(4:3)로 FIT_CENTER 계산 → 실제 세로(3:4) PiP 박스와 비율이 반전되어 Y축이 크게 어긋남.
  - **ViewModel 판별식 버그 잔존**:
    - `AuraViewModel.applyAspectRatioCorrection()`에서 `((rotationDegrees % 180) + 180) % 180 != 0` 구버전 식이 미수정 상태로 남아 있었음.
    - `sourceRotationDegrees = 0`이므로 결과적으로 항상 `rotated = false`가 되어 `camW=640, camH=480`으로 계산 → 위와 동일한 비율 오류.
- **해결**
  - **`HandLandmarks`에 `logicalWidth/logicalHeight` 필드 추가**:
    - MediaPipe 좌표의 기준이 되는 논리 해상도를 `HandLandmarks`에 포함.
    - 세로 화면(rotationDegrees=90/270): `logW = input.height, logH = input.width` (원시 640×480 → 논리 480×640).
    - 가로 화면(rotationDegrees=0/180): `logW = input.width, logH = input.height` (원시 그대로).
  - **`MediaPipeHandLandmarkSource.detectWithMediaPipe()`에서 논리 해상도 계산 후 저장**:
    - `val rotated = rotationDegrees == 90 || rotationDegrees == 270`
    - `logicalWidth = if (rotated) input.height else input.width`
    - `logicalHeight = if (rotated) input.width else input.height`
  - **`CameraPipSection` 스켈레톤 렌더링 수정**:
    - `lm.logicalWidth > 0`이면 `logicalWidth/Height`를 `imageW/imageH` 대신 사용.
    - fallback 경로(`logicalWidth == 0`)는 기존 `analysisImageWidth/Height` 유지.
  - **`AuraViewModel.applyAspectRatioCorrection()` 판별식 수정**:
    - `((rotationDegrees % 180) + 180) % 180 != 0` → `rotationDegrees == 90 || rotationDegrees == 270`.
  - 핵심 파일/함수:
    - `app/src/main/java/com/eunsik/aura/domain/model/HandLandmarks.kt` — `logicalWidth/logicalHeight` 필드 추가
    - `app/src/main/java/com/eunsik/aura/data/hand/MediaPipeHandLandmarkSource.kt` — `detectWithMediaPipe()`
    - `app/src/main/java/com/eunsik/aura/ui/screen/components/CameraPipSection.kt` — 스켈레톤 렌더링 블록
    - `app/src/main/java/com/eunsik/aura/ui/viewmodel/AuraViewModel.kt` — `applyAspectRatioCorrection()`
- **검증**
  - IDE 진단(`diagnostics`): 변경 4개 파일 모두 error 0건, warning 0건.
  - 수정 후 세로 화면(640×480 raw): `logW=480, logH=640` → `imageAspect=0.75(세로)` → FIT_CENTER 시 좌우 letterbox 발생 → PiP 박스 세로 비율과 일치.
  - 정량 기준: 스켈레톤과 실제 손의 Y축 편차 **±1cm 이내** 수렴 예상 (실기기 검증 필요).
- **회귀 방지**
  - `HandLandmarks`에 `logicalWidth/logicalHeight` 필드가 있으므로, 렌더링 시 반드시 이 값을 우선 사용.
  - `analysisImageWidth/Height`(= 원시 프레임 크기)를 스켈레톤 FIT_CENTER 계산에 직접 넣는 코드는 리뷰에서 차단.
  - 회전 판별식은 `rotationDegrees == 90 || rotationDegrees == 270` 형태만 허용.
- **Go/No-Go**
  - 실기기 테스트 후 스켈레톤 편차가 **±1.5cm 초과**이면 `PreviewView.getSensorToViewTransformMatrix()` 기반 행렬 매핑으로 전환 검토.
  - 후면 카메라(rotationDegrees=0)에서 동일 현상 발생 시 `logicalWidth/Height` 계산 경로 추가 검증.

---

## TS-20260514-004 — PiP 스켈레톤 좌표가 실제 손 위치와 따로 노는 현상 (수동 FIT_CENTER vs. PreviewView 실제 렌더링 불일치)

- **ID**: TS-20260514-004
- **증상**
  - 손이 인식되는데 PiP 스켈레톤이 실제 손 위치와 전혀 다른 곳에 렌더링됨.
- **영향 범위**: `CameraPipSection` PiP 스켈레톤 전체. 재현율 100%.
- **재현 절차**
  1. 카메라 모드 + 에어 터치 활성화 후 손을 PiP 영역에 올림.
  2. 스켈레톤이 실제 손을 따라가지 않고 완전히 다른 위치에 고정.
- **원인**
  - **Root Cause — `Canvas.size`가 `(0, 0)`으로 들어옴**: `normToPreviewOffset`에서 `boxW`, `boxH`가 0으로 전달되어 `offX = 996.0`, `offY = 525.0` 등 쓰레기값이 반환. Logcat 로그에서 `boxW=%.1f boxH=%.1f`가 포맷이 적용 안 된 재로 출력된 것으로 치음에 발견.
  - **수동 FIT_CENTER 계산 자체의 한계**: `PreviewView.ScaleType.FIT_CENTER`가 실제로 적용하는 스케일과 레이아웃을 수동으로 달슱하게 복제하는 것은 기기별 해상도에 따라 항상 오차가 남는다.
- **해결**
  - `PreviewView.outputTransform`을 사용하여 시스템이 제공하는 **센서 좌표 → View 픽셀 변환 행렬** 직접 활용.
    - `FIT_CENTER`, 미러링, 회전을 모두 포함한 정확한 변환.
    - `outputTransform == null`인 과도기에는 `logicalWidth/Height` 기반 FIT_CENTER fallback.
  - `PreviewView` 참조를 `remember { mutableStateOf<PreviewView?>(null) }`로 보관, `factory`에서 할당.
  - Canvas 내부 `mapPoint(nx, ny)` 함수: `sensorMatrix.mapPoints(floatArrayOf(nx, ny))` 으로 단일 호출로 변환 완료.
  - 핵심 파일: `CameraPipSection.kt` 전체 재작성
- **검증**
  - Logcat `AuraSkeleton` 태그: `outputTransform=OK` 확인 — 시스템 행렬 정상 로딩.
  - `Canvas | boxW=996.0 boxH=525.0 | outputTransform=OK` 로그 확인.
  - IDE diagnostics: error 0건.
  - 정량 기준: 실기기 테스트에서 스켈레톤 편차 **±1cm 이내** 수렵 예상.
- **회귀 방지**
  - `normToPreviewOffset`는 fallback 전용으로 유지; 주경로는 반드시 `outputTransform` 사용.
  - `PreviewView.scaleType` 변경 시 `outputTransform` 행렬이 자동 동기화되므로 별도 보정 불필요.
- **Go/No-Go**
  - `outputTransform`이 특정 기기에서 지속적으로 `null`이면 CameraX 버전 확인 후 최신 안정 버전으로 업그레이드.
  - 실기기 테스트 후 스켈레톤 편차가 **±1.5cm 초과**이면 `outputTransform.matrix`의 역행렬 vs. 순행렬 적용 방향 로그 추가 검토.

---

## TS-20260514-005 — 메인 버튼/바텀 패널 레이어와 고정 배치 문제

- **ID**: TS-20260514-005
- **증상**
  - “바텀 패널이 위 버튼에 가려져”
  - 온보딩/가이드 바텀 패널 위로 메인 Aura 로고와 버튼이 다시 그려짐
  - 상단 텍스트/권한/에러 문구가 바뀌면 중앙 Aura 버튼과 하단 액션 버튼 위치가 밀림
- **영향 범위**
  - 메인 화면 Compose UI
  - 온보딩/가이드 오버레이
  - 매크로 관리 바텀 패널
- **재현 절차**
  - 앱 메인 화면 진입
  - 온보딩/가이드 또는 매크로 패널 표시
  - 상단 문구, 권한 안내, 에러 메시지가 표시되는 상태를 전환
- **원인**
  - 오버레이가 같은 부모 `Box` 내부에서 메인 콘텐츠보다 먼저 그려져, 이후에 그려지는 로고/버튼이 패널 위에 올라옴
  - 메인 화면이 `Column + Spacer(weight)` 흐름으로 구성되어 상단 콘텐츠 높이 변화가 중앙/하단 버튼 배치에 영향을 줌
- **해결**
  - 온보딩/가이드 패널과 매크로 패널을 `Dialog(usePlatformDefaultWidth=false, decorFitsSystemWindows=false)` 기반 최상위 레이어로 이동
  - 패널 뒤쪽에 어두운 스크림/블러 레이어 추가
  - 메인 화면을 3개 독립 레이어로 분리:
    - 상단 헤더/상태 텍스트: `Alignment.TopCenter`
    - 중앙 Aura 버튼: `Alignment.Center`
    - 하단 카드 버튼: `Alignment.BottomCenter`
  - 파일:
    - `app/src/main/java/com/eunsik/aura/ui/screen/AuraApp.kt`
- **검증**
  - `./gradlew :app:compileDebugKotlin` 통과
  - 상단 텍스트/에러 표시 여부와 무관하게 중앙 Aura 버튼 및 하단 버튼 위치 고정 확인
- **회귀 방지**
  - 메인 화면의 핵심 조작 버튼은 `Column` 흐름 안에 넣지 말고 독립 `Box` 레이어로 배치
  - 전체 화면 패널/오버레이는 같은 화면 내부 z-order 경쟁 대신 `Dialog` 또는 동등한 최상위 레이어 사용
- **Go/No-Go**
  - 패널 위로 로고/버튼/커서가 다시 보이면 오버레이를 화면 내부 composable로 되돌린 변경을 우선 의심
  - 상단 문구 변경으로 버튼 좌표가 변하면 `Spacer(weight)` 기반 배치를 재검토

---

## TS-20260514-006 — PiP 스켈레톤과 실제 손 위치 불일치

- **ID**: TS-20260514-006
- **증상**
  - PiP 안에서 손은 보이지만 스켈레톤이 실제 손 위에 붙지 않음
  - 수동 좌표 보정 시 스켈레톤이 꺾이거나 손이 세로인데 가로로 누운 형태가 됨
  - 몇 초 뒤 관절 전체가 사라지고 손끝 점/일부 손바닥 선만 남음
- **영향 범위**
  - 카메라 추적 모드 PiP 프리뷰
  - MediaPipe 21개 손 관절 오버레이
- **재현 절차**
  - 카메라 추적 모드에서 에어 터치 활성화
  - 손바닥을 PiP 안에 두고 좌우/상하로 이동
  - 스켈레톤이 손에 붙는지, 21개 관절이 계속 표시되는지 확인
- **원인**
  - MediaPipe 좌표와 `PreviewView` 좌표를 수동 FIT_CENTER 수식으로 맞추려 하면서 회전/미러링/crop 기준이 섞임
  - `PreviewView.outputTransform`을 잘못 조합하거나 MediaPipe 회전 보정 좌표에 추가 회전 변환을 적용하면 형태가 꺾임
  - 자동 성능 보호가 `OverlayDetailLevel.LIGHT/MINIMAL`로 낮아지면 PiP 스켈레톤 일부 선/점만 표시됨
- **해결**
  - `Preview`와 `ImageAnalysis`를 같은 CameraX `ViewPort`에 묶기 위해 `UseCaseGroup` 사용
  - `ImageProxyTransformFactory`로 ImageAnalysis 출력의 `OutputTransform`을 얻고, `CoordinateTransform(source, previewView.outputTransform)`으로 PiP 스켈레톤 좌표 변환
  - `PreviewView`는 transform 정확도를 위해 `ImplementationMode.COMPATIBLE` 사용
  - 전면 카메라 좌우 미러링은 MediaPipe 좌표에서 미리 뒤집지 않고 PreviewView/CameraX transform 경로에 맡김
  - PiP 디버그/정합 단계에서는 `overlayDetailLevel`과 무관하게 21개 관절/20개 연결선을 항상 렌더링
  - 파일:
    - `app/src/main/java/com/eunsik/aura/camera/CameraPreviewController.kt`
    - `app/src/main/java/com/eunsik/aura/data/hand/MediaPipeHandLandmarkSource.kt`
    - `app/src/main/java/com/eunsik/aura/domain/model/HandLandmarks.kt`
    - `app/src/main/java/com/eunsik/aura/ui/screen/components/CameraPipSection.kt`
- **검증**
  - `./gradlew :app:compileDebugKotlin` 통과
  - 손바닥을 PiP 중앙/상하/좌우에 두었을 때 21개 관절이 실제 손 위에 붙는지 실기기 확인
  - 관절 일부만 사라지지 않고 전체 스켈레톤이 계속 표시되는지 확인
- **회귀 방지**
  - 스켈레톤 정합 문제를 고칠 때 `ProcessHandLandmarksUseCase`의 커서 좌표 보정과 섞지 말 것
  - PiP 오버레이는 CameraX 공식 transform 경로를 우선 사용하고, 수동 회전/미러링 수식은 fallback에만 둠
  - `OutputTransform` 필드를 추가/이동할 때 `@androidx.camera.view.TransformExperimental` opt-in 누락 여부 확인
- **Go/No-Go**
  - 스켈레톤이 손에 붙던 상태에서 커서 축만 틀리면 PiP 렌더링 코드를 수정하지 말고 커서 좌표 파이프라인만 수정
  - 스켈레톤이 다시 꺾이면 MediaPipe 좌표에 회전 역변환을 중복 적용했는지 확인

---

## TS-20260514-007 — 커서 이동 축이 90도 회전/좌우 반전됨

- **ID**: TS-20260514-007
- **증상**
  - “가로로 손을 이동해도 세로로 이동해”
  - 세로 이동은 되지만 가로 이동이 부자연스럽거나 곡선을 그리는 듯함
  - “오른쪽으로 움직이면 왼쪽으로, 왼쪽으로 움직이면 오른쪽으로”
- **영향 범위**
  - 카메라 추적 모드 커서 제어
  - 핀치 클릭 위치
  - 매크로 기록/재생 좌표
- **재현 절차**
  - 카메라 추적 모드에서 에어 터치 활성화
  - 손을 좌우로 천천히 이동
  - 커서가 좌우가 아닌 상하로 움직이거나 좌우 반대로 움직이는지 확인
- **원인**
  - PiP 스켈레톤은 CameraX transform을 타지만, 커서 제어는 `ProcessHandLandmarksUseCase`에서 MediaPipe `rawTip.x/y`를 그대로 사용함
  - MediaPipe는 `rotationDegrees`가 적용된 좌표를 반환하므로, 커서용 좌표는 화면 기준으로 별도 회전 보정이 필요함
  - 전면 카메라 UX에서는 커서용 X축 미러링도 별도 적용해야 사용자의 손 이동 방향과 화면 커서 방향이 일치함
- **해결**
  - `MediaPipeHandLandmarkSource`에서 실제 `image.imageInfo.rotationDegrees`를 `HandLandmarks.sourceRotationDegrees`에 저장
  - `ProcessHandLandmarksUseCase`에서 필터 적용 전 `rawPointToDisplayPoint()`로 커서용 좌표만 화면 기준 회전 보정
  - 화면 기준 좌표 변환 후 X축을 한 번 미러링하여 오른손 이동 방향과 커서 이동 방향 일치
  - 스켈레톤 렌더링 경로는 건드리지 않음
  - 파일:
    - `app/src/main/java/com/eunsik/aura/data/hand/MediaPipeHandLandmarkSource.kt`
    - `app/src/main/java/com/eunsik/aura/domain/usecase/ProcessHandLandmarksUseCase.kt`
- **검증**
  - `./gradlew :app:compileDebugKotlin` 통과
  - 손 오른쪽 이동 → 커서 오른쪽
  - 손 왼쪽 이동 → 커서 왼쪽
  - 손 위/아래 이동 → 커서 위/아래
  - PiP 스켈레톤은 손 위에 계속 정합
- **회귀 방지**
  - 스켈레톤 정합과 커서 제어 좌표를 같은 함수에서 동시에 보정하지 말 것
  - 커서 축 문제를 고칠 때 `CameraPipSection.mapPoint()`를 수정하면 스켈레톤이 다시 꺾일 수 있음
  - `sourceRotationDegrees`를 0으로 고정하면 커서 축이 다시 90도 돌아갈 수 있음
- **Go/No-Go**
  - 커서 축만 틀리면 `ProcessHandLandmarksUseCase.rawPointToDisplayPoint()`부터 확인
  - 스켈레톤까지 틀어지면 `CameraPipSection` 또는 `ImageProxyTransformFactory` 변경을 롤백/검토

---

## TS-20260506-001 — CameraX “unable to resolve camera” (에뮬레이터)

- **증상**
  - “Provided camera selector unable to resolve a camera for the given use case”
  - “카메라를 시작하지 못했습니다… 에뮬레이터는 Extended controls → Camera…”
- **영향 범위**
  - 에뮬레이터에서 웹캠이 연결되어 있어도 전면 카메라 선택이 실패하는 케이스
- **원인**
  - `CameraSelector.DEFAULT_FRONT_CAMERA`만 고정 사용 → 에뮬에서 웹캠이 후면으로만 노출될 수 있음
- **해결**
  - 전면 바인딩 실패 시 후면으로 폴백
  - 파일: `app/src/main/java/com/eunsik/aura/camera/CameraPreviewController.kt`
- **검증**
  - `:app:compileDebugKotlin` 통과
- **회귀 방지**
  - 카메라 바인딩 실패 시 selector/렌즈 방향 정보 로깅(추가 고려)
- **Go/No-Go**
  - 실기기에서 전면이 항상 필요한 UX(미러링) 요구가 강하면 “후면 폴백”을 설정 플래그로 격리

---

## TS-20260506-002 — 카메라 프리뷰가 “3초 단위 사진”처럼 끊김

- **증상**
  - 프리뷰가 연속 영상이 아니라 슬라이드쇼처럼 보임(체감 FPS 매우 낮음)
- **원인(복합)**
  - 프레임 처리 경로가 무거움: YUV→JPEG→Bitmap 디코드(또는 RGBA→픽셀 루프) + MediaPipe 추론
  - `ImageAnalysis` 주기 제한/큐 적체로 인해 프리뷰도 밀려 보일 수 있음(특히 에뮬)
- **해결(단계적)**
  - 분석 스트림을 `RGBA_8888`로 받아 JPEG 경로 제거
  - 분석 해상도 상한 설정(예: 640×360)
  - MediaPipe를 `RunningMode.VIDEO` + `detectForVideo()`로 전환
  - ROI 복사/Bitmap 생성 비용을 줄이기 위해 row-buffer/Bitmap 풀링 적용
  - 파일:
    - `app/src/main/java/com/eunsik/aura/camera/CameraPreviewController.kt`
    - `app/src/main/java/com/eunsik/aura/data/hand/MediaPipeHandLandmarkSource.kt`
    - `app/src/main/java/com/eunsik/aura/camera/HandLandmarkAnalyzer.kt`
- **검증(권장)**
  - `AnalyzerMetrics.lastProcessMs` p95, drop/frame, effectiveIntervalMs를 함께 확인
- **Go/No-Go**
  - VIDEO+GPU에서도 `lastProcessMs`가 50ms 이상(p95) 지속이면 모델/입력 파이프라인(네이티브/YUV direct) 재설계 필요

---

## TS-20260506-003 — 손 인식률 저하(미검출 빈번)

- **증상**
  - 손이 화면에 보여도 `NO_HAND`로 자주 떨어짐
- **원인**
  - 회전 정보 미전달 시 세로/회전 상태에서 검출률 급락 가능
  - ROI가 좁아진 상태에서 손이 살짝 벗어나면 재획득이 어려움
  - confidence 임계값이 높으면 저조도/역광에서 미검출 증가
- **해결**
  - `ImageProcessingOptions.rotationDegrees`를 `image.imageInfo.rotationDegrees`로 전달
  - 연속 미검출 시 ROI를 기본/풀프레임으로 확장하여 재획득률 상승
  - hand detection/presence/tracking 임계값을 인식률 우선으로 완화
  - 파일:
    - `app/src/main/java/com/eunsik/aura/data/hand/MediaPipeHandLandmarkSource.kt`
    - `app/src/main/java/com/eunsik/aura/camera/HandLandmarkAnalyzer.kt`
- **검증(권장)**
  - “손 있음(사용자 기준)” 대비 `isHandDetected` true 비율(%)을 60초 세션으로 측정
- **Go/No-Go**
  - 임계값 완화로 오검출이 클릭 오작동으로 이어지면, 도메인 상태머신에 “연속 N프레임 handDetected” 게이트 추가

---

## TS-20260506-004 — Android 15+ 16KB 페이지 정렬(Play Console 경고)

- **증상**
  - “APK app-debug.apk is not compatible with 16 KB devices… LOAD segments not aligned…”
  - 문제 라이브러리 예: `lib/arm64-v8a/libimage_processing_util_jni.so`, `lib/arm64-v8a/libmediapipe_tasks_vision_jni.so`
- **원인**
  - 포함된 네이티브 `.so`의 ELF LOAD segment 정렬(`p_align`)이 16KB 요구를 만족하지 않음
  - 실제로는 MediaPipe뿐 아니라 CameraX의 `libimage_processing_util_jni.so`도 관여
- **해결**
  - CameraX를 16KB 정렬 대응 버전으로 업그레이드(예: 1.4.0)
  - MediaPipe Tasks Vision도 16KB 대응 버전 사용
  - 파일: `app/build.gradle.kts`
- **검증**
  - APK 내부 `arm64-v8a` `.so`의 PT_LOAD `p_align >= 16384`를 스크립트로 확인
- **Go/No-Go**
  - Play Console에서 동일 경고가 재발하면 “문제 `.so`가 어느 dependency에서 왔는지”부터 역추적(Gradle transforms/zip 검사)

---

## TS-20260506-005 — 손 재획득 지연으로 인식률 체감 저하

- **증상**
  - 손이 잠깐 프레임 밖으로 나가거나 흔들리면 `NO_HAND`로 자주 떨어지고 복귀가 느림
- **영향 범위**
  - 카메라 추적 모드에서 급격한 손 이동/조명 변화 시 체감 인식률 하락
- **원인**
  - ROI 기반 단일 탐색만 수행하면, 현재 ROI에서 놓친 프레임이 연속되어 재획득이 늦어짐
- **해결**
  - 같은 프레임 내 2단계 탐색 추가:
    - 1차: 현재 ROI
    - 2차(실패 시): 기본 ROI 또는 full ROI 즉시 재시도
  - 추적 ROI 크기를 확대(halfW/halfH)하고, 미검출 시 ROI 확장 임계 프레임을 앞당김
  - 파일: `app/src/main/java/com/eunsik/aura/camera/HandLandmarkAnalyzer.kt`
- **검증**
  - `AnalyzerMetrics.retriedInFrame` 비율과 함께 `NO_HAND` 전환 빈도 감소 여부를 세션 기준으로 확인
  - 빌드: `:app:compileDebugKotlin` 통과
- **회귀 방지**
  - 재시도율이 과도하게 높고(`retriedInFrame` 지속), `lastProcessMs` p95가 상승하면 ROI/임계값 재조정
- **Go/No-Go**
  - p95 처리시간이 목표(예: 35ms) 초과로 발열/프레임 드랍이 커지면 “2단계 탐색 빈도”를 조건부로 제한

---

## TS-20260506-006 — 손이 보이는데도 검출 confidence 부족(인식률 낮음)

- **증상**
  - `NO_HAND`보다는 “손이 화면에 올라와 있는데도” 랜드마크가 자주 안 뜸(검출률 낮음)
- **원인 후보**
  - 입력 해상도가 낮아 손의 윤곽/관절 디테일이 부족
  - MediaPipe confidence 임계값이 보수적(저조도/역광/모션 블러에서 미검출)
- **해결**
  - MediaPipe 임계값 완화: detection/presence/tracking confidence를 0.35 → 0.20
  - 분석 해상도 상향(ResolutionSelector): 480×360 → 960×540
  - 파일:
    - `app/src/main/java/com/eunsik/aura/data/hand/MediaPipeHandLandmarkSource.kt`
    - `app/src/main/java/com/eunsik/aura/camera/CameraPreviewController.kt`
- **검증(권장)**
  - “손 있음” 상태에서 `isHandDetected=true` 비율(%)을 60초 세션으로 측정
  - `AnalyzerMetrics.lastProcessMs` p95가 목표를 초과하지 않는지 함께 확인
- **Go/No-Go**
  - 임계값 완화로 오검출이 클릭 오작동으로 이어지면, “연속 N프레임 검출” 게이트를 도메인 레이어에 추가

---

## TS-20260506-007 — ROI 크롭 + rotationDegrees 동시 사용으로 검출률 저하

- **증상**
  - 손이 PiP에 잘 보이는데도 랜드마크가 자주 안 잡힘
  - 잡혀도 좌표가 미묘하게 어긋난 듯한 동작
- **영향 범위**
  - 카메라 추적 모드 + 세로 화면(rotationDegrees != 0)
- **원인**
  - 우리는 ROI를 “센서 좌표(회전 전)” 기준 0~1로 잘라서 비트맵을 만든 뒤, MediaPipe에는 `ImageProcessingOptions.rotationDegrees`로 회전을 시켰음
  - MediaPipe 출력 좌표는 회전 후(업라이트) 좌표계지만, 우리는 그것을 다시 “센서 좌표 기준 ROI”로 매핑해 화면에 변환 → 좌표계가 어긋나 검출 자체가 적게 보고되기도 함
  - 또한 ROI를 너무 좁게 자르면 손목/손바닥 컨텍스트 손실로 confidence 하락
- **해결**
  - MediaPipe 입력 경로를 “풀 프레임 + rotationDegrees + 다운스케일(maxInputDim=512)”로 단순화
  - 분석기에서 ROI를 사용하지 않고 항상 `fullRoi`로 호출(검출률 최우선)
  - 미러링은 디스플레이 매핑 단계에서만 적용
  - 파일:
    - `app/src/main/java/com/eunsik/aura/data/hand/MediaPipeHandLandmarkSource.kt`
    - `app/src/main/java/com/eunsik/aura/camera/HandLandmarkAnalyzer.kt`
- **검증**
  - 빌드 통과(`:app:compileDebugKotlin`)
  - 동일 화면에서 같은 손 동작에 대한 `isHandDetected=true` 비율 비교 권장
- **회귀 방지**
  - 추후 ROI를 다시 도입하려면, “업라이트 좌표계”에서 정의하고 `setRegionOfInterest`(지원되는 경우만) 또는 비트맵 회전 후 크롭으로 일관되게 처리
- **Go/No-Go**
  - 풀 프레임 비용으로 `lastProcessMs` p95가 목표(예: 35ms)를 초과하면 다운스케일 maxInputDim을 384까지 낮추거나, 트래킹 안정화 후 ROI 힌트 도입을 재검토

---

## TS-20260511-001 — PiP 손 관절선이 실제 관절을 따라가지 않음

- **ID**: TS-20260511-001
- **증상**
  - “손 인식해서 하는 관절 모양 나오는거 … 선 나오는 것들이 내 관절 따라서 되면 좋겠어.”
  - 카메라 PiP 오버레이가 실제 손가락 뼈대가 아니라 엄지 끝-검지 끝 1개 선만 표시됨
- **영향 범위**
  - 카메라 추적 모드 PiP 오버레이
  - 기존 시각화 관절 연결 커버리지: 1개 선 / MediaPipe 21개 랜드마크, 20개 표준 연결
- **재현 절차**
  - 에어 터치 활성화
  - 손을 PiP 카메라 영역에 둠
  - 엄지와 검지 사이 굵은 선만 보이고 손목/손가락 관절선은 표시되지 않음
- **원인**
  - `HandLandmarks`가 `thumbTip`, `indexFingerTip` 두 점만 보존해 UI가 손 전체 관절 좌표를 알 수 없음
  - `CameraPipSection`이 두 점 사이 단일 스트로크만 렌더링
  - 회전된 분석 프레임의 표시 비율을 PiP 좌표 변환에 반영하지 않아 세로 화면에서 오버레이 어긋남 가능성이 있음
- **해결**
  - `HandLandmarks`에 MediaPipe 21개 랜드마크 `points`와 `sourceRotationDegrees` 추가
  - `MediaPipeHandLandmarkSource.detectWithMediaPipe()`에서 21개 좌표 전체를 보존하고, 클릭 판정용 엄지/검지는 기존 인덱스(4/8) 유지
  - `CameraPipSection`에서 MediaPipe 손 토폴로지 20개 연결을 선으로 그리고 21개 관절점을 표시
  - `CameraPipSection.normToPreviewOffset()`에서 `rotationDegrees`가 90/270도일 때 분석 프레임 가로/세로를 교환해 FIT_CENTER 매핑 보정
  - 파일/함수:
    - `app/src/main/java/com/eunsik/aura/domain/model/HandLandmarks.kt`
    - `app/src/main/java/com/eunsik/aura/data/hand/MediaPipeHandLandmarkSource.kt`
    - `app/src/main/java/com/eunsik/aura/ui/screen/components/CameraPipSection.kt`
- **검증**
  - `:app:compileDebugKotlin` 통과
  - `:app:testDebugUnitTest` 통과
  - IDE 진단: 변경 파일 linter error 0건
  - 정량 기준: 오버레이 연결 커버리지 1개 선 → 20개 표준 연결, 관절점 2개 → 21개 표시
- **회귀 방지**
  - 손 시각화 변경 시 `HandLandmarkTopology.LANDMARK_COUNT == 21` 및 `connections.size == 20` 기준 유지
  - 실기기 60초 세션에서 `AnalyzerMetrics.lastProcessMs` p95 < 35ms, `drop/frame < 0.05`, 관절선 체감 정합률 ≥ 95% 확인
- **Go/No-Go**
  - 관절선 정합률이 95% 미만이거나 세로 화면에서 3cm 이상 어긋나면 PreviewView 변환 행렬 기반 좌표 매핑으로 재설계
  - 21개 점 렌더링 후 `lastProcessMs` p95가 35ms를 초과하거나 `drop/frame`이 0.05를 넘으면 점/선 렌더링 두께와 분석 주기를 재조정

---

## TS-20260511-002 — `GestureDetectorTest` 첫 클릭 테스트 실패

- **ID**: TS-20260511-002
- **증상**
  - `:app:testDebugUnitTest` 실행 시 `GestureDetectorTest > pinch hold triggers click once with debounce` 실패
  - 실패 위치: `GestureDetectorTest.kt`의 `assertTrue(clicked)`
- **영향 범위**
  - JVM 단위 테스트 2개 중 1개 실패(50%)
  - 앱 런타임은 `System.currentTimeMillis()` epoch 시간을 사용하므로 실사용 첫 클릭에는 직접 영향 없음
- **재현 절차**
  - `./gradlew :app:testDebugUnitTest` 실행
  - 테스트가 `currentTimeMs=0`부터 시작하고 20프레임(33ms 간격, 총 627ms)만 처리
- **원인**
  - `GestureDetector`는 `lastClickTimeMs=0`과 `debounceMs=700`으로 시작함
  - 테스트 시간이 0ms에서 시작하면 500ms 홀드는 충족돼도 debounce 통과 조건 `(currentTimeMs - lastClickTimeMs) >= 700`을 만족하지 못함
- **해결**
  - 테스트 입력 시간을 실제 앱처럼 epoch 이후 시간으로 간주하도록 시작값을 `1000L`로 변경
  - 파일/함수: `app/src/test/java/com/eunsik/aura/domain/gesture/GestureDetectorTest.kt` / `pinch hold triggers click once with debounce`
- **검증**
  - `:app:testDebugUnitTest` 통과
  - 정량 지표: 단위 테스트 성공률 50%(1/2) → 100%(2/2)
- **회귀 방지**
  - 시간 의존 테스트는 debounce/hold 윈도보다 큰 기준 시각에서 시작
  - 첫 클릭 정책을 변경할 때는 `lastClickTimeMs` 초기값과 테스트 시작 시각을 함께 검토
- **Go/No-Go**
  - 실제 앱에서 활성화 직후 0.7초 이내 클릭이 P0 요구가 되면 `lastClickTimeMs` 초기값을 `Long.MIN_VALUE` 또는 `-debounceMs`로 바꾸고 별도 런타임 테스트 추가

---

## TS-20260511-003 — 핀치 클릭이 실제 Android 터치로 실행되지 않음

- **ID**: TS-20260511-003
- **증상**
  - 핀치 클릭 시 앱 내부 커서/플래시와 매크로 기록만 동작하고, Android 화면의 실제 탭 입력은 발생하지 않음
- **영향 범위**
  - 카메라/더미 추적 모드의 핀치 클릭
  - 저장된 매크로 재생
  - 기존 실제 OS 터치 성공률: 0%
- **재현 절차**
  - 에어 터치를 켜고 커서를 버튼 위로 이동
  - 핀치 홀드로 `CLICKED` 상태를 만들거나 저장된 매크로를 재생
  - UI 플래시는 보이지만 대상 화면에 실제 탭이 전달되지 않음
- **원인**
  - 일반 Android 앱은 다른 앱/시스템 화면에 임의 터치를 주입할 수 없음
  - 기존 `AuraViewModel.updateWithLandmarks()`와 `playMacro()`가 `cursorPoint`/`clickFlash` 상태만 갱신하고 입력 주입 계층이 없음
- **해결**
  - `AuraAccessibilityService`를 추가하고 `dispatchGesture()`로 60ms 탭 제스처를 실행
  - `AccessibilityTouchInjector.tapNormalized()`에서 0~1 정규화 좌표를 실제 화면 픽셀 좌표로 변환
  - `AuraViewModel.updateWithLandmarks()`의 핀치 클릭 지점과 `playMacro()`의 매크로 재생 지점에서 실제 탭 호출
  - 매크로 기록 중에는 오동작 방지를 위해 실제 탭을 보내지 않고 좌표만 저장
  - 메인 화면에 “실제 터치 권한 열기” 버튼을 추가해 사용자가 Android 접근성 설정에서 `Aura Air Touch`를 켤 수 있게 함
  - 파일/함수:
    - `app/src/main/java/com/eunsik/aura/data/touch/AuraAccessibilityService.kt` / `tap`
    - `app/src/main/java/com/eunsik/aura/data/touch/AccessibilityTouchInjector.kt` / `tapNormalized`
    - `app/src/main/java/com/eunsik/aura/ui/viewmodel/AuraViewModel.kt` / `injectTap`, `updateWithLandmarks`, `playMacro`
    - `app/src/main/AndroidManifest.xml`
- **검증**
  - `:app:compileDebugKotlin` 통과
  - `:app:testDebugUnitTest` 통과
  - IDE 진단: 변경 파일 linter error 0건
  - 정량 기준: 실제 OS 터치 경로 0개 → 핀치/매크로 2개 경로 연결
- **회귀 방지**
  - 실제 기기에서 접근성 권한 ON/OFF 각각 확인
  - 60초 세션 기준 탭 성공률 ≥ 95%, 오탭률 < 1%, 핀치→터치 주입 지연 p95 < 80ms 확인
  - 카메라 프레임은 계속 온디바이스 처리 및 미저장 유지
- **Go/No-Go**
  - 접근성 권한 ON 상태에서도 `dispatchGesture()` 실패율이 5%를 넘으면 화면 좌표 변환/권한 상태 감지를 재검토
  - 터치 주입 후 `AnalyzerMetrics.lastProcessMs` p95가 35ms를 초과하거나 `drop/frame`이 0.05를 넘으면 매크로 재생 간격과 분석 주기를 재조정

---

## TS-20260511-004 — 카메라↔화면 비율 불일치 + 핀치 대신 검지 탭 제스처

- **ID**: TS-20260511-004
- **증상**
  - 손을 카메라에서 가로로 크게 움직여도 커서는 비례적으로 이동하지 않음 (비율 어긋남)
  - 클릭하려면 엄지+검지 핀치(0.5초 홀드)가 필요해 조작이 부자연스러움
  - 검지로 "톡" 탭 시늉을 해도 아무 반응 없음
- **영향 범위**
  - 카메라/더미 추적 모드에서 커서 이동 정확도
  - 클릭 제스처 UX 전반
- **원인**
  - 카메라 비율(예: 540×960 = 9:16)과 화면 비율(예: 1080×2400 = 9:20)이 달라, 0~1 좌표를 그대로 매핑하면 가로/세로 이동 감도가 비대칭
  - `GestureDetector`가 엄지-검지 거리 기반 핀치만 감지하고, 검지 단독 구부림(탭) 제스처를 인식하지 못함
- **해결**
  - `AuraViewModel.applyAspectRatioCorrection()`에서 카메라 해상도(회전 보정 포함)와 실제 화면 크기의 비율을 비교해 좌표를 자동 보정
  - `IndexTapGestureDetector` 추가: 검지 끝(8)↔검지 MCP(5) 거리를 손목(0)↔MCP(5) 거리로 나눈 비율을 추적, curl/extend 히스테리시스로 "구부렸다 폈을 때" 탭 한 번 발생
  - `ProcessHandLandmarksUseCase`: 21개 랜드마크가 있으면 탭 감지기 사용, 없으면 기존 핀치 폴백
  - `DummyHandLandmarkSource`: 주기적 검지 curl 시뮬레이션으로 더미 모드에서도 탭 동작 확인 가능
  - 파일:
    - `app/src/main/java/com/eunsik/aura/domain/gesture/IndexTapGestureDetector.kt`
    - `app/src/main/java/com/eunsik/aura/domain/usecase/ProcessHandLandmarksUseCase.kt`
    - `app/src/main/java/com/eunsik/aura/ui/viewmodel/AuraViewModel.kt`
    - `app/src/main/java/com/eunsik/aura/data/hand/DummyHandLandmarkSource.kt`
- **검증**
  - `:app:compileDebugKotlin` 통과
  - `:app:testDebugUnitTest` 통과
  - IDE 진단: 변경 파일 linter error 0건
  - 정량 기준: 클릭 제스처가 핀치(엄지+검지) → 검지 단독 탭으로 전환, 비율 보정 적용
- **회귀 방지**
  - 실기기에서 가로/세로 손 이동 시 커서 이동 비율이 체감상 1:1에 근사한지 확인
  - 60초 세션 기준 검지 탭 인식률 ≥ 95%, 오탭률 < 2%, debounce 400ms
  - curlThreshold/extendThreshold 조정 시 더미 모드와 실기기 양쪽에서 테스트
- **Go/No-Go**
  - 탭 인식률이 90% 미만이면 curlThreshold를 0.50~0.60 범위에서 재조정
  - 비율 보정 후에도 커서가 3cm 이상 어긋나면 PreviewView 변환 행렬 기반 매핑으로 재설계

---

### TS-20260511-005: 검지 수직 이동 → 시스템 스크롤(swipe) 주입

- **증상**
  - 앱 내부 커서는 움직이지만 스크롤(화면 넘김)은 불가했음
- **영향**
  - 핸드 제스처로 컨텐츠 탐색 불가 → 실사용 불가
- **재현**
  - 검지를 편 채로 위/아래로 천천히 이동
- **원인**
  - 스크롤 제스처 감지 로직 및 `AccessibilityService.swipe()` 미구현
- **해결**
  - `ScrollGestureDetector` 신규 생성
    - 검지 `curlRatio > extendedThreshold` 일 때만 활성화
    - y축 이동량이 `scrollTriggerDistance` 초과 + 수직 우세(`|dy| > |dx| * 1.3`) 시 스크롤 판정
    - `cooldownMs` 로 연타 방지
  - `AuraAccessibilityService.swipe(startX, startY, endX, endY)` 추가 — `dispatchGesture()`로 드래그 path 주입 (기본 300ms)
  - `TouchInjector` 인터페이스에 `swipeNormalized()` 추가, `AccessibilityTouchInjector`에서 구현
  - `ProcessHandLandmarksUseCase`에 `scrollDetector` 통합: 탭/구부림 중이 아닐 때만 스크롤 감지
  - `TrackingDecision`에 `scrollDirection`, `scrollDistance` 필드 추가
  - `AuraViewModel.injectScroll()` → 정규화 좌표 기반 swipe 주입, 거리에 비례한 swipeLength(× 3.0, 0.05~0.4 범위)
  - `DummyHandLandmarkSource`에 스크롤 시뮬레이션 구간 추가 (cycle 4.0~5.5)
  - `ScrollGestureDetectorTest` 4건 추가
- **검증**
  - `:app:assembleDebug` 빌드 성공
  - `:app:testDebugUnitTest` 전체 통과 (기존 + 스크롤 4건)
  - 정량 기준: 스크롤 1회 swipe 거리 0.05~0.4 (정규화), cooldown 350ms, swipe duration 300ms
- **회귀 방지**
  - `scrollTriggerDistance`(0.06) 변경 시 더미 모드·실기기 양쪽에서 자연 이동이 오스크롤로 잡히지 않는지 확인
  - 실기기에서 60초 세션 기준 의도한 스크롤 인식률 ≥ 90%, 오스크롤률 < 3%
- **Go/No-Go**
  - 오스크롤률이 5% 초과면 `scrollTriggerDistance`를 0.08~0.10 범위로 상향
  - 스크롤 속도가 체감 불일치면 `SWIPE_DURATION_MS`와 `swipeLength` 범위를 조정

---

### TS-20260511-006: 손 스켈레톤/커서 추적 지연 개선

- **증상**
  - 손을 빠르게 움직이면 PiP 스켈레톤과 화면 커서가 손 위치를 늦게 따라오는 느낌이 발생
  - 사용자가 “손이 올라가면 커서도 바로 올라가야 하는데 속도 문제처럼 이상하다”고 보고
- **영향**
  - 실제 터치·스크롤 전 단계인 포인팅 신뢰도 저하
  - 빠른 손 이동 시 오탭/오스크롤 가능성 증가
- **재현**
  - 실제 카메라 모드에서 검지를 편 채 위/아래로 빠르게 이동
  - 기존 기본 smoothing alpha 0.28 상태에서 커서가 손 위치보다 뒤따라오는지 관찰
- **원인**
  - `IndexTapGestureDetector`에서 검지 끝 좌표를 1차 smoothing한 뒤 `ProcessHandLandmarksUseCase`의 `LowPassFilter2D`에서 다시 smoothing하여 지연이 누적됨
  - `ImageAnalysis` 큐 깊이 2와 960x540 분석 프레임이 기기 상황에 따라 오래된 프레임 처리/비트맵 변환 비용을 키울 수 있음
- **해결**
  - `IndexTapGestureDetector.process()`는 탭 판정만 담당하고 cursor용 좌표는 raw index tip을 반환하도록 변경
  - `LowPassFilter2D`를 적응형 필터로 변경
    - 기본 alpha: 0.42
    - 빠른 이동 시 fastAlpha: 0.82까지 상승
    - fastMoveDistance: 0.08 정규화 거리 기준
  - `CameraPreviewController`
    - 분석 해상도 목표를 960x540 → 640x480으로 낮춰 변환/추론 비용 감소
    - `ImageAnalysis` queue depth 2 → 1로 변경하여 최신 프레임만 유지
  - `MediaPipeHandLandmarkSource`
    - `VisionInputMode.FAST`: max input 320
    - `VisionInputMode.BALANCED`: max input 384
    - `VisionInputMode.QUALITY`: max input 512
  - `LowPassFilter2DTest` 추가로 작은 이동 smoothing과 큰 이동 빠른 추적을 검증
- **검증**
  - `:app:assembleDebug` 성공
  - `:app:testDebugUnitTest` 단독 실행 성공
  - 변경 파일 IDE lint error 0건
  - 정량 기준: queue depth 1, BALANCED 입력 최대 384px, 빠른 이동 alpha 최대 0.82
  - 참고: `assembleDebug`와 `testDebugUnitTest`를 동시에 병렬 실행했을 때 Kotlin daemon 세션 충돌성 compile error가 1회 발생했으나, 테스트 단독 재실행에서 성공
- **회귀 방지**
  - 실기기 60초 세션에서 `AnalyzerMetrics.processEmaMs` p95 ≤ 40ms, drop/frame 증가 추세 없음 확인
  - 검지 빠른 상하 이동 시 커서 방향이 손 방향과 일치하고, 체감 지연이 150ms 이하인지 확인
  - 정확도 저하가 보이면 `VisionInputMode.QUALITY`에서 재검증
- **Go/No-Go**
  - 손 검출률이 90% 미만이면 BALANCED 입력 최대값을 448px로 상향
  - 빠른 손 이동에서 커서 지연이 200ms 이상이면 smoothing alpha 기본값을 0.50~0.60 범위로 상향
  - 손을 위로 올릴 때 커서가 반대로 내려가면 rotation/mirroring 매핑을 기기별로 분기

---

### TS-20260511-007: One Euro 필터 + 축 반전/프리셋 + LIVE_STREAM 전환 판단 신호

- **증상**
  - 기기별로 커서 반응 선호(빠름/안정)가 달라 단일 smoothing 값만으로는 일관된 체감 품질 확보가 어려움
  - 일부 환경에서 손 방향과 커서 방향이 체감상 반대로 느껴질 수 있어 즉시 보정 수단이 필요
  - 성능 저하 시 `LIVE_STREAM` 구조 전환이 필요한지 판단할 실시간 기준 부족
- **영향**
  - 반복 사용 시 사용자별 만족도 편차가 큼
  - 지연/방향 이슈가 재현되더라도 원인 분기가 느려 개선 사이클이 길어짐
- **재현**
  - 동일 코드로 기기/조명/사용자 별 손 이동 속도를 바꿔 테스트
  - 설정에서 튜닝 수단이 없으면 체감 품질 미스매치가 누적됨
- **원인**
  - 필터 파라미터가 단일 축(고정 alpha) 중심
  - 축 반전 설정이 없어 기기/사용자 기대 좌표계 차이를 흡수하지 못함
  - `AnalyzerMetrics`를 구조 전환 판단 신호로 직접 노출하지 않음
- **해결**
  - 코드 변경(필수 파일/함수)
    - `app/src/main/java/com/eunsik/aura/domain/filter/LowPassFilter2D.kt`
      - One Euro 기반(`minCutoff`, `beta`, `dCutoff`)으로 교체
    - `app/src/main/java/com/eunsik/aura/ui/viewmodel/AuraViewModel.kt`
      - `createUseCase()`에서 프리셋별 필터 파라미터 매핑
      - `setCursorTuningPreset()`, `setInvertAxes()` 추가
      - `applyAspectRatioCorrection()`에 `invertX`/`invertY` 반영
      - `shouldRecommendLiveStream()` 추가
    - `app/src/main/java/com/eunsik/aura/data/settings/UserSettings.kt`
    - `app/src/main/java/com/eunsik/aura/data/settings/SettingsRepository.kt`
    - `app/src/main/java/com/eunsik/aura/data/settings/DataStoreSettingsRepository.kt`
      - `cursorTuningPreset`, `invertX`, `invertY` 영속화
    - `app/src/main/java/com/eunsik/aura/ui/screen/AuraApp.kt`
      - 설정 화면에 프리셋(빠름/기본/안정) + 축 반전 토글 + 실시간 분석 지표 섹션 추가
    - `app/src/test/java/com/eunsik/aura/domain/filter/LowPassFilter2DTest.kt`
      - 소이동 smoothing/대이동 추적/리셋 케이스 검증
  - 신규 모델
    - `app/src/main/java/com/eunsik/aura/domain/model/CursorTuningPreset.kt`
- **검증**
  - `:app:assembleDebug` 성공
  - `:app:testDebugUnitTest` 성공
  - 변경 파일 IDE lint error 0건
  - 정량 기준
    - 프리셋 3종(FAST/BALANCED/STABLE) 전환 가능
    - 축 반전 2축(`invertX`, `invertY`) 즉시 반영 + 영속화
    - `lastProcessMs`, `processEmaMs`, `effectiveIntervalMs`, `dropRate` UI 노출
    - `processEmaMs > 40` 또는 `dropRate > 15% && effectiveIntervalMs > 33ms` 시 `liveStreamRecommended=true`
- **회귀 방지**
  - 프리셋 변경 후 60초 세션에서 오탭률 < 2%, 오스크롤률 < 3% 유지 확인
  - 축 반전 on/off 후 손 상하/좌우 이동 방향 일치 여부를 체크리스트로 고정
  - `liveStreamRecommended=true`가 연속 3세션 발생 시 비동기 `LIVE_STREAM` 전환 실험 브랜치 생성
- **Go/No-Go**
  - `liveStreamRecommended=true`가 빈번하고 p95 지연이 150ms 초과면 `RunningMode.LIVE_STREAM` 전환 Go
  - 전환 후 검출률이 90% 미만 또는 발열/배터리 체감 악화 시 No-Go(기존 VIDEO 모드 유지)
---

### TS-20260513-001: 외부 앱 제어 서비스(AuraOverlayService) 구현 중 빌드 및 런타임 이슈

- **ID**: TS-20260513-001
- **증상**
  - `LifecycleService` 상속 시 `applicationContext`, `onDestroy` 등 기본 멤버가 `Unresolved reference`로 나타남.
  - 빌드 성공 후에도 외부 앱 모드 활성화 시 커서가 나타나지 않거나 카메라 분석이 동작하지 않음.
- **영향 범위**
  - 외부 앱 에어 터치 제어 기능 전반
- **재현 절차**
  - `AuraOverlayService`를 `LifecycleService`로 구현하고 빌드 시도.
  - 앱에서 \"외부 앱에서 사용\" 토글 활성화 후 홈 화면 이동.
- **원인**
  - `androidx.lifecycle:lifecycle-service` 의존성이 누락되어 `LifecycleService` 클래스를 정상적으로 참조할 수 없었음.
  - CameraX의 `ImageAnalysis`는 `LifecycleOwner`가 `RESUMED` 상태일 때만 분석 콜백을 호출하는데, 일반적인 `Service` 생명주기 처리만으로는 이 상태에 도달하지 못함.
- **해결**
  - **의존성 회피**: `LifecycleService` 대신 표준 `Service`를 상속받고 `LifecycleRegistry`를 통해 `LifecycleOwner`를 직접 구현.
  - **상태 강제 전이**: `onCreate` 및 `onStartCommand`에서 `handleLifecycleEvent(Lifecycle.Event.ON_RESUME)`를 호출하여 CameraX 분석기가 즉시 동작하도록 유도.
  - **UI 동기화**: `AuraViewModel` 초기화 시 `ActivityManager.getRunningServices()`를 통해 서비스 실행 상태를 확인하여 UI 스위치 상태를 맞춤.
  - **가이드 시각화**: 사용자의 요청에 따라 `AuraCursorOverlayView`에 손 관절(랜드마크) 스켈레톤 렌더링 추가.
  - 파일:
    - `app/src/main/java/com/eunsik/aura/service/AuraOverlayService.kt`
    - `app/src/main/java/com/eunsik/aura/service/AuraCursorOverlayView.kt`
    - `app/src/main/java/com/eunsik/aura/ui/viewmodel/AuraViewModel.kt`
- **검증**
  - `:app:assembleDebug` 성공
  - 서비스 시작 시 `Toast` 메시지 출력 및 `Notification` 생성 확인
  - 시스템 전역 오버레이에서 손 가이드(스켈레톤) 및 커서 렌더링 확인
- **회귀 방지**
  - 서비스 생명주기 변경 시 `ON_RESUME` 전이 누락 주의 (CameraX 바인딩 핵심)
  - `Context` 참조 시 `this@AuraOverlayService` 또는 `applicationContext` 명시 권장
- **Go/No-Go**
  - 백그라운드에서 `AnalyzerMetrics.lastProcessMs` p95가 60ms를 초과하거나 과도한 발열 발생 시 분석 해상도 추가 하향 또는 분석 주기(FPS) 제한 검토

---
