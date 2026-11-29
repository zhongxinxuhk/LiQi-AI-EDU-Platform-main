#!/usr/bin/env sh
# 将旧版 ./data/postgres bind mount 无损迁移至 Docker 命名卷。
# 适用于 Linux、macOS，以及 WSL/Git Bash 中的 Docker Desktop。
set -eu

SCRIPT_DIR=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
DOCKER_DIR=$(CDPATH= cd -- "$SCRIPT_DIR/.." && pwd)
COMPOSE_FILE="$DOCKER_DIR/docker-compose.yml"
LEGACY_DATA_DIR="$DOCKER_DIR/data/postgres"
VOLUME_NAME=lqedu_postgres_data

compose() {
  docker compose -f "$COMPOSE_FILE" "$@"
}

volume_is_empty() {
  docker run --rm -v "$VOLUME_NAME:/target" alpine:3.20 \
    sh -ec '[ -z "$(find /target -mindepth 1 -maxdepth 1 -print -quit)" ]'
}

if [ ! -d "$LEGACY_DATA_DIR" ] || [ -z "$(find "$LEGACY_DATA_DIR" -mindepth 1 -maxdepth 1 -print -quit)" ]; then
  echo "未检测到旧数据目录：$LEGACY_DATA_DIR"
  echo "无需迁移。直接执行：docker compose -f $COMPOSE_FILE up -d postgres"
  exit 0
fi

if docker volume inspect "$VOLUME_NAME" >/dev/null 2>&1 && ! volume_is_empty; then
  echo "命名卷 $VOLUME_NAME 已包含数据，已取消以防覆盖。"
  echo "如需重新迁移，请先确认备份后手动删除该命名卷。"
  exit 1
fi

echo "停止 PostgreSQL，开始迁移数据到 Docker 命名卷..."
compose stop postgres
compose rm -sf postgres
if docker volume inspect "$VOLUME_NAME" >/dev/null 2>&1; then
  # 空卷可能来自一次失败的迁移；删除后让 Compose 以正确标签重新创建。
  docker volume rm "$VOLUME_NAME" >/dev/null
fi

# 先创建容器以让 Compose 创建并标记命名卷，再复制已停止的完整 PGDATA。
compose create postgres
docker run --rm \
  -v "$LEGACY_DATA_DIR:/source:ro" \
  -v "$VOLUME_NAME:/target" \
  alpine:3.20 sh -ec 'cp -a /source/. /target/'
docker run --rm -v "$VOLUME_NAME:/target" --entrypoint sh postgres:16.6-alpine \
  -ec 'chown -R postgres:postgres /target'

compose start postgres
echo "迁移完成。请使用以下命令确认健康状态："
echo "docker compose -f $COMPOSE_FILE ps postgres"
