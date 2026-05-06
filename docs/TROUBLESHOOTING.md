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