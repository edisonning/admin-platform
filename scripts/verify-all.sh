#!/usr/bin/env bash
set -Eeuo pipefail
cd "$(dirname "$0")/.."
stage=preflight
trap 'echo "verify-all failed: $stage (line $LINENO)" >&2' ERR
if [[ $# -gt 1 || ( $# -eq 1 && "$1" != --local ) ]]; then
  echo 'Usage: bash scripts/verify-all.sh [--local]' >&2
  exit 2
fi
for tool in java javac python3 node npm; do
  command -v "$tool" >/dev/null || { echo "Missing $tool" >&2; exit 1; }
done
javac -version | grep -E '^javac 21([. ]|$)'
java -version 2>&1 | grep -E 'version "21[."]'
node -e 'const [major,minor] = process.versions.node.split(".").map(Number); if (major !== 24 || minor < 24) throw Error("Need Node 24.24+")'
node -e 'const [major,minor,patch] = process.argv[1].split(".").map(Number); if (major !== 11 || minor < 21 || (minor === 21 && patch < 3)) throw Error("Need npm 11.21.3+")' "$(npm --version)"
python3 -c 'import sys; sys.exit(0 if sys.version_info >= (3,9) else "Need Python 3.9+")'
if [[ $# -eq 0 ]]; then
  docker info >/dev/null
fi

# A CI cancel may reach only this shell. Wait for the owner to finish cleanup.
isolated() {
  python3 -B scripts/isolated.py "$@" &
  local owner=$!
  trap 'kill -TERM "$owner" 2>/dev/null || :; wait "$owner" || :; exit 130' INT TERM HUP
  wait "$owner"
  trap - INT TERM HUP
}

stage='verification runner tests'
echo "==> $stage"
python3 -B scripts/test_verification.py
python3 -B scripts/test_auto_merge.py

stage='backend: ./mvnw clean verify'
echo "==> $stage"
isolated backend "$@"
cmp contracts/openapi.json backend/boot/target/contract/openapi.json

for task in ci verify test:checks test:unit build; do
  stage="frontend: $task"
  echo "==> $stage"
  if [[ "$task" == test:unit ]]; then isolated unit; else isolated "$task"; fi
done
stage='Playwright Chromium'
echo "==> $stage"
isolated chromium
stage='isolated E2E: npm run test:e2e'
echo "==> $stage"
isolated e2e "$@"
echo 'verify-all passed'
