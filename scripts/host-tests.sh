#!/usr/bin/env bash
# Runs every Python host test (host-tests/*_test.py) side by side. A new test needs no extra line anywhere.
# Usage: scripts/host-tests.sh [how many at once]    PYTHON=... chooses the interpreter.
set -uo pipefail
cd "$(dirname "$0")/.."
export PY="${PYTHON:-python3.11}" LC_ALL=C.UTF-8 PYTHONDONTWRITEBYTECODE=1
LOGS="$(mktemp -d)"; export LOGS
one() {
  local name start; name="$(basename "$1" .py)"; start="$(date +%s)"
  if timeout 900 "$PY" "$1" > "$LOGS/$name.log" 2>&1; then
    echo "$(( $(date +%s) - start )) $name" >> "$LOGS/passed"
  else
    echo "$name" >> "$LOGS/failed"
    echo "FAIL $1"; tail -n 25 "$LOGS/$name.log"
  fi
}
export -f one
touch "$LOGS/passed" "$LOGS/failed"
ls host-tests/*_test.py | xargs -P "${1:-$(nproc)}" -I{} bash -c 'one {}'
all="$(ls host-tests/*_test.py | wc -l)"; good="$(wc -l < "$LOGS/passed")"
echo "$good of $all host tests passed; slowest: $(sort -rn "$LOGS/passed" | head -n 5 | sed 's/ / s /' | paste -sd, -)"
bad="$(wc -l < "$LOGS/failed")"
rm -rf -- "$LOGS"
test "$good" -eq "$all" && test "$bad" -eq 0
