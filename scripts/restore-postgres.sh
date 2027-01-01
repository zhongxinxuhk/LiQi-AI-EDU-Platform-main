#!/usr/bin/env bash
# FORGE AI LAB 砺器 · PostgreSQL 生产容灾恢复脚本（带 SHA256 完整性校验与防误操作确认）
# 用法：
#   ./scripts/restore-postgres.sh backups/lqedu-pg-lqedu-20270101-020000.sql.gz --yes
#   PG_MODE=host PGHOST=127.0.0.1 PGPORT=5432 PGUSER=lqedu PGDATABASE=lqedu ./scripts/restore-postgres.sh <file.sql.gz> --yes

set -euo pipefail

if [[ $# -lt 1 ]]; then
  echo "Usage: $0 <backup.sql.gz> [--yes]" >&2
  exit 2
fi

BACKUP_FILE="$1"
CONFIRM="${2:-}"
PG_MODE="${PG_MODE:-docker}"
PG_CONTAINER="${PG_CONTAINER:-lqedu-postgres}"
PG_USER="${LQEDU_PG_USER:-${PGUSER:-lqedu}}"
PG_DB="${LQEDU_PG_DB:-${PGDATABASE:-lqedu}}"

if [[ ! -f "${BACKUP_FILE}" ]]; then
  echo "[restore] ERROR: Backup file not found: ${BACKUP_FILE}" >&2
  exit 1
fi

if [[ -f "${BACKUP_FILE}.sha256" ]]; then
  echo "[restore] Verifying SHA256 checksum..."
  if command -v sha256sum >/dev/null 2>&1; then
    sha256sum -c "${BACKUP_FILE}.sha256"
  else
    shasum -a 256 -c "${BACKUP_FILE}.sha256"
  fi
else
  echo "[restore] WARN: Sidecar ${BACKUP_FILE}.sha256 not found; skipping checksum verification."
fi

if [[ "${CONFIRM}" != "--yes" ]]; then
  echo "[restore] Dry-run check passed. Re-run with '--yes' to restore into ${PG_MODE}:${PG_DB}."
  exit 0
fi

echo "[restore] Restoring ${BACKUP_FILE} -> ${PG_MODE}:${PG_DB}..."
if [[ "${PG_MODE}" == "docker" ]]; then
  gunzip -c "${BACKUP_FILE}" | docker exec -i "${PG_CONTAINER}" psql -v ON_ERROR_STOP=1 -U "${PG_USER}" -d "${PG_DB}"
else
  gunzip -c "${BACKUP_FILE}" | psql -v ON_ERROR_STOP=1 -U "${PG_USER}" -d "${PG_DB}"
fi

echo "[restore] DONE: Database ${PG_DB} restored successfully."
