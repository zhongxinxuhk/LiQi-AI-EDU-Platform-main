#!/bin/sh
# FORGE AI LAB 砺器 · RabbitMQ 4 启动并幂等导入标准拓扑（保留动态环境变量账号密码）
set -eu

/usr/local/bin/docker-entrypoint.sh rabbitmq-server &
RMQ_PID=$!

trap 'kill -TERM "$RMQ_PID" 2>/dev/null || true; wait "$RMQ_PID" 2>/dev/null || true; exit 0' TERM INT

# 等待 RabbitMQ 完全就绪后再幂等导入标准交换机、5 个业务队列与死信队列 lqedu.dlq
(
  i=0
  while [ "$i" -lt 60 ]; do
    if rabbitmq-diagnostics -q ping >/dev/null 2>&1; then
      rabbitmqctl await_startup >/dev/null 2>&1 || true
      if [ -f /etc/rabbitmq/definitions.json ]; then
        rabbitmqctl import_definitions /etc/rabbitmq/definitions.json >/dev/null 2>&1 || true
      fi
      break
    fi
    i=$((i + 1))
    sleep 1
  done
) &

wait "$RMQ_PID"
