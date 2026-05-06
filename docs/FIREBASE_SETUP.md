# Firebase Setup (Aura)

현재 코드베이스는 Firebase sink가 없어도 앱이 죽지 않도록 안전 fallback이 들어가 있습니다.  
실제 업링크를 활성화하려면 아래를 적용하세요.

## 1) Firebase 프로젝트 연결
- Firebase Console에서 Android 앱(`com.eunsik.aura`) 등록
- `google-services.json` 다운로드 후 `app/google-services.json` 배치

## 2) Gradle plugin 적용 (권장)
- 루트 `build.gradle.kts`에 Google Services plugin classpath 추가
- 앱 `build.gradle.kts`에 `com.google.gms.google-services` plugin 적용

## 3) 동작 확인
- 앱 실행 후 `air_touch_toggle`, `session_summary` 이벤트 발생
- Firebase Analytics DebugView에서 이벤트 수신 확인
- Crashlytics Logs에서 `AuraTelemetry` 로그 확인
- 설정 화면에서 `remoteConfigAvailable=true` 확인 (false면 키/초기화 점검)
- Remote Config 키:
  - `default_vision_input_mode` (`FAST`/`BALANCED`/`QUALITY`)
  - `enable_experimental_vision_path` (`true`/`false`)

## 4) 운영 권장
- 릴리즈 전, 개인정보/데이터 수집 고지 문구와 Data Safety 일치 여부 검토
- 이벤트 키 이름 고정 후 버저닝 관리(`event_v1_*`)
