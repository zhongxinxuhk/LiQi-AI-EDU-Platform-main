#!/usr/bin/env bash
# FORGE AI LAB 砺器 · 全栈生产健康巡检脚本
# 探测全部 9 个后端微服务 + 2 个前端端口；任意核心服务离线则返回非零退出码。

set -u

HOST="${LQEDU_PROBE_HOST:-127.0.0.1}"
TIMEOUT="${LQEDU_PROBE_TIMEOUT:-3}"

SERVICES=(
  "console-api|http://${HOST}:8099/actuator/health"
  "gateway|http://${HOST}:8080/actuator/health"
  "iam|http://${HOST}:8081/actuator/health"
  "academic|http://${HOST}:8082/actuator/health"
  "lab|http://${HOST}:8083/actuator/health"
  "audit|http://${HOST}:8084/actuator/health"
  "scheduler|http://${HOST}:8090/actuator/health"
  "provisioner|http://${HOST}:8091/actuator/health"
  "node-agent|http://${HOST}:9100/actuator/health"
  "console-web|http://${HOST}:8088/"
  "frontend|http://${HOST}:3000/login"
)

PASS=0
FAIL=0

printf "%-16s %-8s %-10s %s\n" "SERVICE" "STATUS" "HTTP" "ENDPOINT"
printf "%-16s %-8s %-10s %s\n" "----------------" "--------" "----------" "----------------------------------------"

for entry in "${SERVICES[@]}"; do
  name="${entry%%|*}"
  url="${entry#*|}"
  code="$(curl -sS --max-time "${TIMEOUT}" -o /dev/null -w "%{http_code}" "${url}" 2>/dev/null || echo "000")"
  if [[ "${code}" == "200" || "${code}" == "302" || "${code}" == "307" ]]; then
    printf "%-16s \033[32m%-8s\033[0m %-10s %s\n" "${name}" "UP" "${code}" "${url}"
    PASS=$((PASS + 1))
  else
    printf "%-16s \033[31m%-8s\033[0m %-10s %s\n" "${name}" "DOWN" "${code}" "${url}"
    FAIL=$((FAIL + 1))
  fi
done

echo ""
echo "Summary: ${PASS} UP, ${FAIL} DOWN (Total: ${#SERVICES[@]})"
exit "${FAIL}"
