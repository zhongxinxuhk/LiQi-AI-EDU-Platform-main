#!/usr/bin/env bash
# 校验所有服务的 Version 文件与构建/运行时版本号保持一致。
# 用法：bash scripts/check-version-consistency.sh
set -euo pipefail

root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$root"

canonical_file="lqedu-platform/console/lqedu-console-api/Version"
version="$(tr -d '[:space:]' < "$canonical_file")"

if [[ ! "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]]; then
  echo "FAIL: 无法从 $canonical_file 读取语义化版本（实际：${version:-空}）" >&2
  exit 1
fi

services=(
  lqedu-platform/lqedu-common
  lqedu-platform/lqedu-gateway
  lqedu-platform/biz/lqedu-iam
  lqedu-platform/biz/lqedu-academic
  lqedu-platform/biz/lqedu-lab
  lqedu-platform/biz/lqedu-audit
  lqedu-platform/biz/lqedu-ops
  lqedu-platform/compute/lqedu-scheduler
  lqedu-platform/compute/lqedu-provisioner
  lqedu-platform/compute/lqedu-node-agent
  lqedu-platform/console/lqedu-console-api
  lqedu-platform/console/lqedu-console-web
  lqedu-frontend
  lqedu-frontend/apps/student-web
  lqedu-frontend/apps/ops-web
  lqedu-frontend/apps/teacher-web
)

errors=0

for service in "${services[@]}"; do
  file="$service/Version"
  if [[ ! -f "$file" ]]; then
    echo "FAIL: 缺少 $file" >&2
    errors=$((errors + 1))
    continue
  fi
  actual="$(tr -d '[:space:]' < "$file")"
  if [[ "$actual" != "$version" ]]; then
    echo "FAIL: $file 为 $actual，应为 $version" >&2
    errors=$((errors + 1))
  fi
done

while IFS= read -r pom; do
  if ! grep -q "<version>${version}</version>" "$pom"; then
    echo "FAIL: $pom 未使用版本 $version" >&2
    errors=$((errors + 1))
  fi
done < <(find lqedu-platform -name pom.xml -not -path '*/target/*' | sort)

for pkg in \
  lqedu-frontend/package.json \
  lqedu-frontend/apps/student-web/package.json \
  lqedu-frontend/apps/ops-web/package.json \
  lqedu-frontend/apps/teacher-web/package.json \
  lqedu-platform/console/lqedu-console-web/package.json; do
  if ! grep -q "\"version\": \"${version}\"" "$pkg"; then
    echo "FAIL: $pkg 未使用版本 $version" >&2
    errors=$((errors + 1))
  fi
done

system_file="lqedu-platform/console/lqedu-console-web/src/constants/system.ts"
for key in consoleVersion backendVersion; do
  if ! grep -q "${key}: '${version}'" "$system_file"; then
    echo "FAIL: $system_file 的 $key 不是 $version" >&2
    errors=$((errors + 1))
  fi
done

api_yml="lqedu-platform/console/lqedu-console-api/src/main/resources/application.yml"
if ! grep -q "version: \"${version}\"" "$api_yml"; then
  echo "FAIL: $api_yml 的 lqedu.console.version 不是 $version" >&2
  errors=$((errors + 1))
fi

if [[ "$errors" -ne 0 ]]; then
  echo "版本一致性校验失败：$errors 处不一致。" >&2
  exit 1
fi

echo "OK: 所有服务版本号均为 ${version}（${#services[@]} 个 Version 文件）。"