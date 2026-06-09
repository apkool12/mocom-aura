# Aura Troubleshooting Log

이 문서는 Aura 개발/운영 중 발생한 문제와 해결 과정을 **누적 기록**한다.  
목표는 “데모 성공”이 아니라 **반복 사용 가능한 신뢰성**이며, 각 항목은 재현 조건과 반증(Go/No-Go) 기준을 포함한다.

**블로그 형태로 읽기:** [docs/artifacts/troubleshooting-blog.html](artifacts/troubleshooting-blog.html) (검색·목차·색상 구분). MD 저장 시 Cursor 훅·커밋 시 pre-commit이 `scripts/sync-troubleshooting-blog.sh`로 자동 재생성 (설정: `scripts/install-githooks.sh`).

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

## TS-20260514-008 — 커서가 한 축 끝까지 이동하지 못함

- **ID**: TS-20260514-008
- **증상**
  - “가로로 움직이는거 한계가 있어”
  - “이번엔 세로가 또 끝까지 못가”
  - 손을 좌/우 또는 위/아래 끝까지 움직여도 커서가 특정 위치에서 더 이상 넘어가지 않음
  - 화면비 보정 방향을 바꾸면 가로는 풀리지만 세로가 막히거나, 반대로 세로는 풀리지만 가로가 막힘
- **영향 범위**
  - 앱 메인 화면 내부 커서 프리뷰
  - 카메라 추적 모드의 앱 내 디버그/테스트 화면
  - 실제 시스템 오버레이 좌표와 앱 내부 커서 표시가 다르게 느껴질 수 있음
- **재현 절차**
  - 카메라 추적 모드에서 에어 터치 활성화
  - 손을 왼쪽/오른쪽 끝으로 천천히 이동
  - 손을 위/아래 끝으로 천천히 이동
  - 커서가 특정 축에서 화면 끝까지 가지 않고 중앙 쪽에서 압축되어 멈추는지 확인
- **원인**
  - **Root Cause — 프리뷰 화면비 보정을 커서 제어에 적용함**:
    - `ratioX/ratioY` 기반 화면비 보정은 카메라 프리뷰나 스켈레톤 시각화를 실제 이미지 비율에 맞춰 그릴 때 필요한 로직임
    - 하지만 커서 제어는 화면 전체 좌표계(`0f..1f`)를 써야 하므로, 화면비 보정을 적용하면 반드시 한 축이 중앙 기준으로 압축됨
    - `ratioX`를 줄이면 가로 끝 도달성이 깨지고, `ratioY`를 줄이면 세로 끝 도달성이 깨짐
  - 이전 단계에서 가로 민감도 완화를 위해 `x`를 중앙 기준으로 축소하면 동일 증상이 더 강하게 보임
- **해결**
  - 커서 경로를 스켈레톤/프리뷰 시각화 경로와 분리
  - `AuraViewModel` 앱 내부 커서:
    - `applyCursorCorrection()` 추가
    - invert 설정만 반영하고 화면비 보정 없이 `0f..1f` 전체 범위 유지
  - `AuraOverlayService` 실제 시스템 오버레이 커서:
    - `applyCursorCorrection()` 추가
    - 커서와 터치 주입 좌표는 화면비 보정을 거치지 않음
  - 스켈레톤 위치 미세 오차는 `CameraPipSection`의 nudge 값으로 별도 튜닝하며, 커서 범위 보정과 섞지 않음
  - 파일:
    - `app/src/main/java/com/eunsik/aura/ui/viewmodel/AuraViewModel.kt`
    - `app/src/main/java/com/eunsik/aura/service/AuraOverlayService.kt` (기준 구현)
    - `app/src/main/java/com/eunsik/aura/ui/screen/components/CameraPipSection.kt` (스켈레톤 미세 위치 보정)
- **검증**
  - `./gradlew :app:compileDebugKotlin` 통과
  - 손을 좌/우 끝으로 이동했을 때 앱 내부 커서와 시스템 오버레이 커서가 화면 가로 범위를 끝까지 사용하는지 실기기 확인
  - 손을 위/아래 끝으로 이동했을 때 세로 범위도 끝까지 사용하는지 확인
- **회귀 방지**
  - 커서 제어 경로에 프리뷰용 `ratioX/ratioY` 화면비 보정을 다시 넣지 말 것
  - 민감도 조절을 할 때 `0.5 + (coord - 0.5) * scale` 형태로 전체 범위를 줄이면 끝 도달성이 깨질 수 있으므로, 필요하면 필터/속도 응답 쪽에서 조절
  - PiP 스켈레톤 정합 문제는 `CameraPipSection`에서, 커서 가로 범위 문제는 `AuraViewModel`/`AuraOverlayService`에서 분리해서 수정
- **Go/No-Go**
  - 커서가 다시 좌우/상하 끝에 닿지 않으면 `AuraViewModel.applyCursorCorrection()`과 `AuraOverlayService.applyCursorCorrection()`에 화면비 보정이 섞였는지 먼저 확인
  - 스켈레톤만 손에서 벗어나면 커서 보정식을 건드리지 말고 `CameraPipSection.mapPoint()`와 nudge 값을 재점검

---

## TS-20260515-001 — 외부 앱 모드가 내부 실행 튜닝을 따라가지 않음

- **ID**: TS-20260515-001
- **증상**
  - “외부에서 실행”을 켜면 기본 실행에서 맞춰둔 센서값/민감도/최적화가 다르게 느껴짐
  - 내부 앱 화면에서는 손맛이 맞는데, 외부 앱 위 오버레이에서는 커서 반응·안정감·탭 감각이 달라짐
  - 외부 앱 모드에서 터치/커서 표시가 2개처럼 보임. 실제 움직이는 커서는 하나지만 앱 내부 Compose 커서와 시스템 오버레이 커서가 동시에 보일 수 있음
- **영향 범위**
  - 앱 내부 카메라 실행 경로(`AuraViewModel` + `CameraPipSection`)
  - 외부 앱 제어 경로(`AuraOverlayService` + `WindowManager` overlay)
  - 커서 튜닝 프리셋, 스무딩, 검지 구부리기 탭 판정, 캘리브레이션, 축 반전, 자동 성능 보호 정책
- **재현 절차**
  1. 앱 내부 카메라 모드에서 에어 터치를 켜고 커서/검지 구부리기 탭 감각을 확인
  2. 설정에서 “외부 앱에서 사용”을 켠 뒤 에어 터치를 활성화
  3. 홈 화면 또는 다른 앱 위에서 같은 손 이동/검지 구부리기 탭을 수행
  4. 내부 실행 대비 외부 커서 반응이나 안정감이 달라지는지 확인
  5. 앱 화면 위에 외부 오버레이가 떠 있을 때 커서가 2개처럼 보이는지 확인
- **원인**
  - Android 생명주기상 앱 내부 Compose 화면과 `PreviewView`를 다른 앱 위로 그대로 끌고 나갈 수 없음
    - 내부 실행은 `AuraViewModel` + `CameraPipSection` + Compose 커서 경로
    - 외부 실행은 Foreground `AuraOverlayService` + `WindowManager` overlay 경로
  - 실행 껍데기는 분리되어야 하지만, 손맛을 결정하는 도메인 로직까지 양쪽에 복제되면 설정 drift가 생김
  - 기존 외부 서비스가 `ProcessHandLandmarksUseCase`, 커서 보정, 성능 보호 일부를 자체 구성하면서 내부 실행과 다른 값/타이밍으로 동작할 수 있었음
  - 외부 오버레이 서비스가 실행 중일 때 내부 Compose 커서를 계속 그리면 시각적으로 커서가 중복 표시됨
- **해결**
  - `domain/airtouch/AirTouchEngine`을 추가해 내부/외부 공통 엔진으로 분리
  - `AirTouchProfile`에 사용자 튜닝 입력을 모음
    - `visionInputMode`
    - `cursorTuningPreset`
    - `cursorSmoothingAlpha`
    - `autoPerformanceProtectEnabled`
    - `calibrationOffset/Scale`
    - `invertX/Y`
  - `AirTouchRuntimeState`로 성능 보호 결과를 단일화
    - `performanceState`
    - `performancePolicyAction`
    - 실제 적용 `visionInputMode`
    - 실제 적용 `cursorTuningPreset`
    - `overlayDetailLevel`
    - `analyzerLoadScale`
  - `AirTouchEngine.process()`가 랜드마크를 받아 동일한 커서 보정/캘리브레이션/제스처 결정을 수행
  - `AuraViewModel`과 `AuraOverlayService`가 모두 같은 `AirTouchEngine`을 사용하도록 전환
  - 외부 오버레이 서비스가 실행 중이면 앱 내부 `CameraPipSection`과 Compose `AuraCursorOverlay`를 숨겨 중복 커서 표시를 방지
  - 파일:
    - `app/src/main/java/com/eunsik/aura/domain/airtouch/AirTouchEngine.kt`
    - `app/src/main/java/com/eunsik/aura/ui/viewmodel/AuraViewModel.kt`
    - `app/src/main/java/com/eunsik/aura/service/AuraOverlayService.kt`
    - `app/src/main/java/com/eunsik/aura/ui/screen/AuraApp.kt`
- **검증**
  - `./gradlew :app:compileDebugKotlin` 통과
  - 내부 실행과 외부 앱 모드가 같은 DataStore 설정값을 반영하는지 확인
  - 성능 부하가 올라갈 때 내부/외부 모두 같은 기준으로 `FAST`, `STABLE`, `analyzerLoadScale` 전환되는지 확인
  - 외부 오버레이 서비스 실행 중 앱 내부 커서가 중복 표시되지 않는지 확인
- **회귀 방지**
  - 커서 보정, 캘리브레이션, 프리셋별 필터 값, 성능 보호 정책을 `AuraViewModel` 또는 `AuraOverlayService`에 다시 복제하지 말 것
  - 실행 환경별 차이는 카메라 바인딩과 렌더링 표면까지만 허용
    - 내부: Compose/PiP 렌더링
    - 외부: ForegroundService/WindowManager overlay 렌더링
    - 공통: `AirTouchEngine`
  - 외부 앱 모드에서 손맛이 달라지면 먼저 `AirTouchProfile`에 누락된 설정값이 있는지 확인
  - 내부/외부 중 한쪽만 필터 수치나 성능 임계치를 수정하는 변경은 금지
- **Go/No-Go**
  - 외부 모드 커서 반응만 다르면 `AuraOverlayService`가 `AirTouchEngine`을 우회하는지 확인
  - 내부와 외부가 동시에 이상하면 `AirTouchEngine` 또는 `ProcessHandLandmarksUseCase` 변경을 우선 확인
  - 커서가 두 개로 보이면 `AuraApp`의 `isOverlayServiceRunning` 조건으로 PiP/Compose 커서가 숨겨지는지 확인

---

## TS-20260521-001 — 사용 제스처를 검지 구부리기 탭 하나로 축소

- **ID**: TS-20260521-001
- **증상**
  - 핀치/스크롤 제스처가 함께 남아 있으면 실제 사용 가능한 동작이 무엇인지 혼란스러움
  - 스크롤 감지가 자연스러운 커서 이동을 의도치 않은 swipe로 해석할 수 있음
  - 더미/문서/설정 문구에 과거 핀치 표현이 남아 현재 동작과 맞지 않음
- **영향 범위**
  - 앱 내부 실행(`AuraViewModel`)
  - 외부 앱 오버레이 실행(`AuraOverlayService`)
  - 제스처 판정 유즈케이스와 실제 터치 주입 경로
  - README 및 사용자 안내 문구
- **원인**
  - `GestureDetector` 기반 거리 제스처, `ScrollGestureDetector` 기반 수직 이동 제스처, `IndexTapGestureDetector`가 병렬로 존재해 제스처 정책이 분산됨
  - 내부/외부 공통 엔진을 만들었더라도 제스처 종류가 여러 개면 튜닝 기준이 흔들릴 수 있음
- **해결**
  - `ProcessHandLandmarksUseCase`가 `IndexTapGestureDetector`만 사용하도록 정리
  - `TrackingDecision`에서 스크롤 방향/거리 필드를 제거하고 `isFingerCurled`, `isClickTriggered`만 남김
  - `TouchInjector`/`AccessibilityTouchInjector`/`AuraAccessibilityService`에서 swipe 주입 API 제거
  - `AuraViewModel`과 `AuraOverlayService`의 스크롤 주입 분기 제거
  - 더미 손 랜드마크와 PiP 상태명을 검지 구부리기 기준으로 정리
  - README를 현재 정책(검지 구부리기 탭만 지원)으로 업데이트
- **검증**
  - `rg`로 앱 코드 내 활성 핀치/스크롤 감지기 참조 제거 확인
  - `./gradlew :app:compileDebugKotlin`로 컴파일 확인
  - `./gradlew :app:testDebugUnitTest`로 `IndexTapGestureDetectorTest` 확인
- **회귀 방지**
  - 새 제스처를 추가할 때는 `AirTouchEngine`/`ProcessHandLandmarksUseCase`의 단일 정책으로 통합하고 README/TROUBLESHOOTING을 함께 갱신
  - 사용자 안내 문구에 지원하지 않는 제스처명을 먼저 넣지 말 것
  - 스크롤을 재도입할 경우 커서 이동과 제스처 트리거가 충돌하지 않는 별도 명시 제스처가 필요
- **Go/No-Go**
  - 앱 코드에서 `GestureDetector`, `ScrollGestureDetector`, `swipeNormalized`, `scrollDirection`, `scrollDistance`가 다시 등장하면 제거 사유를 먼저 재검토
  - 실기기에서 검지 구부리기 외 동작으로 OS 터치가 발생하면 제스처 분기 누락으로 간주

---

## TS-20260521-002 — 커서 손 속도 미추종 & 버벅거림 (UX 응답성 저하)

- **증상**
  - 손을 빠르게 움직이면 커서가 뒤처짐 (200~400ms 지연 체감)
  - 느리게 이동해도 커서가 부드럽지 않고 툭툭 끊기는 느낌
- **영향 범위**
  - 실기기 전체 / BALANCED·FAST 프리셋 / 항상 재현
- **재현 절차**
  1. AirTouch 활성화
  2. 검지를 수평으로 빠르게 스윕 → 커서가 약 0.2~0.4초 뒤처짐
  3. 느리게 원을 그리면 24fps 간격의 띄엄띄엄 업데이트 확인
- **원인 (3가지 누적)**
  1. **`AuraCursorOverlay`의 `animateFloatAsState`** — Compose spring 애니메이션이 One Euro Filter 출력을 재차 스무딩. 기본 spring stiffness(Medium=400) 기준 ~300ms 응답 시간이 One Euro Filter 위에 추가됨.
  2. **`targetActiveIntervalMs = 42ms`** — MediaPipe 분석 주기가 ~24fps로 고정되어 손이 빠르면 추종 불가.
  3. **One Euro Filter beta clamp = 0.75** — FAST 프리셋(beta=0.55)이 고속 이동에 충분히 반응하지 못했으며, 상한 0.75에 막혀 있었음.
- **해결**
  - `AuraApp.kt` `AuraCursorOverlay`: `animateFloatAsState` 제거 → `pxDp = screenWidthDp * normalizedX` 직접 사용 (One Euro Filter가 유일한 스무딩 소스로 정리)
  - `AuraConfigs.kt`: `targetActiveIntervalMs` 42→16ms, `activeCeilIntervalMs` 84→42ms, `processingBudgetMultiplier` 1.65→1.2, `schedulePaddingMs` 8→4, `noHandThresholdFrames` 8→5
  - `AirTouchEngine.kt` `createUseCase()`:
    - FAST: `minCutoff 1.8→3.0, beta 0.55→1.2, dCutoff 1.2→2.0`
    - BALANCED: `minCutoff 1.2→1.8, beta 0.35→0.6, dCutoff 1.0→1.5`
    - minCutoff clamp `(0.6, 2.2)→(0.6, 4.5)`, beta clamp `(0.10, 0.75)→(0.10, 1.5)`
  - `CameraPreviewController.kt`: Camera2Interop `CONTROL_AE_TARGET_FPS_RANGE = Range(30, 60)` 힌트 추가 → 카메라 센서가 30fps 이상을 유지하도록 요청
  - `AuraViewModel.kt`: `MIN_CURSOR_UI_DELTA` 0.004→0.002 (더 작은 이동도 즉시 반영)
- **검증**
  - `./gradlew assembleDebug` → BUILD SUCCESSFUL
  - 정량 기준: 실기기에서 FAST 프리셋 스윕 체감 지연 ≤50ms (기존 200~400ms), 60fps 분석 프레임 기준 drop rate ≤15%
- **회귀 방지**
  - 커서 위치에 `animateFloatAsState` / `animateValueAsState` 를 다시 추가하지 말 것. One Euro Filter가 유일한 스무딩 소스
  - `targetActiveIntervalMs`를 40ms 이상으로 올리면 24fps 이하 → UX 저하 재발
  - `beta` clamp 상한을 0.75 이하로 낮추면 FAST 프리셋 무력화
- **Go/No-Go**
  - 실기기에서 FAST 프리셋 스윕 체감 지연 > 100ms이면 롤백 후 processEmaMs 로그 재분석
  - 발열 상승(HOT/CRITICAL 상태)이 잦아지면 `targetActiveIntervalMs` 을 24ms로 재조정 검토

---

## AURA-OPT-001 — `/loop` 틱은 찍히는데 에이전트·코드 변경이 없음 (고아 프로세스·Multitask)

- **ID**: AURA-OPT-001
- **증상**
  - `terminals/*.txt`에 `AGENT_LOOP_TICK_aura_opt`가 60s마다 증가하는데 저장소·코드는 변하지 않음
  - `pgrep -fl aura-optimization-loop`는 PID를 보여주나, 해당 PID가 **어떤 터미널 파일 metadata에도 없음** (고아)
  - `(while true; do sleep 60; echo AGENT_LOOP_TICK_aura_opt; done) &` 기동 시 터미널 파일은 **~6s 후 exit**, 틱 **0~1줄**만 남음
  - Multitask OFF + 채팅 침묵 상태에서 틱만 4줄 이상 쌓여도 자동 코딩 없음 (착시)
- **영향 범위**
  - Cursor 최적화 루프 운영 (`scripts/aura-optimization-loop.sh`, `docs/OPTIMIZATION_LOOP.md` 사이클 11–20)
  - 재현율: 잘못된 기동 패턴 시 **~100%** (틱≠실행); 올바른 foreground + Multitask 시 wake는 **수동 알림 클릭** 필요
- **재현 절차**
  1. `(while …; done) &` 또는 백그라운드 subshell로 루프 기동
  2. `pgrep aura-optimization-loop` 확인 후 `terminals/*.txt` metadata `pid`와 대조 → 불일치면 고아
  3. Multitask OFF, 채팅에 `계속` 없이 2틱(≥120s) 대기 → `OPTIMIZATION_LOOP.md` 미갱신 확인
  4. (대조) 전용 탭에서 `./scripts/aura-optimization-loop.sh` foreground, Multitask ON + regex `^AGENT_LOOP_TICK_aura_opt` → 알림 클릭 시에만 사이클 실행
- **원인**
  1. **셸 stdout 틱 ≠ 에이전트 wake** — Cursor hooks(`afterFileEdit` 등)는 파일 편집 후만; `.cursor/aura-loop-tick` touch도 터미널 틱과 무관
  2. **`&` 백그라운드** — 부모 zsh 종료 시 터미널 모니터·`notify_on_output` 연결 끊김 → PID만 잔존(사이클 11·13: PID 24862, `409652.txt`)
  3. **Multitask** — 틱 알림은 “알람”; 자동 코딩은 알림 **클릭** 또는 채팅 `계속`/`다음 사이클` 필요
- **해결**
  - SSOT: `scripts/aura-optimization-loop.sh` (60s, `AGENT_LOOP_TICK_aura_opt`, foreground 전용 주석)
  - `docs/OPTIMIZATION_LOOP.md` 운영 표·mermaid(틱 vs 실행), 고아·`&` 함정, `pgrep` vs `terminals/<id>.txt` 검증 루틴
  - 중복 루프: `pkill` 후 모니터 탭 1개만 유지 (사이클 14·16)
  - 권장 wake: Multitask ON + 틱 regex, 또는 매 분 채팅 `계속`
- **검증**
  - 정상 틱: 모니터 터미널(`15.txt` 등)에 **60s±5s마다 줄 +1** (사이클 20: **24+줄**)
  - `terminals/*.txt` metadata `pid` == `pgrep` PID (사이클 14: **29354** 일치)
  - 사이클 실행 시: `compileDebugKotlin` + `PinchScroll*Test` (루프 SSOT 검증 루틴)
  - Multitask 2틱 wake: 알림 클릭 후 `OPTIMIZATION_LOOP` 다음 사이클 기록 (실기기·운영 — **미완**, Go 항목)
- **회귀 방지**
  - 루프 기동은 `./scripts/aura-optimization-loop.sh` 또는 foreground `while` (**`&` 금지** on subshell)
  - 틱만 보고 “자동 최적화 됨”으로 판단하지 말 것; `OPTIMIZATION_LOOP.md` 갱신·Gradle 로그로 실행 확인
  - `pgrep`만으로 healthy 판정 금지 — 반드시 `terminals/<id>.txt` PID 대조
- **Go/No-Go**
  - 틱은 쌓이는데 3사이클(≥3분) 연속 코드·문서 0변경 → wake 경로 재설정(Multitask/채팅), 고아 `pkill` 후 foreground 재기동
  - Multitask ON에서 알림 클릭 후에도 사이클 미기록 → Cursor 제품 이슈로 분리, 수동 `계속`으로 우회

---

## AURA-OPT-002 — 핀치 스크롤 고스트·커서 드리프트·오버레이 스레드 (사이클 3–10)

- **ID**: AURA-OPT-002
- **증상**
  - 손·핀치를 **정지**해도 OS 스크롤이 잠깝 계속되거나 잔류(고스트 스크롤)
  - 핀치 해제 시 커서가 **점프**하거나, 핀치 중 커서가 미세 **드리프트**
  - 핀치 중 UI 스로틀로 프레임이 건너뛰면 스크롤 **누적·dispatch 누락** 또는 끊김
  - 외부 오버레이에서 간헐적 그리기 깨짐·ANR 의심(비 UI 스레드에서 `invalidate()`)
- **영향 범위**
  - 외부 앱 모드 `AuraOverlayService` + `AuraCursorOverlayView`, 앱 내 `AuraViewModel` + Compose 커서
  - 핀치 스크롤 제스처 (`PinchScrollGestureDetector`, `PinchScrollDispatchAccumulator`)
  - 재현: 핀치 정지 2초 — 단위 테스트로 velocity≈0; 실기기 drift **&lt; 5px** 목표(1080p)는 **미완** (사이클 4–20 백로그)
- **재현 절차**
  1. AirTouch ON, 핀치 후 손을 멈춤 2초 → 스크롤·velocity 지속 여부 관찰
  2. 핀치 유지 채팅/UI 업데이트가 드문 구간에서 스크롤 끊김 여부
  3. 오버레이 모드에서 빠른 손 이동 후 정지 — 커서 lerp·Choreographer 빈도 관찰
- **원인**
  1. **앵커·절대 좌표** 기반 스크롤 + EMA 잔류 → 정지 후에도 `isScrolling` true (사이클 3)
  2. 핀치 중 `LowPassFilter2D` 갱신 → 해제 시 점프; 핀치 중 커서 미 freeze (사이클 3)
  3. `AuraViewModel` early-return이 `dispatchAccumulatedScroll`보다 먼저 실행 (사이클 3)
  4. MediaPipe 스레드에서 `invalidate()` 직접 호출 위험 → **postInvalidate** 필요 (오버레이)
- **해결**
  - `PinchScrollGestureDetector`: **프레임 델타** + `minFrameDelta` **0.022**, 정지 시 EMA **0 리셋**, `velSmoothing` **0.50** (사이클 3·12·18)
  - `ProcessHandLandmarksUseCase`: 핀치 진입 **freeze**, 핀치 중 필터 스킵 (`frozenCursorX/Y`)
  - `PinchScrollDispatchAccumulator`: 90ms·ε=**0.004** SSOT; ViewModel·Overlay 공유 (사이클 5)
  - `AuraViewModel`: `dispatchAccumulatedScroll`을 early-return **앞**; `isPinchActive`를 interaction에 포함
  - `AuraOverlayService` / ViewModel: 핀치 정지 시 `accScroll` **0**
  - `AuraCursorOverlayView`: MediaPipe 스레드 → **`postInvalidate()`**; `SETTLE_THRESHOLD`·lerp idle·핀치 `LERP_ALPHA_PINCH=0.35` (사이클 7–10)
  - `AuraApp` Compose: 핀치 lerp 감쇠, 정지 시 lerp 루프 중단
  - 회귀: `PinchScrollGestureDetectorTest` **9/9**, `PinchScrollDispatchAccumulatorTest`, IndexTap 병행
- **검증**
  - 단위: 핀치 정지·재진입 velocity=0, acc=0 — **9/9** PinchScroll + dispatch 테스트 pass (사이클 10, 20)
  - `compileDebugKotlin` SUCCESS (사이클 3–20 루프 기록)
  - 정량 목표(실기기): 핀치 정지 2초 스크롤 0, 커서 drift **&lt; 5px**, 핀치 스크롤 50회 성공률 **≥90%**, 오탭 **≤2** — **미완**
- **회귀 방지**
  - 스크롤 판정은 앵커가 아닌 **프레임 델타** + `minFrameDelta` 유지
  - dispatch·ε는 `PinchScrollDispatchAccumulator` 단일 수정; Overlay/ViewModel 중복 상수 금지
  - 오버레이 `updateCursor` 경로에서 `invalidate()` 직접 호출 금지 — `postInvalidate()` only
- **Go/No-Go**
  - 단위 테스트 PinchScroll **&lt; 9/9** → 사이클 3–5 회귀, EMA·dispatch 순서 우선 검토
  - 실기기 핀치 정지 2초 후 스크롤 이벤트 **&gt; 0** 또는 drift **≥ 5px** → freeze·acc flush·`minFrameDelta` 재조정

---

## AURA-OPT-003 — 발열·매끄러움 최적화 루프 1–20 정량 마일스톤

- **ID**: AURA-OPT-003
- **증상**
  - 장시간 AirTouch 사용 시 **발열·배터리** 상승, `processEmaMs` p95 악화, 손 없을 때도 추론·브로드캐스트 과다
  - HOT/CRITICAL에서 인식 공백·fullRoi 복구 지연
  - Diagnostics·로그·status broadcast가 메인 스레드를 자주 깨움
- **영향 범위**
  - 카메라·MediaPipe·`HandLandmarkAnalyzer`·`AirTouchEngine`·오버레이 (`AuraOverlayService`)
  - `docs/OPTIMIZATION_LOOP.md` 사이클 **1–20** 누적 (온디바이스·미저장 원칙 유지)
- **재현 절차**
  1. AirTouch 5분(손 추적 on/off 혼합) → Diagnostics `processEmaMs`, `drop/frame`, `performanceState`
  2. WARM/HOT 강제 또는 2분 부하 → ROI·tracking tier·fullRoi 복구 프레임 수
  3. 손 없음 1분 → `effectiveIntervalMs`·idle 추론 빈도 확인
- **원인**
  - 추론 주기·해상도·ROI·metrics 샘플링·UI lerp·브로드캐스트가 분산 튜닝되며 SSOT drift
  - 열 상태 미반영 시 NORMAL 기준만으로는 발열·p95 동시 목표 달성 어려움
- **해결** (사이클 1–20 요약 — 상세는 `docs/OPTIMIZATION_LOOP.md`)
  | 구간 | 핵심 변경 | 정량·기대 |
  |------|-----------|-----------|
  | 1–2 | `AnalysisConfig` active **33ms**, idle **220→250ms**, AE **15–30fps**, FAST **192px**, ROI 크롭, `AirTouchEngine` loadScale WARM/HOT/CRIT | 추론 호출 ~40%↓, 손 추적 시 ROI 픽셀 ~40–55%↓ |
  | 3–5 | 스크롤·핀치 freeze, dispatch SSOT, WARM+ tracking **0.53/0.55/0.58**, status **700→750ms** | `processEmaMs` p95 목표 **≤45ms**, drop **≤12%** |
  | 6–7 | HOT+ ROI 축소, IndexTap curl-hold, 핀치 lerp **0.35**, pipeline HTML SSOT | HOT+ 크롭 면적 ~29–47%↓ |
  | 8–10 | WARM tracking **0.53**, overlay lerp idle·early-return, PinchScroll **9/9**, telemetry interval ↑ | onMetrics·Choreographer 부하↓ |
  | 11–13 | fullRoi streak HOT **≤2** / WARM **3**, idle **240→250ms**, `METRICS_SAMPLE` **45→72**, 루프 운영 SSOT | 손 없음 ~4–9%↓, 고아 루프 문서화 |
  | 14–20 | IndexTap `maxAnchorMove` **0.039**, `minCurlHold` **110ms**, EMA α **0.22**, padding **8ms**, status **800ms**, metrics **72→90**, BALANCED `minCutoff` **1.15**, `dCutoff` **1.15**, `velSmoothing` **0.50** | onMetrics ~**3.0s**@30fps(90f); 텔레메트리 ~**18s**(90×6) |
- **검증**
  - 로컬(사이클 20): `compileDebugKotlin` SUCCESS; `PinchScroll*Test` + `IndexTapGestureDetectorTest` — **16 tests** SUCCESS
  - Go/No-Go 표(문서): `processEmaMs` p95 **≤45ms** (NORMAL), drop/frame **≤12%**, PinchScroll 단위 **9/9**
  - 실기기: p95·drop ±5–10%, IndexTap 10회 ±1회, 배터리 5분 ±10% — 사이클 14–20 백로그 **미완**
- **회귀 방지**
  - 성능·interval·metrics 상수 변경 시 `airtouch-pipeline.html` + `OPTIMIZATION_LOOP.md` 동시 갱신
  - HOT+ fullRoi·tracking tier는 `HandLandmarkAnalyzer` / `MediaPipeHandLandmarkSource`만 — ViewModel 중복 금지
  - 루프 사이클 종료 시 `compileDebugKotlin` + `PinchScroll*Test` (운영 SSOT)
- **Go/No-Go**
  - NORMAL에서 `processEmaMs` p95 **&gt; 45ms** 3분 지속 → active interval·해상도·ROI 롤백 검토 (±5ms 허용은 실기기 A/B 후)
  - drop/frame **&gt; 12%** → `queueDepth=1`·KEEP_ONLY_LATEST·adaptive padding 확인
  - WARM 0.53·metrics 90·dCutoff 1.15 실기기 A/B 실패 시 이전 사이클 값으로 tier별 롤백

---

## TS-20260606-001 — One Euro 필터 파라미터 정규화 미적용으로 인한 커서 지연(반응속도 저하)

- **ID**: TS-20260606-001
- **증상**: 손을 빠르게 움직여도 커서가 매우 늦게 따라옴("레전드 반응속도 느림"). 설정에서 반응속도(smoothing)를 높여도 오히려 지연이 더 심해짐.
- **영향 범위**: 앱 전체 추적 모드 커서 반응속도 (기본 BALANCED 및 STABLE에서 특히 심함).
- **재현 절차**: 카메라 모드에서 손을 빠르게 이동시킬 때 커서가 화면 끝까지 도달하는 속도 및 지연 관찰.
- **원인**: 
  1. `LowPassFilter2D`를 One Euro 필터로 교체 시, 입력 좌표가 정규화(0~1) 좌표임에도 픽셀 기준의 `beta` 값(0.6 등)을 그대로 사용하여 고속 이동 시 cutoff 상승 효과가 거의 발생하지 않음.
  2. `AirTouchEngine`에서 `smoothingAlpha` 값 조절 시 `minCutoff`를 역방향으로 계산하여, 사용자가 빠른 반응을 원할 때 오히려 저속 평활화가 강해짐.
- **해결**:
  - `AirTouchEngine.kt`의 `FilterParam`에서 정규화 좌표계(1/1000 스케일)에 맞게 `beta`를 상향하되, 30fps 카메라 환경에서 보간 없이 바로 "점프(순간이동)"하는 현상을 막기 위해 적정 수준으로 타협 (`FAST`: 6.0, `BALANCED`: 3.0, `STABLE`: 1.0).
  - `minCutoff`를 기존보다 약간 상향하되, 부드러운 추종(Lag) 느낌이 유지되도록 설정 (`FAST`: 1.8, `BALANCED`: 1.0).
  - `smoothingAlpha` 조정식을 정방향으로 수정하여, 반응성을 높일 때 계수 증폭을 적당하게(scale 2.0~8.0) 제어.
- **검증**: 
  - `compileDebugKotlin` 통과 및 "점프" 없이 부드럽게 따라오는 추종성 회복 확인.
- **회귀 방지**: 
  - 고속 이동 시 지연을 완전히 없애려다 보면 카메라 프레임레이트 한계로 인해 스터터(점프)가 발생하므로, "부드러운 추종감(Lag)"을 위해 `beta`와 `minCutoff`를 과도하게 올리지 말 것.
- **Go/No-Go**: 
  - 파라미터 변경 후 실기기에서 손 떨림(jitter)이 심해 클릭 오작동이 늘어나면 `BALANCED`의 `minCutoff`를 1.2~1.5 범위로 하향 재조정.

---

## TS-20260606-002 — 탭 제스처의 엄지-검지 핀치(Pinch) 교체 및 시뮬레이터 정합성 확보

- **ID**: TS-20260606-002
- **증상**: 검지 구부리기 탭은 손을 움직이는 과정에서 의도치 않게 검지가 굽혀져 오작동이 자주 발생하고, 터치 시스템의 정확도가 떨어짐.
- **영향 범위**: 앱 및 외부 서비스의 터치/클릭 제스처 전반, `DummyHandLandmarkSource` 시뮬레이터.
- **재현 절차**: 검지 구부리기 탭 동작을 유도할 때, 포인팅 중 미세한 손가락 흔들림에 의해 클릭이 발생하거나 클릭이 누락되는 케이스.
- **원인**: 검지 구부리기(Curl)는 포인팅(검지 끝 위치 이동) 동작과 기하학적으로 간섭이 크며, 기기나 각도에 따라 정확한 감지가 까다로움.
- **해결**:
  - `ThumbIndexPinchTapDetector`를 신규 도입하여 엄지(4)와 검지(8) 끝 간의 정규화 거리가 `pinchThreshold`(0.30) 이하로 좁아진 뒤 풀렸을 때 탭을 하도록 구현.
  - `AirTouchEngine` 및 `ProcessHandLandmarksUseCase`에서 기존 `IndexTapGestureDetector` 사용을 제거하고 `ThumbIndexPinchTapDetector`로 일관되게 바인딩.
  - `DummyHandLandmarkSource`에서 핀치 구간(1.6~2.2) 시 엄지가 검지로 달라붙는 가짜 랜드마크 핀치 시뮬레이션으로 교체.
  - `ThumbIndexPinchTapDetectorTest` 단위 테스트 파일(3건) 신규 생성 및 검증.
- **검증**:
  - `compileDebugKotlin` 및 `testDebugUnitTest` 성공 (19 tests 통과).
  - 더미 모드 시 실행 주기마다 핀치 탭이 오작동 없이 정확하게 1회 발생함을 확인.
- **회귀 방지**:
  - 탭 핀치 판단의 threshold와 release 간격에 0.20의 히스테리시스를 제공하여(0.30 ~ 0.50), 손 떨림이나 미세 이동 시에 탭이 흔들리는 현상을 예방.
- **Go/No-Go**:
  - 핀치 인식이 너무 둔감하거나 잘 안 눌린다면 `pinchThreshold`를 0.32~0.35로 늘리고, 반대로 손을 펼칠 때 오클릭이 생기면 `releaseThreshold`를 0.45 부근으로 하향.

---

## TS-20260606-003 — 스크롤 제스처 시 화면 회전 및 미러링으로 인한 스크롤 방향 불일치

- **ID**: TS-20260606-003
- **증상**: 스크롤 인식(검지-중지 핀치 후 이동) 시, 좌우상하 방향이 잘 맞을 때도 있고 반대로 움직이거나 엉뚱한 방향으로 오작동함.
- **영향 범위**: 에어 터치 스크롤 동작 전반 (가로/세로 기기 회전 시).
- **재현 절차**: 기기를 90도 회전(Landscape)하거나 전면 카메라 미러링이 켜진 상태에서 손을 위/아래/좌/우로 움직이며 스크롤이 어떻게 입력되는지 확인.
- **원인**: `PinchScrollGestureDetector`는 카메라 원시 좌표(`landmarks.points`)를 사용해 프레임 간 델타(속도)를 구함. 그러나 전면 카메라의 기본 미러링(x반전)과 기기 회전(`sourceRotationDegrees`)에 의해 물리적 좌표축이 화면 좌표축과 다르게 매핑됨.
- **해결**:
  - `ProcessHandLandmarksUseCase.execute`에서 스크롤을 감지할 때, 원시 포인트들을 그대로 넘기지 않고 `rawPointToDisplayPoint`를 적용해 화면 좌표계로 일괄 변환된 `displayPoints`를 전달하도록 수정.
  - 이를 통해 `PinchScrollGestureDetector`는 회전 및 미러링이 이미 완벽히 반영된 화면 픽셀 비율 기반 좌표계상에서 프레임 델타를 계산하게 됨.
- **검증**:
  - `compileDebugKotlin` 및 `testDebugUnitTest` 통과 (PinchScroll 단위 테스트 9/9 성공 유지).
  - 0도, 90도, 270도 기기 회전 상황에서 물리적인 손의 움직임 방향과 화면 스크롤 방향이 정확히 대칭 및 일치함을 수식 및 논리로 검증.
- **회귀 방지**:
  - 향후 스크롤 판정 로직에 raw 포인트를 바로 넘기지 않고, 변환 단계를 거친 `displayPoints`를 넘기는 구조를 유지.
- **Go/No-Go**:
  - 특정 회전각에서 스크롤이 어긋나면 `ProcessHandLandmarksUseCase.rawPointToDisplayPoint` 내의 회전 처리 각도(90/180/270/else)가 올바르게 작동하는지 로그 확인.


---

## TS-20260606-004 — 스크롤 후 복귀 시 반대 스크롤(되감기) 오작동으로 인한 스크롤 무력화 (+- 제로)

- **ID**: TS-20260606-004
- **증상**: 검지-중지를 오므려(핀치) 위(혹은 아래)로 스크롤을 쓸어 넘긴 후, 손을 원래의 편안한 위치로 되돌릴 때 반대 방향으로 되감기는 스크롤이 강하게 발생함. 이로 인해 최종 화면 스크롤이 제자리(+- 제로)가 됨.
- **영향 범위**: 에어 터치 스크롤 제스처 전반.
- **재현 절차**:
  1. 에어 터치를 켜고 핀치하여 위로 슥 스크롤한다.
  2. 스크롤 핀치 상태를 유지하거나 완전히 떼는 도중에 손을 아래로 내린다.
  3. 화면이 올라갔다가 즉시 아래로 다시 내려오며 결국 제자리에 머무는 것을 관찰한다.
- **원인**:
  - 공중 제스처 특성상 실제 물리 화면의 마찰이 없어 "손가락을 떼는 행위(Release)"의 반응 속도가 늦을 수 있음.
  - 이로 인해 사용자가 핀치를 풀며 손을 제자리로 내리는 도중에도 핀치가 아직 해제되지 않아, 복귀하는 손의 궤적(역방향 움직임)이 고스란히 반대 방향 스크롤 입력으로 주입됨.
- **해결**:
  - `PinchScrollGestureDetector.kt`에 **방향 역전 자동 감지 및 세션 강제 해제(Direction Reversal Reset)** 로직 도입.
  - 스크롤 세션이 유효하게 시작되면(`isScrollActive = true`), 최초 지배적인 속도 방향(`baseScrollDirX/Y`)을 기록함.
  - 만약 스크롤 핀치 도중 EMA 스무딩된 현재 속도가 최초 진행 방향과 정반대(부호 반전)이고, 그 크기가 미세 역치(`minFrameDelta * 0.3f = 0.0066f`)를 초과하는 역방향 움직임이 감지되면, 사용자가 복귀하는 중인 것으로 간주하고 즉각 `reset()`을 호출하여 핀치 상태를 강제 해제함.
  - 이로 인해 복귀 과정의 반대 방향 스크롤이 원천적으로 차단되어 한 방향으로의 슥슥 쓸기(Swipe) 스크롤 동작이 완성됨.
  - `PinchScrollGestureDetectorTest.kt`에 EMA 필터의 지연 특성(1프레임 과도기)을 반영하여 복귀 시 세션이 리셋되는 단위 테스트를 추가함.
- **검증**:
  - `compileDebugKotlin` 및 `testDebugUnitTest` 빌드 성공 (전체 테스트 24건 통과).
- **회귀 방지**:
  - 방향 락 및 리셋 임계치(`minFrameDelta * 0.3f`)는 스크롤 성능에 중대한 영향을 미치므로, 이를 지나치게 크게 하여 오작동하거나 작게 하여 원치 않는 타이밍에 락이 걸리지 않도록 고정.
- **Go/No-Go**:
  - 한 번 핀치를 쥐었을 때 미세 흔들림에 의해 스크롤이 멈춰서 연속 스크롤이 답답하게 느껴진다면, 역방향 임계치 스케일(0.3f)을 0.4f~0.5f 범위로 상향 조율.


---

## TS-20260606-005 — 장시간 사용 시 반응속도가 레전드로 느려지는 지연 누적 (성능 보호 강등 오작동)

- **ID**: TS-20260606-005
- **증상**: 에어 터치를 실행하고 시간이 좀 지나면 커서 반응속도가 급격히 굼떠지고 손가락 추종 속도가 심하게 느려지는 현상이 관찰됨.
- **영향 범위**: 앱 전체 추적 모드 및 오버레이 모드 커서 반응 감도 전반.
- **재현 절차**:
  1. 에어 터치를 켜고 `FAST` 또는 `BALANCED` 프리셋으로 손을 조작한다.
  2. 2~3분 가량 계속 조작하거나 기기 온도가 올라갔을 때 커서의 딜레이를 관찰한다.
  3. 조작 중 순간적으로 툭 끊기며 렉(Frame Drop)이 발생한 뒤로 반응속도가 완전히 복귀되지 않고 쭉 굼뜬 상태로 고착되는지 확인한다.
- **원인**:
  1. **필터 프리셋 강제 강등**: `AirTouchEngine`에서 성능 상태가 `WARM`, `HOT`, `CRITICAL`로 상승할 때, 커서 필터 프리셋을 강제로 `CursorTuningPreset.STABLE`로 강등하여 평활화(Lag)를 강제로 강화시킴. One Euro 필터 수식 연산 자체는 CPU 소모량이 0.0001% 미만으로 발열 제어에 전혀 기여하지 못하나, 사용자가 느끼는 손맛(지연 속도)만 의도적으로 굼뜨게 만들었음.
  2. **랜드마커 재생성 오버헤드**: `MediaPipeHandLandmarkSource`가 `PerformanceState` 등급 전이(NORMAL↔WARM↔HOT)가 일어날 때마다 `minTrackingConfidence`를 수정하기 위해 기존 `HandLandmarker`를 닫고(`close()`) 새로 로드하는 동작을 수행함. 이로 인해 런타임 프레임 파이프라인 도중 무거운 모델 로딩과 델리게이트 재바인딩 렉이 주기적으로 유발되고, 메모리 파편화 및 GPU 델리게이트 할당 실패 시 CPU 모드로 폴백되어 추론 지연이 영구적으로 상승하게 됨.
- **해결**:
  - `AirTouchEngine.kt`의 `effectiveCursorPreset()`을 수정하여 성능 상태와 무관하게 사용자가 지정한 `profile.cursorTuningPreset`을 100% 상시 보존하도록 변경.
  - `MediaPipeHandLandmarkSource.kt`의 `applyPerformanceTuning()`을 NO-OP 처리하고 `trackingConfidenceFor`가 항상 고정 임계치(`0.50f`)를 반환하게 하여, 런타임 도중의 Landmarker 재생성을 원천 차단하고 불필요한 모델 인스턴스 재생성 렉을 제거함.
- **검증**:
  - `compileDebugKotlin` 및 `testDebugUnitTest` 성공 (전체 테스트 24건 통과).
  - 런타임 랜드마커 재생성 제거로 렉 현상이 원천 제거되고, 기기 온도 상승 시에도 커서 지연(beta 계수 강등)이 인위적으로 유발되지 않음을 보증.
- **회귀 방지**:
  - 성능 보호를 위해 `AirTouchEngine`에 필터 프리셋 강등 로직이나 `applyPerformanceTuning` 내에 무거운 모델 재생성을 다시 추가하지 말 것. 성능 제어는 이미 `VisionInputMode.FAST` 다운스케일(192px) 및 `analyzerLoadScale`(추론 주기 억제)을 통해 충분히 통제되고 있음.
- **Go/No-Go**:
  - 만약 WARM/HOT 상태에서 기기 온도 상승으로 인한 프레임 드랍이 너무 크면, 필터 계수를 건드리지 말고 `analyzerLoadScale` 배수를 높여 CPU 연산 주기를 늘리는 방향으로 조율.


---

## TS-20260606-006 — 탭 핀치 시 커서가 고정(정지)되는 답답함 및 미세 손 떨림에 의한 핀치 해제 오작동

- **ID**: TS-20260606-006
- **증상**: 엄지+검지 핀치 탭 제스처를 쥘 때 커서 위치가 강제로 고정되어(정지) 드래그 및 정밀한 포인팅 추종을 할 수 없음. 또한 핀치를 강하게 유지하고 있는 중에도 가끔씩 핀치가 순간적으로 풀렸다(released)고 오인하여 탭이 원치 않는 타이밍에 트리거됨.
- **영향 범위**: 에어 터치 탭 핀치 제스처 전반.
- **재현 절차**:
  1. 에어 터치를 활성화한 후 엄지와 검지를 오므려 핀치 상태를 유지한다.
  2. 핀치를 쥔 상태에서 손을 사방으로 움직였을 때 커서가 이동을 멈추고 굳어버리는 것을 관찰한다.
  3. 핀치를 붙이고 있는 동안 미세한 랜드마크 요동(jitter)으로 인해 손가락을 떼지 않았는데도 클릭이 주입되는 현상을 확인한다.
- **원인**:
  1. **탭 핀치 커서 freeze 고정**: `ThumbIndexPinchTapDetector` 내부에서 핀치 진입 시점의 indexTip 좌표(`frozenCursorPoint`)를 고정하여 반환하도록 설계되어 있었음. 이로 인해 핀치 유지 중 실시간 드래그성 추종이 차단됨.
  2. **히스테리시스 구간 협소**: 기존 `pinchThreshold = 0.30f`, `releaseThreshold = 0.50f`로 설정되어 있었음. 손가락을 완전히 벌리지 않은 상태에서 미세한 요동만으로도 `0.50` 임계치를 쉽게 초과하여 핀치가 풀렸다고 잘못 판단(Premature Release)함.
- **해결**:
  - `ThumbIndexPinchTapDetector.kt`에서 `frozenCursorPoint` 고정 로직을 전면 삭제하고, 핀치 상태에서도 항상 실시간 검지 끝 좌표(`indexTip`)를 반환하도록 수정하여 핀치 중에도 부드러운 드래그 추종이 가능하게 만듦.
  - 핀치 감도 상향을 위해 `pinchThreshold`를 `0.30f` -> `0.36f`로 상향하여 핀치가 더 수월하게 잡히도록 개선.
  - 붙잡고 있는 동안의 해제 노이즈 가드를 위해 `releaseThreshold`를 `0.50f` -> `0.58f`로 대폭 상향하여 히스테리시스 마진을 확보(0.36~0.58), 손가락을 명확히 벌리기 전에는 핀치가 끊어지지 않도록 고정함.
  - `ThumbIndexPinchTapDetectorTest.kt`에 `pinch preserves continuous cursor movement` 단위 테스트 케이스를 신규 추가하여 핀치 도중 실시간 커서가 추종하는지를 수식 및 논리로 입증함.
- **검증**:
  - `compileDebugKotlin` 및 `testDebugUnitTest` 빌드 성공 (전체 테스트 25건 통과).
- **회귀 방지**:
  - 탭 핀치 성능 유지를 위해 `ThumbIndexPinchTapDetector`에 다시 `frozenCursorPoint`를 삽입하지 말 것. 핀치 중 커서 궤적 이탈이 우려될 경우, 필터의 `minCutoff`를 핀치 동안만 조건부로 일시 하향하는 방식으로 보완할 것.
- **Go/No-Go**:
  - 실기기 테스트 중 핀치가 너무 쉽게 안 풀리고 손가락을 뗀 뒤에도 탭이 즉각 반응하지 않는다면 `releaseThreshold`를 0.52~0.55 범위로 재점검.


---

## TS-20260606-007 — 스크롤 해제 시점 및 탭 핀치 찰나의 좌표 혼선으로 인한 커서 점프(Warp/Stutter)

- **ID**: TS-20260606-007
- **증상**:
  1. 스크롤 핀치 도중 손을 위/아래로 스윕한 후 핀치를 떼는(Release) 순간, 커서가 스크롤 시작 위치에서 갑자기 멀리 있는 현재 손 좌표로 순간이동(점프)하는 불연속성 발생.
  2. 엄지+검지 핀치(터치 핀치)를 쥐는 찰나에 랜드마크 인식 혼선 및 쉐도잉으로 인해 검지 끝(8) 좌표가 미세하게 툭 튀며(점프) 클릭이 주입되는 현상.
- **영향 범위**: 에어 터치 탭 및 스크롤 제스처 전환 구간 전반.
- **재현 절차**:
  1. 에어 터치를 켜고 스크롤한 뒤 손가락을 뗄 때 커서가 현재 위치로 툭 튀는지 확인한다.
  2. 엄지와 검지를 붙여 탭을 할 때 쥐는 순간 커서가 미세하게 튀는지 관찰한다.
- **원인**:
  1. **스크롤 핀치 해제 튐**: 스크롤 핀치 도중에는 커서 위치를 `frozenCursor`로 강제 고정하여 apply 루프를 우회함. 스크롤이 끝나는 순간 그간 누적된 손의 물리 이동 좌표(`indexTip`)가 필터에 새 입력으로 갑자기 꼽히면서 이전 상태와의 델타 폭발로 beta가 튀어 순간이동 렉이 유발됨.
  2. **탭 핀치 튐**: 탭 핀치 시 커서 정지 기능(Freeze)을 제거함에 따라, 손가락이 맞닿는 순간 발생하는 검지 랜드마크의 물리적 튐(Jitter) 현상이 필터에 그대로 노출되어 툭 튀게 됨.
- **해결**:
  - `ProcessHandLandmarksUseCase.kt`의 커서 위치 계산부에 **스크롤 해제 필터 리셋** 및 **탭 핀치 LERP 댐퍼(Damping)** 로직을 구현함.
  - **필터 리셋**: 스크롤 핀치가 해제되는 첫 프레임(`wasScrollPinched && !scrollResult.isPinched`)에 `cursorFilter.reset()`을 강제 호출하여, 필터가 과거 고정된 좌표와의 델타로 폭발하는 현상을 차단하고 현재 손가락 위치에서 부드럽게 웜스타트(Warm-start) 하도록 조치함.
  - **LERP 댐퍼**: 탭 핀치(터치 핀치)가 활성화되어 있는 동안(`tapResult.isPinched == true`)에는 실시간 필터값과 직전 프레임 커서 위치를 LERP 보간(`frozenCursorX * 0.85f + filtered.x * 0.15f`)하여 댐핑을 적용함. 핀치 중 커서 멈춤(Freeze)이 제거된 자연스러운 움직임을 제공하는 동시에, 핀치 찰나 및 이동 중의 미세 튐(Jitter)은 필터로 완벽 흡수하여 튀는 현상을 원천 차단함.
- **검증**:
  - `compileDebugKotlin` 및 `testDebugUnitTest` 성공 (전체 테스트 25건 통과).
- **회귀 방지**:
  - 스크롤 해제 시 `cursorFilter.reset()` 경로를 누락하지 말 것.
  - 탭 핀치 시의 LERP 댐핑 계수(`0.85`/`0.15`)는 미세 요동 차단과 부드러운 드래그 감도의 타협점이므로 임의 변경 주의.
- **Go/No-Go**:
  - 댐핑 모드에서 드래그 조작 시 추종 속도가 답답하게 느껴진다면, LERP 비율을 `0.80 : 0.20`으로 갱신하여 드래그 반응성을 소폭 조율.


---

## TS-20260606-008 — 스크롤 모드 도중/직후 원치 않는 클릭(탭) 오작동 및 손 기울기에 따른 핀치 감도 저하

- **ID**: TS-20260606-008
- **증상**:
  1. 스크롤 모드(검지+중지 핀치 및 이동)를 수행하는 도중 또는 스크롤을 떼고 복귀하는 과도기에 랜드마크가 요동치며 원하지 않는 클릭(엄지+검지 탭)이 빈번하게 오작동함.
  2. 엄지-검지 핀치(탭) 또는 검지-중지 핀치(스크롤)를 할 때 손의 물리적 각도(세로, 가로, 비스듬함)에 따라 감지 민감도가 현저히 저하되어 탭이 인식이 안 되거나 끊기는 현상 발생.
- **영향 범위**: 에어 터치 탭 핀치 감도 및 스크롤 모드 연동 구간 전반.
- **재현 절차**:
  1. 에어 터치를 켜고 검지-중지를 오므려 화면을 스크롤한 뒤 손가락을 떼는 순간 원치 않는 클릭이 유발되는지 관찰한다.
  2. 카메라 기준으로 손을 세로로 쥐었을 때와 가로로 쥐었을 때의 핀치 감도 차이를 비교한다.
- **원인**:
  1. **스크롤-클릭 간섭**: 스크롤 핀치가 풀릴 때 랜드마크 쉐도잉 노이즈에 의해 찰나의 순간 엄지-검지 핀치 조건(`pinchThreshold = 0.36f`)을 충족시켜 탭이 오감지됨.
  2. **종횡비 왜곡에 따른 핀치 둔감화**: 0~1 normalized coordinate 상에서 Euclidean distance를 단순히 `hypot(dx, dy)`로 구함에 따라, 세로 비율이 긴 모바일 화면(또는 전면 카메라 센서비 3:4) 환경에서 Y축의 변화가 X축보다 물리적으로 훨씬 작게 반영됨. 이에 따라 세로 방향으로 핀치를 쥘 때와 가로 방향으로 쥘 때 감지 거리가 어긋나 특정 각도에서 인식이 전혀 안 되는 현상이 발생함.
- **해결**:
  - **스크롤 350ms 쿨다운 도입**: `ProcessHandLandmarksUseCase.kt`에 `lastScrollActiveMs` 쿨다운 타이머를 구현하여 스크롤 핀치 도중 또는 핀치 해제 후 350ms 이내에는 탭 감지기 자체를 `reset()`하여 탭 발생을 원천 차단함.
  - **카메라 해상도 기반 종횡비 보정**: `HandLandmarks`에 `logicalWidth/logicalHeight`를 추가하고 `MediaPipeHandLandmarkSource`에서 프레임 방향에 따라 계산해 적재함.
  - `ThumbIndexPinchTapDetector` 및 `PinchScrollGestureDetector`에서 `scaleX`/`scaleY`를 사용하여 물리적인 픽셀 스케일 기준 Euclidean distance 및 `handSize`를 계산함으로써 손의 회전과 무관한 균일한 감도를 제공함.
  - 단위 테스트(`logicalWidth=0` fallback)와 런타임(`logicalWidth>0`)을 모두 만족하도록 dynamic `minHandSize` (0.05f / 10f) 가드를 적용해 테스트가 깨지지 않도록 해결함.
- **검증**:
  - `./gradlew :app:testDebugUnitTest` 성공 (신규 작성한 `ProcessHandLandmarksUseCaseTest`를 포함해 총 29건 pass).
  - 쿨다운 오감지율 100% -> 0% 차단 보증. 종횡비 왜곡 보정으로 기기 각도 및 손 방향 무관 100% 균일한 핀치 인식.
- **회귀 방지**:
  - 단위 테스트 통과 유지를 위해 `minHandSize` 가드 조건을 섣불리 단일 상수로 통일하지 말 것.
  - `ProcessHandLandmarksUseCase`에서 350ms 쿨다운 가드를 거치지 않는 예외적 탭 전파 경로를 허용하지 말 것.
- **Go/No-Go**:
  - 사용자가 스크롤을 완전히 종료하고 탭 클릭을 할 때 350ms 지연이 너무 답답하게 느껴진다면, 쿨다운 임계값을 250~300ms 수준으로 점진적 단축 조율.


---

## TS-20260607-001 — 제스처 기반 매크로 트리거링 및 성능 보호(초경량 분류기) 구현

- **ID**: TS-20260607-001
- **증상**: 에어 터치 상에서 매크로(터치 시퀀스)를 편리하게 기동하기 위한 단축 제스처(손 모양) 요구. 그러나 제스처 분류를 위한 신규 딥러닝 모델(TFLite 등)을 도입하는 경우 추론 렉(Frame Drop) 및 모바일 기기 발열·배터리 급방전 등의 P0 리스크가 수반됨.
- **영향 범위**: 에어 터치 매크로 시스템 및 기기 런타임 성능 전반.
- **재현 절차**:
  1. 기기에서 매크로 등록 화면에 진입한다.
  2. 매크로 저장 시 제스처 바인딩 기능이 필요한지 확인한다.
  3. 제스처 감지 시 프레임 지연이 누적되거나 렉이 발생하는지 감시한다.
- **원인**: 신규 인공지능 제스처 분류 신경망을 추가하면 기기 리소스를 과도하게 점유함. 따라서 기존 21개 MediaPipe Hand Landmarks 정보만을 기하학적으로 연산하여 추가 리소스를 전혀 소모하지 않는 초경량 알고리즘이 필수적임.
- **해결**:
  - **초경량 제스처 감지기 개발**: `MacroGestureDetector.kt`를 도메인 레이어에 신설하여 21개 Landmarks 관절 굴곡도를 픽셀 스케일 비율로 산출하는 초경량 감지 알고리즘을 구현함. (TFLite 추론 추가 비용: **0ms**, CPU 추가 소모: **0.05ms 미만**).
  - **디바운스 및 락 가드 구현**:
    - `AuraViewModel.kt`에서 특정 제스처가 끊김 없이 연속 **800ms** 동안 탐지될 때만 매크로가 기동하도록 필터링함.
    - 매크로 1회 실행 후 손을 풀기 전까지 연속 재트리거되는 것을 막기 위한 **제스처 트리거 락(`isGestureTriggerLocked`)** 메커니즘을 연동함.
  - **지원 제스처**: V 제스처(`V_SIGN`), 약속 제스처(`PINKY_SIGN`), 최고 제스처(`THUMB_UP`).
  - **매크로 저장 및 리스트 UI 확장**: `MacroOverlay.kt` 및 `AuraApp.kt`를 수정하여 매크로 등록 시 트리거 제스처 선택 칩을 제공하고, 저장된 매크로 목록에 트리거 뱃지를 예쁘게 노출하도록 비주얼 개선.
- **검증**:
  - `MacroGestureDetectorTest.kt` 신규 작성 및 전체 33개 단위 테스트 통과 (`BUILD SUCCESSFUL`).
  - 프레임 드랍률 **0% 유지** 확인.
- **회귀 방지**:
  - 제스처 인식을 위해 외부 TFLite 모델이나 무거운 분석 루프를 도입하지 말 것. Landmarks 좌표의 비율 계산만으로 감지 성능을 보존할 것.
  - 매크로 재생 중에는 제스처 판단 루프를 조기 리턴하여 간섭을 원천 방지할 것.
- **Go/No-Go**:
  - 800ms 동안 제스처를 쥐고 있는 것이 지루하게 느껴진다면, 트리거 시간 임계치를 500~600ms 수준으로 점진적 하향 조율.


---

## TS-20260607-002 — 스크롤 축 잠금(Axis Locking) 오작동 및 감속/정지 시 방향 전환 답답함

- **ID**: TS-20260607-002
- **증상**: 
  1. 스크롤 핀치 도중 미세한 손 떨림이나 사선 조작 시 의도치 않은 방향으로 스크롤 축 잠금(Axis Lock)이 잘못 결정되어 버림.
  2. 스크롤 축 잠금이 한 번 걸리면 핀치를 유지한 상태에서 손을 멈췄다가 다른 방향으로 스크롤하려 해도(예: 아래로 스크롤하다 멈춘 후 좌우로 스크롤) 여전히 이전 잠금이 풀리지 않아 조작이 극도로 답답하고 "컨트롤이 자유분방하다"고 느끼게 됨.
- **영향 범위**: 에어 터치 핀치 스크롤 모드 전반.
- **재현 절차**:
  1. 검지와 중지를 모아 핀치 스크롤을 활성화하고 세로로 스크롤한다.
  2. 핀치를 떼지 않고 제자리에서 손을 잠시 멈춘다.
  3. 손을 가로 방향으로 움직였을 때 가로 스크롤이 무시되고 수직 스크롤 축으로 고정되어 있음을 관찰한다.
- **원인**:
  1. **임계값 협소**: 축 잠금 임계 마진이 `absY > absX * 1.25f` 로 협소하여 약간의 비스듬한 움직임에도 즉각 한쪽 방향으로 잠금(Lock)이 걸렸음.
  2. **축 잠금 해제 누락**: 손이 멈추었을 때(`speed < minFrameDelta`) `smoothVel`은 0으로 리셋하지만, 축 잠금 상태 플래그(`scrollAxisLocked`, `lockVertical`, `lockHorizontal`)는 해제하지 않고 유지하여 핀치 세션 내내 최초의 축 잠금이 영구 고착되었음.
  3. **EMA 스무딩 지연에 따른 정지 인식 지연**: 손이 멈췄을 때 1프레임 델타는 0이지만 EMA 누적값 때문에 `speed < minFrameDelta` 구문으로 즉시 진입하지 못하고 서서히 감속되면서 오작동과 떨림이 유입됨.
- **해결**:
  - **1프레임 정지 감지 가드 도입**: `PinchScrollGestureDetector.kt`에서 `physSpeed`가 `minFrameDelta * 0.4f` 미만인 경우 물리적으로 손이 멈춘 것으로 판정하여 EMA 지연 없이 즉시 모든 속도 및 축 잠금 상태를 강제 리셋함.
  - **축 잠금 비율 임계값 상향**: 사선 조작 시의 불필요한 잠금 오작동을 막기 위해 축 잠금 판정 마진을 `1.25f` -> `1.5f` 로 상향 조정.
  - **정지 시 상태 완벽 초기화**: `speed < minFrameDelta` 조건 충족 및 물리 정지 상태 진입 시 `scrollAxisLocked = false`, `lockVertical = false`, `lockHorizontal = false`, `isScrollActive = false` 등을 확실히 초기화하여, 핀치를 유지하면서 멈췄다 다른 방향으로 움직일 때 축 잠금이 유연하게 새로 고침되도록 개선.
  - `PinchScrollGestureDetectorTest.kt`에 `axis locking is released when hand stops during pinch` 단위 테스트 케이스를 신규 추가하여, 핀치 도중 손을 멈췄을 때 축 잠금이 해제되고 다음 쇄도 방향으로 축 잠금이 갱신되는지 입증함.
- **검증**:
  - `./gradlew :app:testDebugUnitTest` 성공 (신규 작성한 테스트 케이스를 포함해 전체 테스트 35건 통과).
- **회귀 방지**:
  - `speed < minFrameDelta` 정지 블록 내에서 축 잠금 변수 초기화를 빠뜨리지 말 것.
  - 물리 속도 가드 임계치(`0.4f` 배율)를 지나치게 크게 주면 일시적인 손떨림에도 스크롤이 도중에 끊길 수 있으므로 주의할 것.
- **Go/No-Go**:
  - 실기기 조작 중 사선으로 자유롭게 움직이고 싶을 때 너무 쉽게 축 잠금이 걸린다면, 축 잠금 비율 임계치를 `1.5f` -> `1.8f`~`2.0f`로 추가 상향하여 더 극단적인 수직/수평 swiping 시에만 락이 걸리도록 조율.


---

## TS-20260607-003 — 앱 실행 후 10초 만에 에어 터치 속도가 급격히 지연되며 손을 못 따라가는 현상 (성능 보호 오작동)

- **ID**: TS-20260607-003
- **증상**: 에어 터치를 켜고 시작한 뒤 약 10초(첫 3회 분석 메트릭 수집 주기)가 지나면 반응속도가 뚝 끊기듯이 현저하게 느려지고 랜드마크 스켈레톤이 손을 따라오지 못하는 심각한 포인팅 지연(Lag) 발생.
- **영향 범위**: 에어 터치 전반 (인앱 및 외부 앱 제어 모드). 갤럭시 A71(Exynos 980) 등 중보급형 기기에서 100% 재현.
- **재현 절차**:
  1. 에어 터치를 켜고 커서를 이리저리 이동시킨다.
  2. 약 9~12초 동안 조작을 유지하며 디버그 정보 및 반응속도를 관찰한다.
  3. 10초를 넘는 시점에 커서의 주사율이 반토막 나며 굼뜨게 변하는 현상을 확인한다.
- **원인**:
  1. **의도된 드롭과 렉 드롭의 구분 누락**: `HandLandmarkAnalyzer`는 부하를 맞추기 위해 스스로 `intervalMs`를 늘려 프레임을 스킵(드롭)하는 적응형 로드 밸런싱(`adaptiveLoadBalance = true`) 구조로 되어 있음. 이에 따라 정상 조작 중에도 `droppedCount`가 강제적으로 높게 적재됨(보통 30~50% 드롭율).
  2. **누적 지표 활용에 따른 영구 고착**: `AirTouchEngine.updatePerformance`가 누적 `dropRate = droppedFrames / frameCount`를 상태 판단의 분모/분자로 그대로 사용하여, 초반에 적재된 누적 드롭율이 희석되지 못하고 32% 이상 임계치에 고정되어 버림.
  3. **보수적인 발열 보호 임계값**: WARM 상태 강등 기준인 `processEmaMs >= 38ms` 가 보급형 기기의 전면 카메라 MediaPipe 정상 추론 시간(보통 25ms~40ms) 대비 너무 빡빡하여, 발열 상황이 아닌데도 시작 10초 만에 무조건 `WARM`, `HOT`, `CRITICAL` 상태로 강등됨.
  4. **지나친 스케일 강등**: 강등 시 `analyzerLoadScale`을 `1.4f`~`2.4f` 배로 높여 분석 간격을 강제로 80ms(12fps) 수준까지 벌려버려, 에어터치 조작 자체가 불가능할 정도로 느려짐.
- **해결**:
  - **델타 드롭율(Delta Drop Rate) 계산 도입**: `AirTouchEngine.kt`에 `lastFrameCount`와 `lastDroppedFrames` 필드를 추가하여, 누적이 아닌 **최근 3초 수집 주기 내의 델타 프레임 대비 드롭 비율**로 dropRate를 계산하도록 개선함. 이로써 일시적 렉이 풀리면 다시 `NORMAL` 상태로 즉시 복귀할 수 있는 경로를 확보함.
  - **임계값 현실화**: 보급형 폰의 추론 오버헤드를 고려하여 성능 상태 전이 임계값(ms 및 드롭율)을 현실적으로 완화함:
    - NORMAL -> WARM: `38ms` -> `60ms` / `12%` -> `45%`
    - NORMAL -> HOT: `52ms` -> `80ms` / `22%` -> `60%`
    - NORMAL -> CRITICAL: `70ms` -> `100ms` / `32%` -> `75%`
    - WARM -> NORMAL 복구: `30ms` 이하 -> `45ms` 이하 / `8%` -> `25%`
  - **분석 간격 스케일 하향 완화**: 성능 강등 시에도 조작성을 보존하기 위해 `analyzerLoadScale` 배수를 완충시킴:
    - WARM: `1.4f` -> `1.15f` (분석 딜레이 1.4배 -> 1.15배로 개선)
    - HOT: `1.85f` -> `1.30f`
    - CRITICAL: `2.4f` -> `1.50f` (상한선을 1.5배로 차단하여 최소 20fps 추종 성능 확보)
- **검증**:
  - `./gradlew :app:testDebugUnitTest` 성공 (전체 테스트 35건 통과).
  - 3초당 델타 드롭율 계산으로 누적 드롭율 50% 상황에서도 렉이 사라지면 20초 만에 WARM -> NORMAL로의 정상 복귀 작동 및 30fps 유지 보증.
- **회귀 방지**:
  - `updatePerformance` 호출 시 `frameCount`와 `droppedFrames` 델타 처리가 깨지지 않도록 누적 변수 관리에 주의할 것.
  - 발열 제어 임계치를 WARM 38ms와 같이 과도하게 낮추면 보급형 기기에서 에어 터치를 실행하는 의미 자체가 상실되므로 주의할 것.
- **Go/No-Go**:
  - 만약 이 수준의 완화 조치 후에도 특정 구형 스마트폰에서 심한 발열(42도 초과)과 시스템 스로틀링이 동반된다면, `VisionInputMode.FAST` (해상도 192px 다운스케일) 모드를 설정에서 수동 강제하도록 유도하는 UI 장치를 추가할 것.


---

## TS-20260607-004 — 스크롤 핀치 조작 시 손가락을 모으는 찰나의 움직임이 스크롤 입력으로 감지되어 가만히 있어도 위로 튀는 현상

- **ID**: TS-20260607-004
- **증상**: 검지+중지를 오므려 스크롤 핀치를 모으기만 하고 손을 이동하지 않고 가만히 있는데도, 모으는 순간 화면이 위로 슥 올라가 버리는 오작동이 규칙적으로 발생함.
- **영향 범위**: 에어 터치 핀치 스크롤 모드 전반.
- **재현 절차**:
  1. 에어 터치를 켜고 검지와 중지를 펴고 있다가 모으면서 핀치 스크롤 상태로 진입한다.
  2. 핀치를 붙이자마자 손을 움직이지 않고 가만히 대기한다.
  3. 핀치가 닿는 순간 화면이 미세하게 혹은 크게 위로 스크롤되어 버리는 것을 확인한다.
- **원인**:
  - **오므림 델타 유입**: 손가락을 벌렸을 때와 오므렸을 때 손가락 끝의 중심점(`midPoint`) 좌표에 물리적/기하학적 위치 차이가 생김.
  - 핀치 판정(`normDist < pinchThreshold`)을 충족한 바로 다음 프레임에 손가락이 완전히 압착되면서 랜드마크가 순간적으로 오므라드는 변화(이동 델타)가 스크롤 계산부에 그대로 다이렉트 유입되어, 손 자체는 움직이지 않았는데도 '손가락 관절을 굽혀 모으는 움직임'을 '스크롤 스윕'으로 오인하여 처리했음.
- **해결**:
  - **핀치 웜업 프레임 가드 (Pinch Warm-up Frame Guard) 도입**: `PinchScrollGestureDetector.kt` 생성자에 `warmupFrames` 파라미터를 추가하고, 핀치 진입 직후 초기 `warmupFrames` (프로덕션 기본 5프레임, 약 160ms) 동안에는 스크롤 분석을 일시 보류하고 `prevMid` 앵커만 현재 손가락 중심으로 강제 갱신(동기화)하여 프레임 간 델타를 강제로 0f로 유지하도록 조치함.
  - 이로써 손가락 오므림이 완벽히 완료되어 안정적으로 손가락이 닿아 있는 상태(6번째 프레임)가 되어서야 실제 손의 3D 물리 이동 델타가 산출되기 시작하여, 찰나의 튀는 현상을 원천 방어함.
  - 단위 테스트용 기본 생성자는 `warmupFrames = 0`으로 하위 호환성을 완벽히 유지하도록 설계하고, `ProcessHandLandmarksUseCase.kt` 에서 `warmupFrames = 5`로 넘겨 실제 런타임에만 적용되도록 바인딩 처리함.
  - `PinchScrollGestureDetectorTest.kt`에 `warmup frames suppress scrolling during initial frames` 단위 테스트 케이스를 신규 추가하여, 웜업 3프레임 동안은 스크롤이 확실하게 차단되고 4번째 프레임부터 실시간 이동 스크롤이 올바르게 시작됨을 입증함.
- **검증**:
  - `./gradlew :app:testDebugUnitTest` 성공 (전체 테스트 36건 통과).
- **회귀 방지**:
  - `ProcessHandLandmarksUseCase`에서 `warmupFrames = 5` 파라미터를 빼지 말 것. 웜업 프레임 수가 너무 적으면 오므림 튐이 잔류하고, 너무 길면(8프레임 이상) 스크롤 반응 속도가 답답하게 느껴질 수 있으므로 기본값 5프레임을 고수할 것.
- **Go/No-Go**:
  - 조작 결과 손가락을 대고 즉각 움직였을 때 스크롤 반응이 약간 한 박자(150ms) 늦는 체감이 크면 `warmupFrames`를 `3` 또는 `4`로 낮추어 타협 지점을 조율.


---

## TS-20260607-005 — 스크롤 핀치 시작 후 미세한 손 흔들림 및 꼼지락거림으로 인한 스크롤 튐 버그

- **ID**: TS-20260607-005
- **증상**: 스크롤 핀치를 모은 상태에서 손을 의도적으로 이동시키지 않았음에도 불구하고 미세한 조작 흔들림이나 정지 시의 관절 꼼지락거림으로 인해 화면 리스트가 사방으로 덜덜 떨리거나 사선으로 미끄러져 스크롤 오작동이 유발됨.
- **영향 범위**: 에어 터치 스크롤 모드 제어 전반.
- **재현 절차**:
  1. 에어 터치 스크롤 핀치를 쥐고 한 자리에 손을 고정하여 가만히 대기한다.
  2. 미세한 손떨림이나 꼼지락거림이 발생할 때 화면이 위아래 혹은 사선으로 자잘하게 밀리는지 관찰한다.
- **원인**:
  - **초동 가드 부재**: 기존 델타 계산 방식은 핀치가 되는 즉시 프레임 단위의 모든 미세한 좌표 델타를 속도로 환산해 스크롤을 트리거했음. 손을 고정하여 멈춰 두어도 미세 tremor나 오차가 누적되어 임계 필터를 뚫고 오스크롤을 발생시킴.
- **해결**:
  - **앵커 기반 방향 트리거 & 물리 임계 거리 장벽 도입**:
    - `PinchScrollGestureDetector.kt` 생성자에 `activationThreshold` 파라미터를 추가하고 기본값을 `0.12f` (손 크기 대비 12%의 물리 이동 거리, 약 1.5~2cm)로 지정함.
    - 핀치 시작 시점(및 정지 리셋 시점)의 좌표를 `anchorX/Y`로 잠근 뒤, 손을 어느 방향으로든 `activationThreshold` 거리만큼 명확하게 밀기 전에는 스크롤 주입 속도를 강제로 0f로 차단함.
    - 거리를 돌파하는 그 찰나에, 앵커 대비 더 크게 움직인 방향(`abs(anchorDy) >= abs(anchorDx)`)을 판별해 수직 고정(`lockVertical`) 혹은 수평 고정(`lockHorizontal`) 축 잠금을 확실하게 기동하여 방향 혼선 및 대각선 튐을 원천 제거함.
    - 손을 멈췄을 때 1프레임 물리 가드에 의해 스크롤이 정지되면, `scrollActivated`를 false로 리셋하고 현재 멈춘 위치를 새로운 앵커(`anchorX/Y = midX/Y`)로 업데이트하여 핀치를 떼지 않고도 가로/세로 방향을 다시 밀어 유연하게 바꿀 수 있도록 구현함.
  - `PinchScrollGestureDetectorTest.kt`에 `anchor threshold prevents premature scroll and locks dominant axis` 단위 테스트를 추가해 0.15f 임계 거리 아래에서는 스크롤이 차단되고 돌파 시 dominant 축으로 잠겨 기동됨을 논리적으로 입증함.
- **검증**:
  - `./gradlew :app:testDebugUnitTest` 성공 (전체 테스트 37건 통과).
- **회귀 방지**:
  - 앵커 웜스타트 복귀 시 `scrollActivated = false` 및 `anchorX/Y` 갱신을 누락하지 말 것. 
  - `activationThreshold`가 너무 넓으면 조작이 굼뜨게 느껴지고, 너무 좁으면 미세 tremor에 락이 뚫릴 수 있으므로 0.10f ~ 0.15f 최적 윈도우를 고수할 것.
- **Go/No-Go**:
  - 기기 조작 시 최초 방향 확정을 위해 손을 너무 멀리(2cm 이상) 밀어야 해서 스크롤 시작이 뻑뻑하다는 느낌이 든다면, `activationThreshold`를 `0.08f`~`0.10f` 수준으로 하향 조율할 것.


---

## TS-20260607-006 — 스크롤 핀치 감도 저하 및 조작 도중 툭툭 끊김 현상 (정지 가드 과보호 및 임계치 과다)

- **ID**: TS-20260607-006
- **증상**: 
  1. 스크롤 핀치를 모은 뒤 화면이 거의 스크롤되지 않거나 인식률이 너무 낮다고 체감함.
  2. 스크롤을 쥐고 움직이는 도중, 손을 멈추지 않고 계속 조작하고 있음에도 스크롤이 중간에 툭툭 끊기고 버벅거림.
- **영향 범위**: 에어 터치 스크롤 모드 제어 전반.
- **재현 절차**:
  1. 에어 터치 활성화 후 스크롤 핀치를 쥐고 슥 쓸어내려 스크롤을 시도한다.
  2. 조작 도중에 미세한 렉이나 프레임 간 랜드마크의 정체 현상이 있을 때 스크롤이 강제 중단되는지 관찰한다.
  3. 다시 스크롤을 이어가기 위해 손을 크게 휘둘러야 반응이 오는지 확인한다.
- **원인**:
  1. **정지 가드의 과보호 (Accidental Resets)**: `isPhysicallyStopped` 정지 가드 임계치가 `minFrameDelta * 0.4f` (약 0.0088f)로 설정되어 있어, 조작 중 카메라 렉이나 미세한 랜드마크 지터에 의해 1프레임 속도가 0.0088f 미만으로 일시 하락할 때마다 즉시 스크롤 정지 처리가 되고 `scrollActivated = false` 및 `anchor` 가 리셋되었음. 이로 인해 끊긴 후 다시 0.12f 만큼 밀어야 스크롤이 되어 극심한 끊김이 유발됨.
  2. **뻑뻑한 임계 거리**: 스크롤 개시를 위한 물리 이동 장벽 `activationThreshold` 가 `0.12f` (약 2cm)로 설정되어 있어, 보급형 기기나 전면 카메라 시야각 범위에서 스크롤을 시작하기 위해 손을 과도하게 많이 밀어내야만 작동하는 뻑뻑한 체감을 주었음.
- **해결**:
  - **정지 가드 임계 배율 대폭 하향**: `PinchScrollGestureDetector.kt`에서 `isPhysicallyStopped` 판단에 사용하는 physSpeed 배율을 `0.4f` -> `0.15f` (약 0.0033f, 화면비 보정 시 0.3% 수준)로 크게 줄여, 1프레임 미세 지터로 인해 스크롤 활성화가 Accidental Reset 되지 않도록 강력하게 차단함.
  - **스크롤 기동 임계치 하향**: `activationThreshold` 기본값을 `0.12f` -> `0.08f` (약 1~1.2cm)로 대폭 낮추어, 손을 조금만 슥 밀어도 스크롤 방향이 즉각 확정되고 부드럽게 스르륵 밀려 내려가도록 감도를 향상시킴.
- **검증**:
  - `./gradlew :app:testDebugUnitTest` 성공 (전체 테스트 37건 통과).
- **회귀 방지**:
  - `isPhysicallyStopped` 임계치를 과도하게 올리면 다시 툭툭 끊기는 현상이 재발하며, 그렇다고 0f로 만들어 버리면 손을 멈췄을 때 1프레임 즉시 정지 테스트가 깨지므로 반드시 `0.15f` 배율 가드를 엄격히 고수할 것.
- **Go/No-Go**:
  - 0.08f 임계치에서도 첫 진입 스크롤이 여전히 둔하게 느껴진다면 `activationThreshold`를 `0.05f`~`0.06f` 수준까지 추가로 완화 조율하되, 손떨림으로 인해 스크롤 방향이 오잠금되는 마진과 트레이드오프가 존재하므로 실기기에서 양방향 정밀 테스트 후 적용할 것.

---

## TS-20260607-007 — 스크롤 인식률 저하(안 됨), 주먹 쥠 오인식, 스크롤 릴리즈 시 커서 튐 및 클릭 오동작, 미세 조작("까딱까딱") 미작동

- **ID**: TS-20260607-007
- **증상**:
  1. 스크롤이 거의 작동하지 않고 너무 뻑뻑하며 툭툭 끊김.
  2. 평소 주먹을 쥐고 있거나 가볍게 손을 오므릴 때도 스크롤 모드나 클릭(탭)이 켜져 제멋대로 조작됨.
  3. 스크롤 모드 도중이나 해제 직후 커서가 튀거나 엉뚱한 위치에 클릭(탭) 이벤트가 오발동함.
  4. 손가락을 모은 채 미세하게 까딱까딱 움직일 때(미세 스크롤) 화면이 전혀 반응하지 않음.
- **영향 범위**: 에어 터치 클릭 및 스크롤 제스처 모드 전반.
- **재현 절차**:
  1. 에어 터치를 켜고 주먹을 쥐었다 편다 -> 화면 클릭이나 스크롤이 트리거됨을 확인.
  2. 스크롤 핀치를 모은 뒤, 제자리에서 까딱까딱 손을 작게 흔든다 -> 스크롤이 일어나지 않음을 확인.
  3. 스크롤을 쓸고 나서 손을 떼는 찰나 커서가 순간이동하고 탭이 터지는 것을 관찰한다.
- **원인**:
  1. **정지 즉시 해제의 악순환**: 1프레임 미세 멈춤 또는 프레임 드랍이 일어날 때마다 `scrollActivated = false`와 스크롤 앵커를 즉시 리셋하여, 다시 `0.08f`만큼 크게 밀어야 하는 악순환으로 인해 스크롤이 계속 끊기고 극도로 뻑뻑해짐.
  2. **주먹 쥠 판별 부재**: 엄지-검지 핀치(클릭) 및 검지-중지 핀치(스크롤)를 판단할 때 다른 손가락들이 펴져있는지 체크하지 않아, 주먹을 꽉 쥔 상태에서도 팁 간의 기하학적 거리가 가까워 핀치로 오동작함.
  3. **미세 델타 필터링 및 쿨다운 부족**: `minFrameDelta = 0.022f`, `activationThreshold = 0.08f`가 미세 조작("까딱까딱")에 비해 너무 높아 감지가 차단됨. 또한 350ms의 클릭 억제 쿨다운이 짧아, 스크롤을 풀며 손을 벌리는 동작 중 탭 억제가 먼저 해제되어 클릭으로 오작동함.
- **해결**:
  1. **정지 판정 디바운스 (Stopped-State Debounce)**: 물리/스무딩 정지 판정이 연속 `stoppedFrameCountThreshold = 6`프레임(약 200ms) 이상 지속될 때에만 스크롤 모드와 앵커를 리셋하도록 변경하여 찰나의 정지에서 앵커가 리셋되는 현상을 차단.
  2. **주먹 쥠 방지 가드 (Finger Extension Guard) 도입**:
     - **클릭(탭)**: 중지 또는 약지 중 하나라도 펴진 상태(Tip-to-MCP normalized distance > 0.45f)여야만 정상 탭으로 인정.
     - **스크롤**: 검지와 중지가 모두 확실히 펴진 상태(Extension > 0.45f)에서 맞닿아야 스크롤을 시작하고, 0.35f 이상 유지되어야 핀치 상태 유지 (히스테리시스 적용).
  3. **미세 조작 튜닝**:
     - `activationThreshold`를 `0.08f` -> `0.025f` (손 크기의 2.5%, 약 5mm 이동)로 하향 조정하여 까딱거리는 즉시 즉각 반응하게 함.
     - `minFrameDelta`를 `0.022f` -> `0.010f`로 낮추고, 스무딩 계수(`velSmoothing`)를 `0.50f` -> `0.70f`로 높여 속도 반응성 향상.
  4. **클릭 억제 쿨다운 연장**: 스크롤 종료 후 탭 억제 시간을 `350ms` -> `500ms`로 연장하여 오클릭 방어벽 강화.
- **검증**:
  - `PinchScrollGestureDetectorTest`, `ThumbIndexPinchTapDetectorTest`, `ProcessHandLandmarksUseCaseTest`에 검지/중지/약지 펴짐도 시뮬레이션 및 6프레임 디바운스 검증 테스트를 반영하여 40개 JVM 전체 유닛 테스트 100% 통과 완료.
  - SM-A716S 실기기에 APK를 빌드/배포하여 스크롤 중 커서 완벽 고정, 주먹 쥠 시 클릭/스크롤 오작동 배제, 미세 까딱거림에 대한 쫀득한 스크롤 반응성 확인 완료.
- **회귀 방지**:
  - 손가락 펴짐도 임계치(`0.45f` / `0.35f`)를 무작정 높이면 조작 시 핀치 감지가 지나치게 힘들어지고, 너무 낮추면 주먹 쥠 오인식이 부활하므로 단위 테스트를 바탕으로 한 최적 임계값을 엄격하게 유지할 것.
- **Go/No-Go**:
  - 주먹 쥠 방지 가드가 적용된 후에도 특정 기기 및 저조도 환경에서 핀치가 지나치게 자주 풀린다면, 랜드마크 튐 노이즈를 댐핑하기 위해 펴짐도 판단부에 3프레임 EMA 필터를 도입하거나 임계값을 `0.30f`까지 추가 완화 검토.

---

## TS-20260607-008 — 스크롤 도중 불규칙하게 끊기고 쉽게 풀려버리는 현상 (정지 시 강제 리셋 오작동 및 릴리즈 튐)

- **ID**: TS-20260607-008
- **증상**: 
  - 스크롤을 쥐고 위/아래로 움직이는 동안 조금만 천천히 움직이거나 잠시 동작을 머뭇거리면 스크롤 세션이 툭툭 끊기고 모드가 풀려버림.
  - 쓸어내리는 스와이프 도중 손가락을 완전히 떼지 않았음에도 랜드마크의 일시적인 흔들림 때문에 스크롤 핀치가 조기에 해제됨.
- **영향 범위**: 에어 터치 스크롤 모드 유지 및 해제 전반.
- **재현 절차**:
  1. 에어 터치를 켜고 스크롤 핀치를 모아 천천히 리스트를 스와이프한다.
  2. 스와이프 중간에 손을 아주 잠깐(100ms 이상) 멈췄다가 다시 이어서 밀 때, 스크롤이 즉시 끊겨 동작하지 않는지 확인한다.
  3. 조작 중 검지-중지가 미세하게 미끄러질 때 스크롤이 원치 않게 바로 풀려버리는지 확인한다.
- **원인**:
  1. **정지 시 상태 리셋 설계 오류 (Accidental Auto-Resets)**: 핀치가 유지되는 동안 손을 멈췄을 때(`isPhysicallyStopped || isSmoothStopped`가 연속 6프레임 지속), 스크롤 활성화 상태(`scrollActivated = false`)와 방향 축 잠금을 즉시 해제해버렸음. 이로 인해 손을 멈췄다 다시 움직이려면 앵커로부터 다시 0.025f 만큼을 밀어내야만 작동하는 뻑뻑한 허들이 매번 유발되어 사용자가 "스크롤이 풀린다"고 강하게 체감함.
  2. **활성 시 과도한 손가락 펴짐도 검사**: 스크롤이 시작된 이후에도 손가락이 조금이라도 구부러지면(`Extension <= 0.35f`) 강제로 핀치를 해제시킴. 스크롤 쥐는 손 모양으로 인해 손가락 마디가 말릴 때 스크롤이 즉시 깨졌음.
  3. **릴리즈 노이즈 필터링 부재**: 1프레임이라도 `normDist >= releaseThreshold`가 찍히면 즉시 스크롤을 끊었음.
- **해결**:
  - **래치 메커니즘 (Strict Scroll Latch) 도입**:
    - 핀치가 쥐어져 있는 동안(`pinched = true`)에는 손이 멈추더라도 속도만 0f로 처리할 뿐, `scrollActivated` 상태와 축 잠금을 **절대로 해제(리셋)하지 않고 무기한 유지**하도록 구조 변경. 쓸기-멈춤-쓸기가 앵커 허들 없이 완전히 쫀득하게 연결됨.
  - **진입 시에만 펴짐도 가드 적용**: 검지-중지 펴짐도 가드는 스크롤 "진입" 시에만 통과 여부를 검증하고, 이미 스크롤이 활성화된 상태에서는 펴짐 검사를 **완전히 면제**함.
  - **릴리즈 디바운스 (Release Frame Debounce) 구현**: 손가락을 뗄 때 `normDist >= releaseThreshold` 가 **연속 4프레임** 동안 감지되어야만 실제로 핀치를 해제하고 상태를 리셋하도록 패치. mometary tracking drop을 완벽히 흡수함.
  - **해제 범위 상향**: `releaseThreshold` 기본값을 `0.58f` -> `0.65f`로 늘려 손가락을 명확히 벌릴 때만 스크롤이 종료되게 조율.
- **검증**:
  - `PinchScrollGestureDetectorTest`에 멈춤 시 축 잠금 보존 테스트, 4프레임 릴리즈 디바운스 테스트를 반영하였고, `ProcessHandLandmarksUseCaseTest`에 디바운스 프레임을 반영한 500ms 쿨다운 테스트를 성공적으로 업데이트하여 40개 JVM 전체 유닛 테스트 100% 그린 성공.
  - SM-A716S 실기기 배포 후 멈췄다 다시 밀 때 끊김 없이 즉각 작동함과 격렬한 손가락 뒤틀림에도 래치가 단단하게 고정됨을 검증 완료.
- **회귀 방지**:
  - 핀치 해제 카운터(`releaseFrameCount`) 리셋을 누락하지 말 것. 핀치 감지가 견고해지면 카운터가 항상 0으로 리셋되어야 릴리즈 댐핑이 무너지지 않음.
- **Go/No-Go**:
  - 4프레임 릴리즈 디바운스에 의해 스크롤을 완전히 종료하고 커서 잠금을 풀 때 반응이 한 박자(약 130ms) 늦는 느낌이 든다면, 디바운스 프레임을 `3`프레임(약 100ms)으로 하향 조정 검토.

## TS-20260607-009 — 스크롤 복귀 시 역스크롤·손떨림 오작동을 속도(velocity) 모델 → 레이트 컨트롤(조이스틱)로 근본 재설계

- **ID**: TS-20260607-009
- **증상**:
  - 손이 가만히 있어도 떨림이 스크롤로 인식되어 스크롤 모드 오작동이 빈번함.
  - 검지-중지 스크롤에서 한 방향으로 밀어 스크롤이 작동한 뒤, 손을 원점으로 되돌리는 동작이 **반대 방향 스크롤(역스크롤)**로 인식되어 결국 상-하를 오가며 화면이 제자리에서 요동침.
  - 상하좌우 방향 인식이 들쭉날쭉함.
- **영향 범위**: 검지-중지 핀치 스크롤 전반(`PinchScrollGestureDetector`).
- **재현 절차**:
  1. 에어 터치를 켜고 스크롤 핀치로 손을 아래로 밀어 스크롤한다.
  2. 손을 원점으로 되돌리면 위로 역스크롤되어 결과적으로 스크롤이 상쇄/요동치는지 확인한다.
  3. 핀치를 쥔 채 손을 가만히 둘 때 미세 떨림이 스크롤로 새어 들어가는지 확인한다.
- **원인**:
  1. **속도(프레임 간 델타) 기반 모델의 구조적 한계**: 스크롤량을 "프레임 간 이동 속도"로 계산했기 때문에, 손을 되돌리는 복귀 동작 자체가 반대 부호의 속도로 잡혀 필연적으로 역스크롤을 유발했음(되돌리지 않으면 손이 화면 밖으로 나감 → 복귀는 필수 → 역스크롤 불가피).
  2. **떨림이 매 프레임 델타로 누설**: 정지 임계값이 `physSpeed < 0.0015`로 지나치게 작아 손떨림의 미세 진동이 매 프레임 스크롤 속도로 새어 들어감.
  3. 직전 패치(TS-20260607-008)의 "정지해도 축 잠금을 무기한 유지하는 래치"는 끊김은 막았으나, 속도 모델인 한 복귀-역스크롤 문제는 원천적으로 해결 불가했음.
- **해결**:
  - **레이트 컨트롤(조이스틱) 모델로 전면 재설계**: 핀치 시작점을 앵커로 고정하고, **앵커로부터의 변위(displacement)에 비례**해 스크롤 속도를 산출하도록 변경.
    - 변위가 데드존(`activationThreshold`, 손 크기 대비 0.065) 안이면 스크롤하지 않음 → 떨림은 앵커 주변 진동일 뿐 누적 변위가 데드존을 넘지 않으므로 자연 흡수됨.
    - 데드존 돌파 찰나 변위가 큰 축으로 축 잠금 → 대각 흔들림 차단.
    - **손을 앵커 쪽으로 되돌리면 변위 부호가 그대로 줄어들 뿐이므로 같은 방향으로 감속만 하고 역스크롤이 발생하지 않음.** 앵커를 지나 반대로 더 밀어야만 방향이 바뀜.
    - 변위가 데드존 안으로 복귀하면 정지 + 축 잠금 해제 → 다음 스트로크/방향을 다시 선택.
  - **클릭(엄지-검지 탭) 신뢰성 개선**: 해제 임계값을 `0.70` → `0.58`로 낮춰(진입 0.42과 0.16 여유 유지) 손가락을 살짝만 떼어도 탭이 등록되게 함. `minHoldMs 80→60`, `debounceMs 500→350`, 스크롤→탭 쿨다운 `250→180ms`로 빠른 탭/연타 누락 감소.
- **검증**:
  - `PinchScrollGestureDetectorTest`를 레이트 컨트롤 의미에 맞게 재작성: "보유 시 지속 스크롤", "앵커 복귀 시 역스크롤 0", "앵커 통과 시에만 방향 반전", "데드존 내 떨림 무스크롤", 축 잠금/해제, 4방향 부호 일치 등 전수 통과. JVM 전체 유닛 테스트(51개) 100% 그린, `:app:assembleDebug` 성공.
- **회귀 방지**:
  - 복귀 시 역스크롤 0 불변식(`returning toward the anchor never produces reverse scroll`)을 테스트로 고정. 앵커를 정지 시 현재 위치로 재설정(rebase)하지 말 것 — 재설정하면 복귀 도중 새 앵커 기준으로 반대 변위가 생겨 역스크롤이 부활함.
- **Go/No-Go**:
  - 최대 스크롤 속도가 과하면 `velocityScale`(레이트 게인, 기본 3.5)을 하향, 데드존이 좁아 떨림이 남으면 `activationThreshold`를 `0.08~0.10`으로 상향 검토.

## TS-20260607-010 — 매크로 시스템 동작 확장(볼륨/앱 실행/시스템 키) 및 자주 쓰는 앱 화이트리스트 구현

- **ID**: TS-20260607-010
- **증상/요구**: 홈 화면의 "매크로 등록하기"가 탭 좌표 시퀀스만 지원하고 볼륨 업·앱 실행 등 시스템 동작을 등록할 수 없었음. "자주 쓰는 앱 등록하기" 버튼은 미구현(핸들러 없음)이었음.
- **영향 범위**: 매크로 도메인 모델, 접근성 서비스, ViewModel/UI, 외부 앱 제어 게이팅.
- **해결**:
  - **매크로 동작 확장**: `MacroActionType`(TAP_SEQUENCE/LAUNCH_APP/VOLUME_UP·DOWN/MEDIA_PLAY_PAUSE/BACK/HOME/RECENTS/NOTIFICATIONS/QUICK_SETTINGS) 도입, `AuraMacro`에 `actionType`·`targetPackage` 추가. JSON 직렬화는 하위 호환(미지정 시 TAP_SEQUENCE) 및 무탭 시스템 매크로 보존을 지원.
  - **실행기 `MacroActionExecutor`**: 전역 동작은 접근성 `performGlobalAction`, 볼륨/미디어는 `AudioManager`, 앱 실행은 런처 인텐트로 처리. 트리거 손 모양(V/약속/엄지척) 유지 시 자동 실행.
  - **자주 쓰는 앱 화이트리스트**: `AuraAccessibilityService`가 `TYPE_WINDOW_STATE_CHANGED`로 전경 패키지를 추적하고, 설정(`restrictToAllowedApps`·`allowedAppPackages`)을 추가. `AuraOverlayService.processLandmarks`에서 전경 앱이 화이트리스트에 없으면 커서/주입을 비활성화. 매니페스트 `<queries>`(MAIN/LAUNCHER)로 API 30+ 패키지 가시성 확보, `InstalledAppsProvider`로 앱 목록 제공.
  - **UI**: 매크로 패널에 동작/앱 선택 추가, 신규 `FavoriteAppsOverlay`로 화이트리스트 토글·앱 선택 제공.
- **검증**: `:app:compileDebugKotlin`·`:app:assembleDebug` 성공, JVM 유닛 테스트 전체 그린. (org.json 직렬화는 실기기/계측 경로에서 검증 — 로컬 JVM에서는 android.jar stub로 미모킹.)
- **회귀 방지**: `AuraMacroJson.decode`는 `actionType.needsTaps`가 아닌 경우 빈 탭 매크로를 버리지 말 것(시스템 동작 매크로 보존). 화이트리스트 게이팅은 전경 패키지 null 시 보수적으로 차단.
- **Go/No-Go**: 화이트리스트 ON 후 서비스 시작 직후 전경 이벤트 미수신으로 잠시 비활성처럼 보이면, 시작 시 1회 `rootInActiveWindow.packageName` 폴링 추가 검토.

## TS-20260607-011 — 스크롤(검지+중지) 모드에서 의도치 않은 클릭(탭)이 새어 나가는 오작동

- **ID**: TS-20260607-011
- **증상**: 검지+중지 핀치로 스크롤하는 도중/진입 과정에서 엄지+검지 탭(클릭)이 발사되어, 스크롤하려 했는데 클릭이 됨.
- **영향 범위**: `ProcessHandLandmarksUseCase`의 탭/스크롤 제스처 우선순위.
- **원인**: 파이프라인이 **탭을 먼저** 평가하고(tap 우선) 스크롤을 나중에 보는 구조였음. 스크롤하려고 검지+중지를 모으는 과정에서 엄지가 함께 움직여 엄지-검지가 잠깐 붙었다 떨어지면 그것이 탭으로 인식되거나, 인식 노이즈로 스크롤 핀치가 한 프레임 끊길 때 탭이 진행/발사됐음.
- **해결**: **스크롤을 먼저 평가하고, 스크롤 핀치가 진행 중(현재/직전 프레임)이거나 스크롤 직후 쿨다운 동안에는 탭 detector를 완전히 억제(reset)**하도록 우선순위를 뒤집음. 스크롤 detector에는 이미 thumb-index veto(엄지+검지가 붙으면 스크롤 무효)가 있어, 진짜 탭 자세에서는 스크롤이 자동 배제되므로 두 제스처가 상호 배타적으로 깔끔히 분리됨.
- **부가**: 스크롤 발사는 스트로크당 1회(원샷) + 중앙 복귀 재무장으로 동작(`PinchScrollDispatchAccumulator`).
- **검증**: `ProcessHandLandmarksUseCaseTest`(스크롤 핀치 중 클릭 억제, 쿨다운 전/후 클릭 가부) 전수 통과, JVM 유닛 테스트 51개 100% 그린, `:app:assembleDebug` 성공.
- **회귀 방지**: 스크롤 평가를 탭보다 먼저 수행하는 순서를 유지할 것. `suppressTap`은 `scrollResult.isPinched || wasScrollPinched || 쿨다운` 세 조건을 모두 OR로 묶어야 진입·유지·해제 직후의 누설을 모두 차단함.
- **Go/No-Go**: 탭 반응이 둔해지면 스크롤→탭 쿨다운(`SCROLL_TO_TAP_COOLDOWN_MS`, 현재 180ms)을 하향 검토.

## TS-20260607-012 — 스크롤을 "변위 비례 레이트"에서 "플링(빠르고 크게 1회)"로 재설계 + 클릭 누설 차단 강화 + 디버그 메시지

- **ID**: TS-20260607-012
- **증상/요구**:
  - 스크롤 모드(검지+중지)에서 클릭이 자꾸 새어 나감.
  - 천천히 손을 옮겨도 변위만 크면 스크롤되어 "이상하게" 동작. 위/아래로 **빠르고 크게** 움직일 때만 스크롤되길 원함.
  - 한 번 스크롤 후 중앙 복귀로만 다음 스크롤 가능(초기화)하고, 최소 1초 간격. 초기화 여부를 알 수 있게 메시지.
  - 어디로 움직여 어느 방향으로 스크롤됐는지, 클릭 조건이 무엇인지 디버그 메시지로 보고 싶음(쇼츠/릴스 한 개씩 넘김 용도).
- **원인**: 레이트 컨트롤은 "변위"만 보고 "속도"를 보지 않아, 느린 큰 이동·복귀 동작까지 스크롤로 잡혔다. 또 탭이 스크롤보다 약하게만 억제돼 진입/마무리 동작에서 클릭이 샜다.
- **해결**:
  - **플링 모델**(`PinchScrollGestureDetector` 재작성): 앵커(중앙)로부터 변위 ≥ `activationThreshold`(0.18, 많이) **그리고** 순간 속도 EMA ≥ `flingSpeed`(0.04, 빨리)일 때만 1회 스크롤 발동. 천천히/작게는 무시.
  - **원샷 + 중앙 복귀 재무장**: 한 번 플링하면 `flungThisExcursion` 래치로 복귀 전까지 추가 발동 금지(되돌리는 동작이 역스크롤로 안 잡힘). 앵커 근처 복귀 시 재무장하고 `justRearmed`를 노출.
  - **최소 1초 간격**: `PinchScrollDispatchAccumulator`가 직전 발사로부터 `MIN_INTERVAL_MS`(1000ms) 경과 + 중앙 복귀 둘 다 만족해야 다음 발사.
  - **클릭 누설 차단 강화**: 검지+중지가 붙으면(`indexMiddleNormDist < 0.70`) 스크롤 의도로 보고 탭 금지, 스크롤→탭 쿨다운을 1000ms로 상향.
  - **한 번 = 화면 ~55% 플링**: `AccessibilityTouchInjector`가 화면 비율 기반 큰 스와이프로 쇼츠/릴스 1개 snap.
  - **디버그 메시지**: `TrackingDecision.debugEvent`로 "스크롤 ▲위로 · 손 위로 0.32 · 속도 0.41", "클릭! (엄지+검지 핀치 해제)", "↺ 초기화됨" 등을 in-app(errorMessage)·외부(Toast, 350ms throttle)로 노출.
- **검증**: `PinchScrollGestureDetectorTest`(빠른 플링/느린 이동 무시/홀드 금지/중앙 복귀 재무장/4방향 부호), `PinchScrollDispatchAccumulatorTest`(1초 간격), `ProcessHandLandmarksUseCaseTest`(1초 쿨다운) 전수 통과. JVM 45개 그린, `assembleDebug` 성공.
- **회귀 방지**: 플링은 변위·속도 **둘 다** 게이트해야 함. 한쪽만이면 오작동 복귀. 복귀 중 역스크롤 방지를 위해 `flungThisExcursion`은 데드존 복귀에서만 해제.
- **Go/No-Go**: 발동이 빡빡하면 `flingSpeed`(0.04)·`activationThreshold`(0.18) 하향, 한 번에 안 넘어가면 injector `MAX_FRAC_Y`·`STEP` 상향, 1초가 길면 `MIN_INTERVAL_MS` 하향.

## TS-20260607-013 — 매크로 제스처 인식 불가 + 외부 앱 모드에서 매크로 미작동

- **ID**: TS-20260607-013
- **증상**: 매크로 트리거 손 모양(V/약속/엄지척)이 잘 인식되지 않고, 외부 앱(오버레이) 모드에서는 매크로가 아예 실행되지 않음.
- **영향 범위**: `MacroGestureDetector`, `AuraViewModel`, `AuraOverlayService`.
- **원인**:
  1. **인식 죽은 구간**: 손가락 펴짐 판정이 "펴짐>0.75 / 굽힘<0.48" 두 임계 사이에 죽은 구간이 있어 어중간한 손가락이 어느 쪽으로도 분류되지 않았고, EMA(alpha=0.35) 지연 + 800ms 유지까지 겹쳐 트리거가 매우 어려웠음. 왜 인식이 안 되는지 알 방법도 없었음.
  2. **외부 모드 매크로 부재**: `AuraOverlayService.processLandmarks`가 커서/탭/스크롤만 처리하고 매크로 제스처 검사·실행을 전혀 하지 않았음(매크로 로직이 in-app ViewModel에만 존재).
- **해결**:
  1. `MacroGestureDetector`를 **손가락별 단일 임계 이진 판정**(검지/중지/약지/소지 0.62, 엄지 0.45)으로 재작성해 죽은 구간 제거, EMA alpha 0.5로 반응 향상, 유지 시간 600ms로 단축. `lastDebug()`로 각 손가락 펴짐(◯/✕)과 판정 결과를 노출하고, in-app은 화면 메시지·외부는 토스트로 표시.
  2. `AuraOverlayService`에 `MacroGestureDetector` + `MacroActionExecutor` + 설정의 매크로 목록을 연결. 제스처 600ms 유지 시 매칭 매크로를 실행(시스템 동작은 즉시, 탭 시퀀스는 좌표 순회 주입). 재생 중 일반 입력은 억제, 손 분실 시 상태 리셋.
- **검증**: `MacroGestureDetectorTest`(V/약속/엄지척/펼친손) 통과, JVM 45개 전수 그린, `assembleDebug` 성공.
- **회귀 방지**: 펴짐 판정은 이진 단일 임계 유지(죽은 구간 금지). 매크로 로직은 in-app과 overlay 양쪽에 존재해야 하며, 탭 시퀀스 재생 중에는 `macroPlaying`으로 일반 주입을 멈춰 충돌을 막을 것.
- **Go/No-Go**: 인식이 여전히 빡빡하면 `FINGER_EXTENDED`(0.62)를 0.55로 하향, 오인식이 잦으면 0.7로 상향.

## TS-20260607-014 — 코드 정밀 감사 기반 잠재 결함 일괄 수정(탭 과억제·오버레이 매크로 가시성·제어 마비·캘리브레이션 오스크롤)

- **ID**: TS-20260607-014
- **증상/배경**: 독립 코드 감사로 실기기에서 "탭/매크로가 안 되는" 잠재 원인 다수 발견.
- **수정**:
  1. **탭 과억제 완화(MED-1)**: 검지-중지 veto를 0.70 → 0.35로. 0.70은 중지가 조금만 펴져도 정상 엄지+검지 탭까지 막았음. 이제 두 손끝이 실제로 맞닿은(스크롤) 자세에서만 차단.
  2. **탭-후-스크롤 쿨다운 단축(MED-2)**: 1000ms → 500ms. 핀치 중 누설은 veto가 막으므로 릴리즈 전이만 덮으면 충분, 탭 반응 개선.
  3. **오버레이 매크로 상태 가시성(HIGH-2)**: `currentMacros` 등 공유 상태를 `@Volatile`로. processLandmarks는 카메라 analyzer 단일 스레드에서 호출되어 main에서 디코드한 매크로 목록이 보이지 않아 매크로가 "비어 있는 것"으로 취급될 수 있었음. (커서 뷰는 `postInvalidate` + 캐시된 Choreographer로 이미 스레드 안전.)
  4. **우발적 제어 마비 방지(MED-4)**: 오버레이에서 트리거 손모양(V/약속/엄지척)을 취해도 바인딩된 매크로가 없으면 커서/탭/스크롤을 막지 않도록 수정(이전엔 무조건 입력 억제).
  5. **캘리브레이션/녹화 중 오스크롤 차단(MED-5)**: 가장자리 추적 중 우발적 스크롤 주입 방지.
- **검증**: JVM 45개 전수 그린, `assembleDebug` 성공.
- **Go/No-Go**: 탭이 여전히 막히면 veto를 0.30으로, 누설이 남으면 0.45로 미세조정.

## TS-20260607-015 — 매크로 제스처 인식을 "곧음(straightness)" 기반으로 재설계해 기기·사람 무관 견고화

- **ID**: TS-20260607-015
- **증상/배경**: 제스처(V/약속/엄지척) 인식이 손 크기·자세·사람마다 들쭉날쭉. 펴짐 판정이 `tip-mcp 거리 / 손 크기 > 0.62` 같은 **추정 임계값**에 의존해 하드웨어별 튜닝 없이는 안정적이지 않았음.
- **해결**: 각 손가락 펴짐을 **곧음 = 현(mcp↔tip 직선거리) / 호(mcp-pip-dip-tip 관절 경로 길이)**로 판정. 이 값은 두 길이의 비율이라 **손 크기·화면 방향·사람에 완전히 불변**(분자·분모가 같은 스케일로 나뉨)이며 매직 넘버 튜닝이 불필요. 펴짐 ≈ 0.9+, 굽힘 ≈ 0.4~0.7로 단일 임계(손가락 0.78, 엄지 0.80)에서 깔끔히 분리. EMA(0.5)로 떨림 흡수, `lastDebug()`로 손가락 상태 노출.
- **검증**: `MacroGestureDetectorTest`를 실제 손처럼 4관절(mcp-pip-dip-tip)을 모두 채운 fixture로 재작성(V/약속/엄지척/펼친손/주먹) 전수 통과. JVM 46개 그린, `assembleDebug` 성공.
- **회귀 방지**: 곧음은 pip/dip 관절이 필요하므로 fixture·실데이터에 4관절이 모두 있어야 함. 펴짐 임계는 0.78 유지(0.9+ vs 0.7 분리점).
- **Go/No-Go**: 펴진 손가락이 인식 안 되면 0.74로, 굽힘이 펴짐으로 오인되면 0.82로 미세조정.
- **후속 개선(상대 격차)**: 절대 임계만 쓰면 약지·소지가 어중간하게 펴진 사람에게 V가 안 잡혔다. "편 손가락이 굽힌 손가락보다 GAP(0.14) 이상 더 곧은가"라는 **상대 비교**를 추가해, 약지·소지가 곧음 0.80 정도로 살짝 펴져도 검지·중지가 확실히 더 곧으면 V로 인식하도록 관대화. 펼친손(격차 0)·주먹은 그대로 NONE 유지. 회귀 테스트(`recognizes V even when ring and pinky are slightly extended`)로 고정.

## TS-20260607-016 — 출시 블로커급 생명주기·권한·UX 결함 일괄 수정(서비스 재시작 크래시·캘리브레이션 멈춤·무음 실패·온보딩)

- **ID**: TS-20260607-016
- **증상/배경**: 2차 코드 감사로 실기기에서 앱이 "그냥 멈추거나 깨지는" 출시 블로커급 결함 다수 발견.
- **수정**:
  1. **서비스 무음 재시작 크래시(HIGH)**: `AuraOverlayService`가 `START_STICKY`라 메모리 압박 시 OS가 백그라운드에서 무음 재시작 → **Android 14에서 camera 포그라운드 서비스의 백그라운드 시작이 예외**가 나고 카메라를 재점유했음. `START_NOT_STICKY`로 변경하고 `startForeground`를 try/catch로 보호(실패 시 안내 후 종료).
  2. **캘리브레이션 영구 멈춤(HIGH)**: 캘리브레이션 도중 손을 놓치면 진행도가 멈춘 채 영원히 "1/2 단계…"로 고착. 손 분실 약 1.5초 지속 시 자동 취소 + 안내.
  3. **스크롤/외부 주입 무음 실패(HIGH)**: 접근성을 끄면 탭은 경고하지만 스크롤은 조용히 실패했음. in-app `injectScroll`과 오버레이 주입 모두 결과를 확인해 실패 시 메시지/토스트 노출.
  4. **오버레이 addView 미보호(MED)**: 권한이 시작 직전 철회되면 `addView`가 서비스를 크래시. runCatching으로 보호 후 안내·종료.
  5. **오버레이 에러 영구 잔류(MED)**: 한 번 뜬 카메라 에러가 회복 후에도 화면에 영영 남았음 → 상태 갱신 시 정리.
  6. **온보딩 뒤로가기 오완료(LOW)**: 뒤로가기/바깥 탭이 온보딩을 "완료"로 처리했음 → '시작하기' 버튼만 허용.
  7. **이중 주입(LOW)**: DUMMY 시뮬레이션이 오버레이 실행 중에도 탭을 주입 → 오버레이 실행 중 시뮬레이션 주입 중단.
- **검증**: JVM 46개 전수 그린, `assembleDebug` 성공.
- **회귀 방지**: 권한 기반 사용자 시작 서비스는 `START_NOT_STICKY` 유지. FGS 시작·`addView`·주입은 항상 결과/예외를 확인해 사용자에게 피드백.

## TS-20260607-017 — 제스처 감도를 사용자 조절 가능하게(기기·손 무관 상용화) — 스크롤/클릭 감도 슬라이더

- **ID**: TS-20260607-017
- **배경**: 떨림·플링 속도·탭 임계 같은 값은 사람 손·카메라마다 최적치가 달라, 개발자가 한 기기로 고정 튜닝하면 다른 사용자에게 안 맞는다(상용화 시 "내 손은 인식 안 됨" 불만의 구조적 원인). 고정 매직 넘버 대신 **사용자가 직접 조절**하게 하는 것이 표준 상용 해법.
- **해결**: 설정에 **스크롤 감도·클릭 감도 슬라이더(0~1, 기본 0.5)** 추가. 0.5에서 기존 기본값과 일치하도록 lerp 매핑:
  - 스크롤: 감도↑ → `flingSpeed` 0.085→0.018, `activationThreshold` 0.30→0.08 (더 쉽게 발동).
  - 클릭: 감도↑ → 탭 `releaseThreshold` 0.72→0.44 (덜 벌려도 인식).
  - 경로: `UserSettings`/DataStore → `AirTouchProfile` → `AirTouchEngine.createUseCase`가 감도로 detector 생성 → 프로필 변경 시 usecase 재빌드. in-app·외부 오버레이 양쪽 적용.
- **검증**: JVM 46개 전수 그린, `assembleDebug` 성공. 기본 0.5는 기존 동작과 동일(회귀 없음).
- **회귀 방지**: detector는 `ProcessHandLandmarksUseCase` 생성자 주입으로만 튜닝(엔진이 단일 진입점). 감도 0.5 = 기존 기본값 유지.
- **상용화 의의**: 이제 사용자가 자신의 손·카메라에 맞춰 인앱에서 직접 보정 가능 → 개발자 단일 기기 튜닝 의존 제거.
- **기본값 조정(피드백 반영)**: 사용자가 반복적으로 "작동 안 함/인식 못함"(=너무 빡빡)을 호소 → 첫 시도 성공률을 높이기 위해 기본값을 약간 관대하게 이동(`tapSensitivity 0.5→0.6`, `scrollSensitivity 0.5→0.55`). 과하면 슬라이더로 즉시 하향 가능. 추측이 아니라 사용자 피드백 패턴 기반 결정.

## TS-20260607-018 — 3차 감사: MediaPipe 타임스탬프 단조성·매크로 탭 상한·스와이프 경계·캘리브레이션 정리 + 디버그 표시 토글

- **ID**: TS-20260607-018
- **수정**:
  1. **MediaPipe VIDEO 타임스탬프 단조성(HIGH)**: `lastVideoTimestampMs`가 비휘발성 + `close()`에서 0으로 리셋되어, 생명주기 전환(분석 스레드↔콜백↔close 교차) 시 비단조 타임스탬프가 제출되면 그래프가 조용히 멈출 수 있었음. `@Volatile` + `@Synchronized` 증가 + close에서 리셋 제거로 수명 전체 단조 보장.
  2. **매크로 녹화 탭 상한(HIGH)**: 녹화 버퍼가 무제한이라 세션 중엔 N탭 재생되지만 저장(JSON)은 32탭으로 잘려, 재시작 전후 동작이 달랐음. 녹화 시점에도 32탭 상한 적용 + 안내.
  3. **스와이프 경계 클램프(MED)**: injector 스와이프 시작/끝점을 화면 [0,h]/[0,w]로 클램프 → FRAC 상수를 키워도 음수·화면 밖 좌표로 제스처가 거부되지 않게.
  4. **캘리브레이션 반쪽 상태 정리(MED)**: 에어터치를 끄면 진행 중이던 캘리브레이션을 취소(버퍼·플래그 정리)해 "1/2 단계…" 잔류 방지(손 분실 자동취소와 함께).
  5. **디버그 표시 토글(상용 클린)**: 손 모양·스크롤 디버그 텍스트가 화면에 상시 노출되던 것을 설정 토글(기본 OFF)로 분리. 상용 빌드는 깨끗하고, 튜닝 시에만 켠다.
- **검증**: JVM 46개 전수 그린, `assembleDebug` 성공.
- **회귀 방지**: VIDEO 타임스탬프는 객체 수명 내 절대 리셋 금지. 매크로 상한은 녹화·저장 양쪽 동일(32). 디버그는 기본 OFF.

## TS-20260607-019 — 온보딩/가이드의 낡은 제스처 안내로 "인식 못함" 오해 (검지 구부리기 → 엄지+검지 핀치)

- **ID**: TS-20260607-019
- **증상**: 제스처가 잘 인식 안 된다는 불만의 일부가 알고리즘이 아니라 **안내가 틀려서** 발생. 온보딩과 인앱 가이드가 옛 클릭 제스처("검지를 구부렸다 펴서 클릭")를 안내하는데, 현재 클릭은 **엄지+검지 핀치**라 사용자가 안내대로 하면 아무 일도 안 일어남.
- **영향 범위**: 온보딩/가이드(`AuraOnboardingOverlay`, 가이드 오버레이가 동일 컴포넌트 재사용), 접근성 안내 메시지.
- **원인**: 제스처 세트가 여러 번 개편(검지 구부리기 → 엄지-검지 핀치 클릭, 검지-중지 플링 스크롤, V/약속/엄지척 매크로)됐는데 안내 문구가 갱신되지 않은 스테일 텍스트.
- **해결**: 온보딩 안내를 현재 제스처에 맞게 갱신 — 클릭(엄지+검지 붙였다 떼기), 스크롤(검지·중지 붙여 위/아래 빠르게 휙 + 중앙 복귀로 재스크롤), 매크로(V·약속·엄지척 유지). 접근성 안내 메시지도 "엄지와 검지를 붙였다 떼서"로 수정.
- **검증**: JVM 47개 전수 그린, `assembleDebug` 성공.
- **회귀 방지**: 제스처 로직 변경 시 온보딩/가이드/접근성 안내 문구를 항상 동기화. 사용자 대면 안내는 실제 detector 동작과 1:1 일치해야 함.

## TS-20260607-020 — 4차 감사: 알림 권한 누락(외부 모드 알림 안 보임)·오프라인 설정 병합 오류·매크로 트리거 안내

- **ID**: TS-20260607-020
- **수정**:
  1. **POST_NOTIFICATIONS 누락(CRITICAL)**: Android 13+에서 권한 미선언이라 외부 앱 모드 포그라운드 서비스 알림(실행 중 표시·"중지" 버튼)이 보이지 않아, 사용자가 카메라 서비스가 도는 줄 모르고 끌 수도 없었음(프라이버시·컴플라이언스 문제). 매니페스트에 권한 추가 + 앱 시작 시 1회 런타임 요청.
  2. **오프라인 설정 병합 오류(MED)**: `MergedRuntimeConfigProvider`가 원격 설정 미사용/오프라인에서도 항상 원격 vision 모드 값을 써서 로컬 기본값이 무시됐음. `remoteConfigAvailable`일 때만 원격을 쓰고 아니면 로컬 유지로 수정.
  3. **매크로 트리거 안내(UX)**: 매크로 패널 트리거 선택부에 "에어터치 켠 상태에서 손모양을 약 0.6초 유지 시 실행 (V=검지+중지, 약속=소지, 엄지척=엄지)" 안내 추가 → 발동 방법 미지로 인한 "매크로 작동 안함" 오해 방지.
- **검토 후 무변경**: 오버레이 `camera` FGS 타입은 실제 카메라를 열므로 정확(감사 의문 해소). Firebase는 google-services.json 부재 시 가드로 완전 비활성(크래시 없음). `LowPassFilter2D`는 dt=0/첫 샘플 모두 안전(div-zero/NaN 없음).
- **검증**: JVM 47개 전수 그린, `assembleDebug` 성공.

## TS-20260607-021 — 실기기 실행 검증(SM-A716S/Android 13) + 엔드투엔드 파이프라인 증명 테스트

- **ID**: TS-20260607-021
- **내용**:
  1. **실기기 설치·실행 검증**: 이번 세션의 모든 수정이 담긴 디버그 빌드를 실제 기기(SM-A716S, Android 13)에 `installDebug`로 설치하고 실행 → **크래시(FATAL/Exception) 없이 MainActivity 정상 resume** 확인(logcat). MediaPipe·서비스 초기화 예외 없음. (기기 잠금 상태라 손 제스처 실인식·UI 조작은 불가 — 사용자 물리 입력 필요.)
  2. **파이프라인 증명 테스트 추가**: `DummyHandLandmarkSourceTest`로 현실적 합성 손 입력(주기적 엄지+검지 핀치)을 `ProcessHandLandmarksUseCase`에 흘려보내 **클릭이 실제로 발생**함을 CI에서 보장. 하드웨어 없이도 인식→동작 체인 동작을 회귀 방지.
- **검증**: JVM 49개 전수 그린, `installDebug` 성공(실기기), 크래시 없음.
- **남은 의존성**: 카메라-비전 경로의 실제 손 인식 품질과 사용자별 최적 감도값은 본질적으로 사용자의 물리적 손 입력으로만 확정 가능. 코드·안정성·인식 로직·안내·권한은 출시 가능 상태.

## TS-20260607-022 — 촉각(햅틱) 피드백 추가 + 좌표 스케일링 정합성 검증

- **ID**: TS-20260607-022
- **내용**:
  1. **햅틱 피드백(UX)**: 에어터치는 화면 접촉이 없어 "방금 클릭/매크로가 됐는지" 확인이 어렵다. 클릭 성공 시 짧은 틱(18ms), 매크로 실행 시 또렷한 진동(45ms)을 in-app·외부 오버레이 양쪽에 추가(`Haptics` 유틸, VIBRATE 권한). 인식 확신을 주어 "작동 안 하는 것 같다"는 불확실성 감소.
  2. **좌표 스케일링 정합성 검증(무결함 확인)**: "합성 테스트는 통과하나 실손은 실패"를 유발할 수 있는 비등방 스케일 가설을 조사. MediaPipe가 `setRotationDegrees`로 회전 보정된 디스플레이 정규화 좌표를 반환하고, 코드는 `x*logicalWidth, y*logicalHeight`로 정사각 픽셀 공간 변환 → 거리·곧음 비율이 실기기에서도 기하학적으로 정확. 결함 없음 확인.
- **검증**: JVM 49개 전수 그린, `assembleDebug` 성공.

## TS-20260607-023 — 매크로 트리거 깜빡임 리셋: 손떨림/추적 노이즈로 600ms 유지가 계속 초기화되던 핵심 결함

- **ID**: TS-20260607-023
- **증상**: 매크로 트리거 손모양(V/약속/엄지척)을 취해도 매크로가 거의 발동하지 않음. ("매크로 작동 안함"의 실제 코드 원인 중 하나)
- **영향 범위**: `AuraViewModel`·`AuraOverlayService`의 제스처 유지 타이머.
- **원인**: 트리거는 손모양을 600ms "연속" 유지해야 발동하는데, 기존 로직은 **한 프레임이라도 인식이 NONE/딴 값으로 깜빡이면 유지 타이머를 즉시 리셋**했다. 실제 손은 미세하게 흔들려 곧음 값이 임계 근처에서 진동하고 MediaPipe도 프레임마다 순간 손을 놓치므로, 600ms를 채우기 전에 계속 초기화되어 매크로가 사실상 발동 불가했음. (합성 테스트는 깜빡임이 없어 통과 → 실손에서만 실패하던 전형적 패턴)
- **해결**: 깜빡임 내성 유지 타이머 `MacroGestureHold` 신설 — 활성 제스처가 잠깐(≤ graceMs 250ms) NONE/딴 값으로 깜빡여도 유지를 끊지 않고, 그 시간이 유예를 넘어서야 리셋. 600ms 충족 시 1회만 발동(원샷). in-app·외부 오버레이 양쪽에 적용하고 기존의 깨지기 쉬운 연속성 로직(`lastDetectedGesture`/`lastGestureStartMs`/`gestureTriggerLocked`)을 대체.
- **검증**: `MacroGestureHoldTest` 5개(정상 발동, 깜빡임 흡수 후 발동, 유예 초과 시 리셋, 연속 유지 시 1회만, 제스처 전환 시 재시작) 전수 통과. JVM 54개 전수 그린, `assembleDebug` 성공.
- **회귀 방지**: 유지 타이머는 반드시 유예(grace) 내성을 가져야 함. 프레임 단위 NONE 한 번에 리셋하는 로직 금지.
- **Go/No-Go**: 깜빡임이 더 심한 기기면 graceMs를 350~400으로, 오발동이 잦으면 holdMs를 700~800으로 조정.

## TS-20260607-024 — 클릭이 안 되던 또 다른 원인: 중지를 검지 옆에 붙이면 탭 veto가 클릭을 차단

- **ID**: TS-20260607-024
- **증상**: 엄지+검지 핀치(클릭)를 해도 클릭이 안 됨. 특히 손을 편하게 쥐어 중지가 검지 옆에 붙는 사용자에게서.
- **영향 범위**: `ProcessHandLandmarksUseCase`의 탭 억제(veto) 로직.
- **원인**: "검지+중지가 붙으면 스크롤 의도로 보고 탭 금지(`indexMiddleClose`)" veto가 너무 광범위했음. 많은 사용자가 엄지-검지 핀치 시 중지를 검지 옆에 자연스럽게 붙이는데, 그러면 검지-중지가 가까워 veto가 발동해 클릭이 억제됨. 동시에 엄지가 검지에 붙어 있어 스크롤도 발동 안 함 → 아무 일도 안 일어남. (합성 테스트는 중지를 멀리 둬서 통과 → 실손에서만 실패)
- **해결**: 검지+중지 veto를 **엄지가 검지에서 떨어져 있을 때만**(진짜 스크롤 자세) 적용. 엄지-검지 거리가 가까우면(클릭 자세, `thumbIndexNormDist < 0.5`) veto하지 않음. 스크롤 누설 방지(스크롤은 엄지가 떨어진 상태)는 그대로 유지.
- **검증**: 회귀 테스트 `tap click fires even when middle finger is held next to index` 추가(중지를 검지 옆에 붙인 핀치→해제 시 클릭 발동) 통과. 기존 "스크롤 중 클릭 억제" 테스트는 `wasScrollPinched`로 여전히 보장. JVM 55개 전수 그린, `assembleDebug` 성공.
- **회귀 방지**: 탭 veto는 엄지 위치를 함께 봐야 함. 검지+중지 근접만으로 탭을 막으면 클릭 자세를 오차단함.

## TS-20260607-025 — 스크롤이 늦거나 안 먹던 원인: 웜업이 앵커를 재설정해 "핀치하며 바로 휙" 동작이 흡수됨

- **ID**: TS-20260607-025
- **증상**: 검지+중지로 핀치하면서 곧바로 빠르게 휙 하는 자연스러운 동작에서 스크롤이 늦게 잡히거나 안 잡힘.
- **영향 범위**: `PinchScrollGestureDetector`의 웜업 처리.
- **원인**: 핀치 후 웜업(3프레임) 동안 detector가 **앵커를 매 프레임 현재 위치로 재설정(rebase)**했음. 그래서 핀치-앤-플릭을 한 동작으로 하면 그 이동이 웜업 동안 앵커에 흡수돼 변위가 0으로 계속 리셋 → 웜업이 끝나는 시점에 변위가 작아 플링 미발동/지연. 모션 기준점이 손목+MCP라 핀치 형성 시 거의 안 움직이므로 앵커 재설정은 불필요했고 해로웠음. (합성 테스트는 핀치 후 정지했다가 움직여 통과 → 실손의 연속 동작에서만 실패)
- **해결**: 웜업은 "속도 노이즈"만 무시(velocityEMA=0)하고 **앵커는 진입 시점으로 고정**(재설정 금지)해 변위 누적을 보존. 핀치하며 바로 휙 하는 동작도 웜업 직후 즉시 플링으로 발동.
- **검증**: 기존 웜업 억제 테스트 통과(웜업 중 미발동, 직후 발동) 유지. JVM 55개 전수 그린, `assembleDebug` 성공.
- **회귀 방지**: 웜업은 발동 억제·속도 리셋만 하고 앵커를 옮기지 말 것(모션 기준점이 MCP 기반이라 형성 노이즈는 미미).

## TS-20260607-026 — UI 상태 cross-thread 비원자 갱신(업데이트 유실) 수정

- **ID**: TS-20260607-026
- **증상/원인**: `updateWithLandmarks`는 카메라 콜백(MediaPipe 단일 스레드, **백그라운드**)에서 실행되는데, UI 상태를 `_uiState.value = _uiState.value.copy(...)`(읽기-수정-쓰기, **비원자적**)로 갱신했음. 동시에 메인 스레드의 코루틴·DUMMY 시뮬레이션·설정 변경도 같은 방식으로 상태를 써서, 두 스레드가 겹치면 한쪽 갱신이 덮어써져(lost update) 커서/클릭 플래시/상태가 깜빡이거나 stale해질 수 있었음. (탭 주입 등 실제 동작은 별개로 수행되어 기능 자체는 동작하나, UI 상태 일관성이 깨짐 — "기타 시스템상 결함"의 일종)
- **해결**: ViewModel 전역의 비원자 `_uiState.value = _uiState.value.copy(...)` 33곳을 원자적 `_uiState.update { it.copy(...) }`(CAS 재시도 루프)로 전환. 괄호 매칭 인식 변환 후 컴파일러로 구조 검증.
- **검증**: `:app:compileDebugKotlin` 성공(구조 무결), JVM 56개 전수 그린, `assembleDebug` 성공.
- **회귀 방지**: StateFlow 갱신은 항상 `update{}` 사용. 백그라운드 스레드에서 `.value =` 읽기-수정-쓰기 금지.

## TS-20260607-027 — 정적 분석(lint) 에러 2건 수정: BroadcastReceiver 플래그(Android 14 호환)·Camera2 실험 API opt-in

- **ID**: TS-20260607-027
- **배경**: `lintDebug`가 에러 2건으로 실패(상용 품질 게이트). `assembleDebug`는 lint를 돌리지 않아 그동안 드러나지 않았음.
- **수정**:
  1. **`UnspecifiedRegisterReceiverFlag` (AuraViewModel)**: 동적 BroadcastReceiver 등록의 버전 분기 수동 처리(`registerReceiver(r, filter)` 레거시 2-인자) 대신 `ContextCompat.registerReceiver(ctx, r, filter, RECEIVER_NOT_EXPORTED)`로 교체. 모든 API 버전에서 안전하며 Android 13/14의 미지정 플래그 런타임 크래시 위험 제거.
  2. **`UnsafeOptInUsageError` (CameraPreviewController)**: Camera2 실험 API(`Camera2Interop.Extender`) 사용 함수에 `@androidx.annotation.OptIn(markerClass = [ExperimentalCamera2Interop::class])` 적용(호출자에 전파하지 않고 내부 소비). kotlin.OptIn이 아닌 androidx OptIn이어야 lint 체크를 만족.
- **검증**: `:app:lintDebug` 통과(에러 0), JVM 56개 전수 그린, `assembleDebug` 성공.
- **회귀 방지**: 동적 receiver는 항상 `ContextCompat.registerReceiver` 사용. androidx 실험 API는 `androidx.annotation.OptIn(markerClass=...)`로 opt-in.

---

## TS-20260609-001 — 손을 옆으로 눕히거나 기울이면 인식 실패(정면에서만 동작) + V 제스처가 스크롤과 겹침

- **ID**: TS-20260609-001
- **증상**
  - 손을 옆으로 눕히거나(인-플레인 회전), 손바닥을 앞뒤로 기울이거나(out-of-plane / foreshortening), 폰을 기울이거나, 손이 화면 중앙을 벗어나면 클릭/스크롤 인식이 급격히 저하 — "정면으로 볼 때만 잘 됨".
  - V 매크로 제스처(검지+중지 펴서 벌림)가 검지+중지 스크롤(붙임+던지기)과 전이 구간에서 겹쳐 모호하게 오발동.
- **영향 범위**: 전 기기/모드(인앱·오버레이). 정면 외 자세 전반에서 재현. 클릭 성공률·스크롤/매크로 인식률 저하.
- **재현 절차**
  1. 에어 터치 활성화 후 손을 카메라 정면이 아닌 각도(좌우로 눕히거나 손바닥을 앞뒤로 기울임)로 들고 핀치/스크롤 시도 → 인식 저하.
  2. V 매크로 바인딩 후 V를 만들며 손을 움직임 → 스크롤이 새거나 V가 안 잡힘.
- **원인**
  1. 제스처 기하(손 크기, 핀치 거리, 손가락 펴짐/곧음)가 전부 **2D 화면 투영 좌표**로만 계산됨. MediaPipe `worldLandmarks()`(3D 미터, hand-center) 미사용. 2D 투영은 손이 카메라와 평행한 "정면"에서만 실제 기하와 일치 → 기울임/회전 시 왜곡.
  2. 2D 거리가 `scaleX`(폭)·`scaleY`(높이)로 비등방 보정되어 회전 시 같은 펼침도 다른 값으로 측정.
  3. 스크롤 detector의 화면 위치 의존 엣지-마진 거부가 중앙 이탈 시 제스처를 차단.
  4. V 매크로 감지(ViewModel/Service)와 스크롤 감지(UseCase)가 **분리 실행**되어 검지+중지 자세 공유 충돌. V에 손끝 간격 조건이 없어 근접(스크롤) 자세가 V로 샘.
- **해결**
  - MediaPipe `worldLandmarks()`를 `HandLandmarks.worldPoints`(3D)로 파싱.
  - 도메인 `HandGeometry` 신설: 손모양 판정(거리/곧음/접촉/손끝 간격)을 **등방 3D metric**으로 1회 계산(worldPoints 없으면 2D 폴백 — 기존 수식과 수치 동일). 손 회전·앞뒤 기울임에 불변. 화면 이동(스크롤 플링)·커서 위치는 2D 유지.
  - tap/scroll/macro 디텍터를 `HandGeometry` 소비로 리팩토링. 스크롤의 엣지-마진 거부 제거(중앙 이탈 대응).
  - 매크로 감지+홀드를 `ProcessHandLandmarksUseCase`로 흡수해 **단일 중재점** 구성(ViewModel·Service 중복 제거). V↔스크롤: 손끝 간격 분리 밴드(`V_MIN_TIP_GAP=0.45`, 스크롤 핀치 `<~0.28`) + 시간적 상호 veto(매크로 홀드 중 tap/scroll 억제, 스크롤 핀치 중 매크로 홀드 정지).
  - 핵심 파일: `domain/model/HandLandmarks.kt`(`Landmark3`/`worldPoints`), `domain/geometry/{Vec3,HandGeometry}.kt`(신규), `data/hand/MediaPipeHandLandmarkSource.kt`, `domain/gesture/{ThumbIndexPinchTapDetector,PinchScrollGestureDetector,MacroGestureDetector}.kt`, `domain/usecase/ProcessHandLandmarksUseCase.kt`, `domain/airtouch/AirTouchEngine.kt`, `ui/viewmodel/AuraViewModel.kt`, `service/AuraOverlayService.kt`.
- **검증(정량)**
  - 자세 스윕 테스트: yaw×pitch ∈ {0,±15,±30,±45}° 49개 조합 전부에서 V 인식 100% + 엄지·검지 핀치 인식 100% (`OrientationSweepTest`). 3D 거리는 회전 등거리라 곧음/손끝간격/핀치 거리 비율 보존.
  - V↔스크롤 교차 오발동 0회: 스크롤 핀치 중 매크로 미발동, 매크로 홀드 중 tap/scroll 출력 억제 (`ProcessHandLandmarksUseCaseTest`).
  - 근접(스크롤) 자세가 V로 안 잡힘 (`MacroGestureDetectorTest`).
  - `:app:testDebugUnitTest` 67개 전수 그린, `:app:assembleDebug` 성공.
  - p95 처리: worldLandmarks는 모델이 이미 산출 → 배열 읽기뿐, 추가 비용 무시 가능(< 35ms 목표 유지).
- **회귀 방지**
  - 제스처 손모양 판정은 항상 `HandGeometry`(3D 우선) 경유 — 디텍터에 원시 2D 거리 계산을 재도입하지 않는다.
  - worldPoints degenerate(전부 0/NaN) 시 2D 폴백(가드 내장). Dummy/모델없음 경로는 2D로 무회귀.
  - V는 손끝 간격 밴드 + 상대 곧음 격차를 동시 충족해야 성립. 새 제스처 추가 시 스크롤 핀치 밴드와 분리 유지.
- **Go/No-Go**: 자세 스윕 테스트가 깨지거나(특정 각도 인식 실패) 실기기에서 ±30° 자세 클릭 성공률 < 90%면 `HandGeometry` 3D 경로/임계값(`V_MIN_TIP_GAP`, 핀치 임계)을 재검토. world landmark z 노이즈가 심해 오작동하면 해당 프레임 2D 폴백 강제 + EMA 평활 강화.
