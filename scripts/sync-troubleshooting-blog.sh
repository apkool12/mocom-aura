#!/usr/bin/env bash
# Regenerate docs/artifacts/troubleshooting-blog.html from docs/TROUBLESHOOTING.md
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
exec python3 "$ROOT/docs/artifacts/build_troubleshooting_blog.py"
