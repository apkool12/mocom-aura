# Aura docs artifacts

Markdown SSOT(`docs/*.md`)를 보완하는 **읽기·탐색용 HTML**입니다. Git diff 노이즈를 줄이기 위해 로그·스펙 본문은 MD에 두고, 여기는 시각화·인터랙션만 둡니다.

## 메인 진입점

| 파일 | 용도 |
|------|------|
| **[index.html](index.html)** | **통합 허브** — Chart.js 대시보드 + Material 탭으로 파이프라인·트러블슈팅 iframe |
| [project-overview.html](project-overview.html) | Aura 프로젝트 구조 한 장 요약 — Clean Architecture + MVVM + AirTouch core |
| [airtouch-pipeline.html](airtouch-pipeline.html) | AirTouch E2E 흐름, FSM, 성능 보호, 제스처 튜닝 (Material + Chart.js) |
| [troubleshooting-blog.html](troubleshooting-blog.html) | `TROUBLESHOOTING.md` 블로그 뷰 (탭·아코디언·차트, MD에서 생성) |

**열기 (macOS):**

```bash
open docs/artifacts/index.html
open docs/artifacts/project-overview.html
```

## 빌드

| 명령 | 결과 |
|------|------|
| `scripts/build-docs-artifacts.sh` | `troubleshooting-blog.html` + `hub-meta.json` + `index.html` |
| `scripts/sync-troubleshooting-blog.sh` | 트러블슈팅 HTML만 (pre-commit과 동일 스크립트) |

## 트러블슈팅 블로그 — 자동 동기화

| 방법 | 언제 |
|------|------|
| **Cursor 훅** | 에이전트/탭이 `docs/TROUBLESHOOTING.md`를 저장할 때 (`.cursor/hooks.json`) |
| **Git pre-commit** | 해당 MD를 커밋할 때 HTML 재생성 + `git add` (1회: `scripts/install-githooks.sh`) |
| **수동** | `scripts/sync-troubleshooting-blog.sh` 또는 `scripts/build-docs-artifacts.sh` |

SSOT는 항상 `docs/TROUBLESHOOTING.md`. HTML은 읽기용 뷰이며 커밋에 포함해 두면 팀/CI에서도 최신을 유지한다.

## 트러블슈팅 탭 카테고리

| 탭 | 분류 기준 |
|----|-----------|
| 전체 | 모든 항목 |
| 최적화 (AURA-OPT) | ID `AURA-OPT-*` |
| 빌드·CI | gradle, build, compile, test, AGP 등 키워드 |
| 카메라·MediaPipe | camera, mediapipe, pip, roi, 프레임 등 |
| 제스처·터치 | pinch, scroll, tap, overlay, 커서 등 |
| 기타 | 위에 해당 없음 |

## 스택 (CDN, npm 빌드 없음)

- [Materialize 1.0.0](https://materializecss.com/) — 탭, 아코디언, 카드
- [Chart.js 4.4](https://www.chartjs.org/) — 카테고리·성능·주기 차트
- Roboto + Material Icons (Google Fonts)
