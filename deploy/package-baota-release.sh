#!/usr/bin/env bash
# FORGE AI LAB 砺器 · 宝塔（Baota）全量发布包一键归集脚本
# 用法：
#   ./deploy/package-baota-release.sh            # 打包已构建好的产物（快速）
#   ./deploy/package-baota-release.sh --build    # 先执行全量 Maven + Console + Frontend 编译再打包

set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
VERSION="$(tr -d '[:space:]' < "${ROOT_DIR}/lqedu-platform/console/lqedu-console-api/Version")"
OUT_BASE="${ROOT_DIR}/deploy/dist-release"
BUNDLE_DIR="${OUT_BASE}/forge-ai-lab-baota-${VERSION}"
DO_BUILD=false

for arg in "$@"; do
  case "$arg" in
    --build) DO_BUILD=true ;;
    *) echo "Unknown argument: $arg"; exit 1 ;;
  esac
done

if [[ "$DO_BUILD" == "true" ]]; then
  echo "==> [1/4] 编译后端全部 Maven 模块..."
  MVN_BIN="${MVN:-mvn}"
  if ! command -v "$MVN_BIN" >/dev/null 2>&1 && [[ -x "/Applications/IntelliJ IDEA.app/Contents/plugins/maven-plugin/lib/maven3/bin/mvn" ]]; then
    MVN_BIN="/Applications/IntelliJ IDEA.app/Contents/plugins/maven-plugin/lib/maven3/bin/mvn"
  fi
  "$MVN_BIN" -f "${ROOT_DIR}/lqedu-platform/pom.xml" package -DskipTests

  echo "==> [2/4] 编译基座控制台静态前端 (lqedu-console-web)..."
  (cd "${ROOT_DIR}/lqedu-platform/console/lqedu-console-web" && npm run build)

  echo "==> [3/4] 编译教学三端前端 standalone (lqedu-frontend)..."
  (cd "${ROOT_DIR}/lqedu-frontend" && npm run build)
fi

echo "==> 组装宝塔发布目录：${BUNDLE_DIR}"
rm -rf "${BUNDLE_DIR}"
mkdir -p "${BUNDLE_DIR}"/{console-html,student-web-standalone,ops-web-standalone,teacher-web-standalone,backend-jars,nginx,scripts}

# 1. 基座控制台静态 HTML（直接放宝塔静态站点）
CONSOLE_DIST="${ROOT_DIR}/lqedu-platform/console/lqedu-console-web/dist"
if [[ ! -f "${CONSOLE_DIST}/index.html" ]]; then
  echo "ERROR: 缺少 ${CONSOLE_DIST}/index.html，请先构建或传入 --build" >&2
  exit 1
fi
cp -R "${CONSOLE_DIST}/." "${BUNDLE_DIR}/console-html/"

# 2. 三端独立前端 standalone（各自可独立部署至宝塔 Node 项目并绑定独立域名）
for portal in student-web ops-web teacher-web; do
  PORTAL_STANDALONE="${ROOT_DIR}/lqedu-frontend/apps/${portal}/.next/standalone"
  if [[ ! -f "${PORTAL_STANDALONE}/server.js" ]]; then
    echo "ERROR: 缺少 ${PORTAL_STANDALONE}/server.js，请先构建或传入 --build" >&2
    exit 1
  fi
  cp -R "${PORTAL_STANDALONE}/." "${BUNDLE_DIR}/${portal}-standalone/"
done

# 3. 9 个可执行后端 JAR
SERVICES=(
  "lqedu-gateway"
  "biz/lqedu-iam"
  "biz/lqedu-academic"
  "biz/lqedu-lab"
  "biz/lqedu-audit"
  "biz/lqedu-ops"
  "compute/lqedu-scheduler"
  "compute/lqedu-provisioner"
  "compute/lqedu-node-agent"
  "console/lqedu-console-api"
)

JAR_COUNT=0
for svc in "${SERVICES[@]}"; do
  name="$(basename "$svc")"
  jar="${ROOT_DIR}/lqedu-platform/${svc}/target/${name}-${VERSION}-exec.jar"
  if [[ -f "$jar" ]]; then
    cp "$jar" "${BUNDLE_DIR}/backend-jars/${name}-${VERSION}.jar"
    JAR_COUNT=$((JAR_COUNT + 1))
  else
    echo "WARN: 未找到 ${jar}（跳过）" >&2
  fi
done

if [[ "$JAR_COUNT" -eq 0 ]]; then
  echo "ERROR: 未找到任何后端可执行 JAR，请先执行 mvn package -DskipTests 或传入 --build" >&2
  exit 1
fi

# 4. Nginx 模板、systemd 单元、宿主机基座 Compose 编排与运维脚本
cp "${ROOT_DIR}/deploy/nginx/baota-console.conf" "${BUNDLE_DIR}/nginx/"
cp "${ROOT_DIR}/deploy/nginx/baota-frontend.conf" "${BUNDLE_DIR}/nginx/"
cp "${ROOT_DIR}/deploy/nginx/baota-host-edge.conf" "${BUNDLE_DIR}/nginx/"
cp "${ROOT_DIR}/deploy/nginx/edge-lb-host.conf" "${BUNDLE_DIR}/nginx/"
mkdir -p "${BUNDLE_DIR}/systemd" "${BUNDLE_DIR}/redis" "${BUNDLE_DIR}/rabbitmq"
cp "${ROOT_DIR}/deploy/systemd/lqedu-console-api.service" "${BUNDLE_DIR}/systemd/"
cp "${ROOT_DIR}/deploy/redis/redis.conf" "${BUNDLE_DIR}/redis/"
cp "${ROOT_DIR}/deploy/rabbitmq/rabbitmq.conf" "${BUNDLE_DIR}/rabbitmq/"
cp "${ROOT_DIR}/deploy/rabbitmq/definitions.json" "${BUNDLE_DIR}/rabbitmq/"
cp "${ROOT_DIR}/deploy/rabbitmq/init-and-run.sh" "${BUNDLE_DIR}/rabbitmq/"
chmod +x "${BUNDLE_DIR}/rabbitmq/init-and-run.sh"
cp "${ROOT_DIR}/deploy/docker-compose.host-console.yml" "${BUNDLE_DIR}/"
cp "${ROOT_DIR}/deploy/.env.production.example" "${BUNDLE_DIR}/"
cp "${ROOT_DIR}/deploy/README.md" "${BUNDLE_DIR}/"
cp "${ROOT_DIR}/scripts/setup-host-docker-compat.sh" "${BUNDLE_DIR}/scripts/"
chmod +x "${BUNDLE_DIR}/scripts/setup-host-docker-compat.sh"

cat <<'EOF' > "${BUNDLE_DIR}/scripts/start-console-api.sh"
#!/usr/bin/env bash
set -euo pipefail
DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
JAR="$(ls "${DIR}/backend-jars"/lqedu-console-api-*.jar | head -n 1)"
mkdir -p "${DIR}/logs" "${DIR}/data"
nohup java -Xms256m -Xmx512m -Dfile.encoding=UTF-8 \
  -jar "$JAR" \
  --server.port="${SERVER_PORT:-8099}" \
  --lqedu.console.db-path="${DIR}/data/lqedu-console-sys.db" \
  > "${DIR}/logs/console-api.log" 2>&1 &
echo $! > "${DIR}/logs/console-api.pid"
echo "lqedu-console-api started (PID $(cat "${DIR}/logs/console-api.pid")) on :${SERVER_PORT:-8099}"
EOF

cat <<'EOF' > "${BUNDLE_DIR}/scripts/stop-console-api.sh"
#!/usr/bin/env bash
set -euo pipefail
DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
PID_FILE="${DIR}/logs/console-api.pid"
if [[ -f "$PID_FILE" ]]; then
  kill "$(cat "$PID_FILE")" 2>/dev/null || true
  rm -f "$PID_FILE"
  echo "lqedu-console-api stopped."
fi
EOF
chmod +x "${BUNDLE_DIR}/scripts/"*.sh

# 5. 清单与校验和
(
  cd "${BUNDLE_DIR}"
  if command -v shasum >/dev/null 2>&1; then
    shasum -a 256 backend-jars/*.jar console-html/index.html console-html/env.js frontend-standalone/server.js > SHA256SUMS.txt
  elif command -v sha256sum >/dev/null 2>&1; then
    sha256sum backend-jars/*.jar console-html/index.html console-html/env.js frontend-standalone/server.js > SHA256SUMS.txt
  fi
)

cat <<EOF > "${BUNDLE_DIR}/RELEASE_MANIFEST.json"
{
  "product": "FORGE AI LAB",
  "version": "${VERSION}",
  "packagedAt": "$(date -u +%Y-%m-%dT%H:%M:%SZ)",
  "backendJarCount": ${JAR_COUNT},
  "consoleHtml": "console-html/",
  "frontendStandalone": "frontend-standalone/",
  "nginxTemplates": ["nginx/baota-console.conf", "nginx/baota-frontend.conf"]
}
EOF

echo "==> 宝塔发布包生成完成：${BUNDLE_DIR}（包含 ${JAR_COUNT} 个后端 JAR + Console HTML + Frontend Standalone + Nginx 模板）"
