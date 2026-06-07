#!/usr/bin/env bash
# Regenerate all docs/artifacts HTML views (troubleshooting blog + hub).
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

echo "[aura] Building troubleshooting-blog.html from TROUBLESHOOTING.md"
python3 "$ROOT/docs/artifacts/build_troubleshooting_blog.py"

echo "[aura] Building index.html hub"
python3 "$ROOT/docs/artifacts/build_docs_hub.py"

echo "[aura] Done. Open: docs/artifacts/index.html"
