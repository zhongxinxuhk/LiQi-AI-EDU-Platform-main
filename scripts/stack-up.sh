#!/usr/bin/env bash
# FORGE AI LAB 砺器 · 一键全栈标准有序启动脚本（宿主机基座 + 同机 Docker Compose 全栈集群）
#
# 标准启动顺序（6 阶段严格就绪编排）：
#   Stage 0: 宿主机基座控制面 (lqedu-console-api :8099 + lqedu-console-web :8088) —— 最先启动，就绪后承接全栈心跳与自动发现
#   Stage 1: 基础数据面与中间件 (postgres / redis / rabbitmq / minio / tempo) —— 全部 service_healthy
#   Stage 2: 核心身份与权限 (iam x2) —— 完成 V1..V17 迁移建表并 service_healthy
#   Stage 3: 业务域与计算调度面 (academic / audit / scheduler / lab / provisioner) —— 全部 service_healthy
#   Stage 4: 统一入口网关与教学前端 (gateway x2 / frontend x2) —— 全部 service_healthy
#   Stage 5: 边缘负载均衡器 (edge-lb -> 127.0.0.1:18080) —— 全部就绪后触发基座自动发现同步
#
# 用法：
#   bash scripts/stack-up.sh             # 使用现有已构建产物一键拉起（自动跳过重复编译）
#   bash scripts/stack-up.sh --build     # 强制重新编译 JAR 与前端后再拉起

set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ENV_FILE="${ROOT_DIR}/deploy/.env"
RUN_DIR="${ROOT_DIR}/.run"
CONSOLE_JAR="${ROOT_DIR}/lqedu-platform/console/lqedu-console-api/target/lqedu-console-api-0.1.0-exec.jar"
CONSOLE_DIST="${ROOT_DIR}/lqedu-platform/console/lqedu-console-web/dist"
STUDENT_WEB_SERVER="${ROOT_DIR}/lqedu-frontend/apps/student-web/.next/standalone/server.js"
OPS_WEB_SERVER="${ROOT_DIR}/lqedu-frontend/apps/ops-web/.next/standalone/server.js"
TEACHER_WEB_SERVER="${ROOT_DIR}/lqedu-frontend/apps/teacher-web/.next/standalone/server.js"
FORCE_BUILD=false

for arg in "$@"; do
  case "$arg" in
    --build) FORCE_BUILD=true ;;
    *) echo "未知参数: $arg" >&2; exit 1 ;;
  esac
done

mkdir -p "${RUN_DIR}/logs" "${RUN_DIR}/console-data"

# 1. 自动准备 deploy/.env（首次运行从模板生成）
if [[ ! -f "${ENV_FILE}" ]]; then
  cp "${ROOT_DIR}/deploy/.env.production.example" "${ENV_FILE}"
  echo "[INIT] 已由模板生成 ${ENV_FILE}（生产环境请替换其中默认密钥）"
fi

# 读取 deploy/.env 以便基座共享 MQ / 内部令牌等凭据
set -a
# shellcheck disable=SC1090
source "${ENV_FILE}"
set +a

# 2. 按需构建后端 JAR 与前端产物
if [[ "$FORCE_BUILD" == "true" || ! -f "${CONSOLE_JAR}" ]]; then
  echo "==> [BUILD] 编译后端全部微服务 JAR..."
  MVN_BIN="${MVN:-mvn}"
  if ! command -v "$MVN_BIN" >/dev/null 2>&1 && [[ -x "/Applications/IntelliJ IDEA.app/Contents/plugins/maven-plugin/lib/maven3/bin/mvn" ]]; then
    MVN_BIN="/Applications/IntelliJ IDEA.app/Contents/plugins/maven-plugin/lib/maven3/bin/mvn"
  fi
  "$MVN_BIN" -f "${ROOT_DIR}/lqedu-platform/pom.xml" install -DskipTests
fi

if [[ "$FORCE_BUILD" == "true" || ! -f "${CONSOLE_DIST}/index.html" ]]; then
  echo "==> [BUILD] 编译基座控制台前端 (lqedu-console-web)..."
  (cd "${ROOT_DIR}/lqedu-platform/console/lqedu-console-web" && npm run build)
fi

if [[ "$FORCE_BUILD" == "true" || ! -f "${STUDENT_WEB_SERVER}" || ! -f "${OPS_WEB_SERVER}" || ! -f "${TEACHER_WEB_SERVER}" ]]; then
  echo "==> [BUILD] 编译三端独立前端 (student-web / ops-web / teacher-web)..."
  (cd "${ROOT_DIR}/lqedu-frontend" && npm run build)
fi

# ==================== Stage 0: 启动宿主机基座控制面 ====================
echo ""
echo "==> [Stage 0/5] 启动宿主机基座控制服务 (console-api :8099 + console-web :8088)..."

# 若已有旧基座进程则先平滑停止
for name in console-api console-web; do
  pid_file="${RUN_DIR}/${name}.pid"
  if [[ -f "$pid_file" ]]; then
    old_pid="$(cat "$pid_file" 2>/dev/null || true)"
    if [[ -n "$old_pid" ]] && kill -0 "$old_pid" 2>/dev/null; then
      kill "$old_pid" 2>/dev/null || true
      sleep 1
    fi
    rm -f "$pid_file"
  fi
done

JAVA_BIN="$(command -v java)"
nohup "${JAVA_BIN}" \
  -Xms256m -Xmx512m -Dfile.encoding=UTF-8 \
  -jar "${CONSOLE_JAR}" \
  --server.port=8099 \
  --lqedu.console.db-path="${RUN_DIR}/console-data/sys.db" \
  --lqedu.docker.control-enabled=true \
  --lqedu.docker.compose-project=forge-ai-lab \
  --lqedu.docker.auto-reconcile=true \
  --lqedu.mq.username="${LQEDU_MQ_USER:-lqedu}" \
  --lqedu.mq.password="${LQEDU_MQ_PASS:-change-me-in-prod}" \
  --lqedu.redis.password="${LQEDU_REDIS_PASSWORD:-}" \
  --lqedu.registry.internal-token="${LQEDU_CONSOLE_INTERNAL_TOKEN:-forge-console-internal-dev-token}" \
  > "${RUN_DIR}/logs/console-api.log" 2>&1 &
echo $! > "${RUN_DIR}/console-api.pid"

# 托管基座控制台静态前端 (SPA fallback -> index.html)
nohup python3 -c '
import http.server, os, socketserver, sys
root = sys.argv[1]
class SpaHandler(http.server.SimpleHTTPRequestHandler):
    def __init__(self, *args, **kwargs):
        super().__init__(*args, directory=root, **kwargs)
    def do_GET(self):
        path = self.path.split("?", 1)[0]
        full = os.path.join(root, path.lstrip("/"))
        if path != "/" and not os.path.exists(full):
            self.path = "/index.html"
        return super().do_GET()
    def log_message(self, fmt, *args):
        pass
socketserver.TCPServer.allow_reuse_address = True
with socketserver.TCPServer(("127.0.0.1", 8088), SpaHandler) as httpd:
    httpd.serve_forever()
' "${CONSOLE_DIST}" > "${RUN_DIR}/logs/console-web.log" 2>&1 &
echo $! > "${RUN_DIR}/console-web.pid"

# 等待基座 API 就绪
CONSOLE_READY=false
for _ in $(seq 1 40); do
  if curl -fsS http://127.0.0.1:8099/actuator/health 2>/dev/null | grep -q '"UP"'; then
    CONSOLE_READY=true
    break
  fi
  sleep 0.5
done
if [[ "$CONSOLE_READY" != "true" ]]; then
  echo "ERROR: 基座 console-api 启动超时，最近日志：" >&2
  tail -n 40 "${RUN_DIR}/logs/console-api.log" >&2
  exit 1
fi
echo "  -> [PASS] 宿主机基座已就绪：http://127.0.0.1:8088 (API http://127.0.0.1:8099)"

# ==================== Stage 1~5: 按 DAG 依赖顺序拉起 Docker Compose 全栈 ====================
echo ""
echo "==> [Stage 1~5/5] 按严格健康依赖顺序拉起 Docker Compose 集群..."
echo "    1. postgres / redis / rabbitmq / minio / tempo (healthy)"
echo "    2. iam x2 (Flyway V1..V17 + healthy)"
echo "    3. academic / audit / ops / scheduler / lab / provisioner (healthy)"
echo "    4. gateway x2 / student-web x2 / ops-web x2 / teacher-web x2 (healthy)"
echo "    5. edge-lb (127.0.0.1:18080 / 18081 / 18082 healthy)"

COMPOSE_FILES=(-f "${ROOT_DIR}/deploy/docker-compose.host-console.yml")
if [[ "$(uname -s)" == "Darwin" ]]; then
  COMPOSE_FILES+=(-f "${ROOT_DIR}/deploy/docker-compose.local-test.yml")
  echo "    [INFO] 检测到 macOS Docker Desktop，已附加 127.0.0.1 回环监控叠加配置"
fi

docker compose --env-file "${ENV_FILE}" "${COMPOSE_FILES[@]}" up -d --build --remove-orphans --wait --wait-timeout 240

echo ""
echo "============================================================"
echo " FORGE AI LAB 砺器 · 全栈服务已按标准顺序全部就绪！"
echo "============================================================"
echo " 技术运维基座 (Host) : http://127.0.0.1:8088  (API :8099, 账号 admin/admin)"
echo " 学生端入口   (LB)   : http://127.0.0.1:18080 (直达登录，对应 student-web :3000)"
echo " 运营中后台   (LB)   : http://127.0.0.1:18081 (直达登录，对应 ops-web :3001)"
echo " 教师工作台   (LB)   : http://127.0.0.1:18082 (直达登录，对应 teacher-web :3002)"
echo " 网关入口     (LB)   : http://127.0.0.1:18080/gateway/actuator/health"
echo " 停止全栈命令        : bash scripts/stack-down.sh"
echo "============================================================"
docker compose --env-file "${ENV_FILE}" "${COMPOSE_FILES[@]}" ps
