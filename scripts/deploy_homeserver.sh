#!/usr/bin/env bash
# Deploy the daemon from this repo to the home server stack (/opt/epson-guardian).
# Syncs code only (never data/, .env or config.yaml), rebuilds and health-checks.
set -euo pipefail

REPO_DIR="$(cd "$(dirname "$0")/.." && pwd)"
TARGET="${TARGET:-/opt/epson-guardian}"
PORT="${PORT:-8086}"
BACKUP_DIR="$TARGET/.deploy-backups/$(date +%Y%m%d-%H%M%S)"

cd "$REPO_DIR"
PYTHONPATH=. "${PYTHON:-.venv/bin/python}" -m pytest tests -q

mkdir -p "$BACKUP_DIR"
cp -a "$TARGET/src" "$TARGET/requirements.txt" "$TARGET/Dockerfile" "$BACKUP_DIR/"

rsync -a --delete --exclude '__pycache__' --exclude '*.bak*' "$REPO_DIR/src/" "$TARGET/src/"
cp "$REPO_DIR/requirements.txt" "$REPO_DIR/Dockerfile" "$TARGET/"

cd "$TARGET"
docker compose config -q
docker compose up -d --build

for _ in $(seq 1 20); do
  if curl -fsS "http://127.0.0.1:$PORT/health" >/dev/null 2>&1; then
    echo "Deploy OK: $(curl -fsS "http://127.0.0.1:$PORT/health")"
    echo "Backup: $BACKUP_DIR"
    exit 0
  fi
  sleep 2
done
echo "Health check failed; restore with: rsync -a --delete $BACKUP_DIR/src/ $TARGET/src/ && docker compose up -d --build" >&2
exit 1
