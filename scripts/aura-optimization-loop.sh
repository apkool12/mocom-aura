#!/usr/bin/env bash
# Aura 1-minute optimization tick loop.
#
# Run in a **dedicated Cursor terminal tab** (foreground — do NOT append &):
#   ./scripts/aura-optimization-loop.sh
#
# 틱(stdout) ≠ 에이전트 실행. echo는 "알람"만 찍음 — Cursor가 자동 코딩하지 않음.
#
# 사이클을 돌리려면 (택1):
#   - Multitask Mode ON → 터미널 모니터링 + 틱 알림 클릭
#   - 이 채팅에 "계속" / "다음 사이클"
#
# .cursor/aura-loop-tick 파일 touch + hooks 는 에이전트 wake 불가 (afterFileEdit 등만 존재).
# pgrep PID만 있고 terminals/*.txt에 PID 없으면 고아 프로세스 — kill 후 전용 탭에서 재실행.

set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

INTERVAL="${AURA_LOOP_INTERVAL_SEC:-60}"

echo "Aura optimization loop: every ${INTERVAL}s — Ctrl+C to stop" >&2
echo "Marker: AGENT_LOOP_TICK_aura_opt (Multitask ON recommended)" >&2

while true; do
  sleep "$INTERVAL"
  echo 'AGENT_LOOP_TICK_aura_opt {"prompt":"발열↓ 매끄러움↑ 정확도↑. OPTIMIZATION_LOOP 다음 사이클 실행. compileDebugKotlin+tests. 최소 diff."}'
done
