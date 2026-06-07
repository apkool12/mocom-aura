#!/usr/bin/env bash
# One-time setup: use repo .githooks for pre-commit blog sync.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

chmod +x "$ROOT/.githooks/pre-commit"
chmod +x "$ROOT/scripts/sync-troubleshooting-blog.sh"
chmod +x "$ROOT/.cursor/hooks/sync-troubleshooting-blog.sh" 2>/dev/null || true

git config core.hooksPath .githooks
echo "OK: core.hooksPath=.githooks (pre-commit will sync troubleshooting-blog.html)"
