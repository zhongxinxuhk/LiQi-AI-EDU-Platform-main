#!/usr/bin/env bash
#
# 轮换全部中间件凭据
# ------------------------------------------------------------
# 背景：PG/Redis/RabbitMQ/Security 的明文密码曾提交进 Git 历史
#      （Gitee origin，4 个提交）。仅从工作区移除是不够的，
#      必须真正轮换密码，否则历史泄露始终有效。
#
# 用法：
#   bash docker/rotate-credentials.sh          # 生成新密码并重建容器
#   bash docker/rotate-credentials.sh --dry-run # 仅生成，不执行
#
# 执行前请确认：
#   1. docker compose 可用且容器健康
#   2. 已备份数据库（docker/data/ 之外另做备份）
#   3. 已通知所有部署节点需要同步新 .env

set -euo pipefail

COMPOSE_FILE="$(dirname "$0")/docker-compose.yml"
DRY_RUN=false
[[ "${1:-}" == "--dry-run" ]] && DRY_RUN=true

gen_secret() {
  # 32 位十六进制随机串，强度与原凭据一致
  openssl rand -hex 16
}

echo "==> 即将轮换以下凭据："
echo "    - PostgreSQL (root)"
echo "    - Redis"
echo "    - RabbitMQ"
echo "    - Spring Security 默认用户"
echo ""

if [[ "$DRY_RUN" == "true" ]]; then
  echo "[DRY-RUN] 生成的示例值（不执行任何变更）："
  echo "  LQEDU_DB_PASSWORD=$(gen_secret)"
  echo "  LQEDU_REDIS_PASSWORD=$(gen_secret)"
  echo "  LQEDU_RABBITMQ_PASSWORD=$(gen_secret)"
  echo "  LQEDU_SECURITY_PASSWORD=$(gen_secret)"
  exit 0
fi

read -r -p "确认轮换？此操作会重建数据库容器并重启服务 [y/N] " ans
[[ "$ans" == "y" || "$ans" == "Y" ]] || { echo "已取消。"; exit 1; }

NEW_DB=$(gen_secret)
NEW_REDIS=$(gen_secret)
NEW_RABBIT=$(gen_secret)
NEW_SECURITY=$(gen_secret)

COMPOSE_DIR="$(cd "$(dirname "$COMPOSE_FILE")" && pwd)"

echo "==> 更新 .env ..."
ENV_FILE="$COMPOSE_DIR/../lqeduBack/.env"
[[ -f "$ENV_FILE" ]] || { echo "未找到 $ENV_FILE"; exit 1; }

LQEDU_BACKEND_DIR="$COMPOSE_DIR/../lqeduBack" \
python3 - "$ENV_FILE" "$NEW_DB" "$NEW_REDIS" "$NEW_RABBIT" "$NEW_SECURITY" <<'PY'
import re, sys
path, db, redis, rabbit, security = sys.argv[1:6]
s = open(path, encoding='utf-8').read()
s = re.sub(r'^LQEDU_DB_PASSWORD=.*$',        f'LQEDU_DB_PASSWORD={db}',        s, flags=re.M)
s = re.sub(r'^LQEDU_REDIS_PASSWORD=.*$',     f'LQEDU_REDIS_PASSWORD={redis}',   s, flags=re.M)
s = re.sub(r'^LQEDU_RABBITMQ_PASSWORD=.*$',  f'LQEDU_RABBITMQ_PASSWORD={rabbit}', s, flags=re.M)
s = re.sub(r'^LQEDU_SECURITY_PASSWORD=.*$',  f'LQEDU_SECURITY_PASSWORD={security}', s, flags=re.M)
open(path, 'w', encoding='utf-8').write(s)
print(f"已更新 {path}")
PY

echo "==> 重建容器 ..."
docker compose -f "$COMPOSE_FILE" up -d --force-recreate

echo ""
echo "==> 完成。请执行后续清理："
echo "  1. 更新 docker-compose.yml 中的 POSTGRES_PASSWORD / RABBITMQ_DEFAULT_PASS"
echo "  2. 清理 Git 历史中的旧凭据："
echo "     git filter-repo --path lqeduBack/src/main/resources/application.properties --invert-paths"
echo "     # 或 bfg --delete-file lqeduBack/src/main/resources/application.properties"
echo "  3. force-push 并通知协作者重新 clone"
echo "  4. 重启 lqeduBack 服务"