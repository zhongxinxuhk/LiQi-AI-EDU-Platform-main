#!/usr/bin/env bash
# FORGE AI LAB 砺器 · 一键平滑停止全栈（Docker Compose 集群 + 宿主机基座控制面）
# 用法：
#   bash scripts/stack-down.sh            # 停止容器与基座进程（保留持久化数据卷）
#   bash scripts/stack-down.sh --clean    # 停止并清理测试数据卷

set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ENV_FILE="${ROOT_DIR}/deploy/.env"
RUN_DIR="${ROOT_DIR}/.run"
CLEAN=false

for arg in "$@"; do
  case "$arg" in
    --clean) CLEAN=true ;;
    *) echo "未知参数: $arg" >&2; exit 1 ;;
  esac
done

COMPOSE_FILES=(-f "${ROOT_DIR}/deploy/docker-compose.host-console.yml")
if [[ "$(uname -s)" == "Darwin" ]]; then
  COMPOSE_FILES+=(-f "${ROOT_DIR}/deploy/docker-compose.local-test.yml")
fi

echo "==> 停止 Docker Compose 容器集群..."
if [[ "$CLEAN" == "true" ]]; then
  docker compose --env-file "${ENV_FILE}" "${COMPOSE_FILES[@]}" down -v --remove-orphans || true
else
  docker compose --env-file "${ENV_FILE}" "${COMPOSE_FILES[@]}" down --remove-orphans || true
fi

echo "==> 停止宿主机基座控制进程 (console-api / console-web)..."
for name in console-api console-web; do
  pid_file="${RUN_DIR}/${name}.pid"
  if [[ -f "$pid_file" ]]; then
    pid="$(cat "$pid_file" 2>/dev/null || true)"
    if [[ -n "$pid" ]] && kill -0 "$pid" 2>/dev/null; then
      kill "$pid" 2>/dev/null || true
      echo "  -> 已停止 ${name} (PID ${pid})"
    fi
    rm -f "$pid_file"
  fi
done

echo "全栈服务已全部停止。"
