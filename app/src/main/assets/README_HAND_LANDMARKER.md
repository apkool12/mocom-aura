Place the MediaPipe model file here with exact name:

- `hand_landmarker.task`

**자동 다운로드:** `./gradlew` 빌드 시 `preBuild` 단계에서 파일이 없으면 Google 스토리지에서 내려받습니다 (`app/build.gradle.kts`의 `downloadHandLandmarkerModel`).

**수동:** [MediaPipe hand landmarker](https://ai.google.dev/edge/mediapipe/solutions/vision/hand_landmarker) 공식 가이드의 모델 링크로 받아 `app/src/main/assets/`에 두면 됩니다.

모델이 없으면 카메라 모드에서 내부 밝기 기반 데모 신호로 동작합니다.
