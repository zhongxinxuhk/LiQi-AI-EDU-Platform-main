#!/usr/bin/env bash
# FORGE AI LAB 砺器 · PostgreSQL 生产自动化备份脚本（含 gzip 压缩、SHA256 校验与滚动留存）
# 用法：
#   ./scripts/backup-postgres.sh                      # 默认通过 lqedu-postgres 容器导出至 ./backups/
#   BACKUP_DIR=/data/backups RETENTION_DAYS=30 ./scripts/backup-postgres.sh
#   PG_MODE=host PGHOST=127.0.0.1 PGPORT=5432 PGUSER=lqedu PGDATABASE=lqedu ./scripts/backup-postgres.sh

set -euo pipefail

BACKUP_DIR="${BACKUP_DIR:-./backups}"
RETENTION_DAYS="${RETENTION_DAYS:-14}"
PG_MODE="${PG_MODE:-docker}"
PG_CONTAINER="${PG_CONTAINER:-lqedu-postgres}"
PG_USER="${LQEDU_PG_USER:-${PGUSER:-lqedu}}"
PG_DB="${LQEDU_PG_DB:-${PGDATABASE:-lqedu}}"

mkdir -p "${BACKUP_DIR}"
STAMP="$(date +%Y%m%d-%H%M%S)"
OUT_FILE="${BACKUP_DIR}/lqedu-pg-${PG_DB}-${STAMP}.sql.gz"

echo "[backup] Starting PostgreSQL backup (${PG_MODE}) -> ${OUT_FILE}"
if [[ "${PG_MODE}" == "docker" ]]; then
  docker exec "${PG_CONTAINER}" pg_dump -U "${PG_USER}" -d "${PG_DB}" --no-owner --no-acl | gzip -9 > "${OUT_FILE}"
else
  pg_dump -U "${PG_USER}" -d "${PG_DB}" --no-owner --no-acl | gzip -9 > "${OUT_FILE}"
fi

if command -v sha256sum >/dev/null 2>&1; then
  sha256sum "${OUT_FILE}" > "${OUT_FILE}.sha256"
else
  shasum -a 256 "${OUT_FILE}" > "${OUT_FILE}.sha256"
fi

echo "[backup] Rotating backups older than ${RETENTION_DAYS} days in ${BACKUP_DIR}"
find "${BACKUP_DIR}" -maxdepth 1 -type f \( -name "lqedu-pg-*.sql.gz" -o -name "lqedu-pg-*.sql.gz.sha256" \) -mtime "+${RETENTION_DAYS}" -delete

SIZE="$(du -h "${OUT_FILE}" | awk '{print $1}')"
echo "[backup] DONE: ${OUT_FILE} (${SIZE})"
