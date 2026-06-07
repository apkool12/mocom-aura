#!/usr/bin/env bash
# Cursor afterFileEdit: regenerate blog HTML when TROUBLESHOOTING.md is edited.
set -euo pipefail
input="$(cat)"
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"

if ! echo "$input" | grep -qE 'docs/TROUBLESHOOTING\.md'; then
  exit 0
fi

"$ROOT/scripts/sync-troubleshooting-blog.sh" >&2
exit 0
