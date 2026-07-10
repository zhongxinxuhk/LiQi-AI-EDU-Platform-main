#!/usr/bin/env sh
# 将 PostgreSQL、Redis、RabbitMQ 的旧 bind mount 数据迁移到 Docker 命名卷。
# 适用于 Linux、macOS、WSL 与 Git Bash；在维护窗口执行。
set -eu

SCRIPT_DIR=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
DOCKER_DIR=$(CDPATH= cd -- "$SCRIPT_DIR/.." && pwd)
COMPOSE_FILE="$DOCKER_DIR/docker-compose.yml"

compose() { docker compose -f "$COMPOSE_FILE" "$@"; }
has_data() { [ -d "$1" ] && [ -n "$(find "$1" -mindepth 1 -maxdepth 1 -print -quit)" ]; }
volume_is_empty() { docker run --rm -v "$1:/target" alpine:3.20 sh -ec '[ -z "$(find /target -mindepth 1 -maxdepth 1 -print -quit)" ]'; }

assert_safe() {
  source_dir=$1
  volume=$2
  if has_data "$source_dir" && docker volume inspect "$volume" >/dev/null 2>&1 && ! volume_is_empty "$volume"; then
    echo "命名卷 $volume 已包含数据，已取消以防覆盖。" >&2
    exit 1
  fi
}

copy_and_fix_owner() {
  source_dir=$1
  volume=$2
  image=$3
  owner=$4
  has_data "$source_dir" || return 0
  docker run --rm -v "$source_dir:/source:ro" -v "$volume:/target" alpine:3.20 sh -ec 'cp -a /source/. /target/'
  docker run --rm -v "$volume:/target" --entrypoint sh "$image" -ec "chown -R $owner /target"
}

PG_SOURCE="$DOCKER_DIR/data/postgres"
REDIS_SOURCE="$DOCKER_DIR/data/redis"
RABBIT_SOURCE="$DOCKER_DIR/data/rabbitmq"

assert_safe "$PG_SOURCE" lqedu_postgres_data
assert_safe "$REDIS_SOURCE" lqedu_redis_data
assert_safe "$RABBIT_SOURCE" lqedu_rabbitmq_data

echo "停止中间件并迁移持久化数据到 Docker 命名卷..."
compose stop postgres redis rabbitmq
compose rm -sf postgres redis rabbitmq
for volume in lqedu_postgres_data lqedu_redis_data lqedu_rabbitmq_data; do
  if docker volume inspect "$volume" >/dev/null 2>&1; then
    docker volume rm "$volume" >/dev/null
  fi
done

# 由 Compose 创建卷，确保其带有正确的 Compose 标签。
compose create postgres redis rabbitmq
copy_and_fix_owner "$PG_SOURCE" lqedu_postgres_data postgres:16.6-alpine postgres:postgres
copy_and_fix_owner "$REDIS_SOURCE" lqedu_redis_data redis:7.4-alpine redis:redis
copy_and_fix_owner "$RABBIT_SOURCE" lqedu_rabbitmq_data rabbitmq:3.13.7-management-alpine rabbitmq:rabbitmq
compose start postgres redis rabbitmq

echo "迁移完成。请执行：docker compose -f $COMPOSE_FILE ps"
