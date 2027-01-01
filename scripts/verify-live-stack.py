#!/usr/bin/env python3
"""
FORGE AI LAB 砺器 · 全栈实机运行态标准验收测试
验证对象（必须先通过 bash scripts/stack-up.sh 拉起全栈）：
  1. 宿主机基座 API (:8099) + 控制台前端 (:8088) + SM2 加密登录
  2. 宿主机 Docker 编排概览：容器数量、纯内网 lqedu-internal 隔离、跨 OS 兼容性探测
  3. 服务项自动注册：触发/核验全部容器服务自动注册（含双平面地址、多副本 iam/gateway、frontend->teaching-web）
  4. 中间件实时性能监控：Redis (QPS/命中率/AOF/内存) + RabbitMQ (lqedu.events.topic + 6 标准队列含 lqedu.dlq)
  5. 边缘负载均衡 (127.0.0.1:18080) 真实业务闭环：
     - /lb-health
     - /login (Next.js 教学前端)
     - /gateway/actuator/health
     - /gateway/api/auth/challenge (edge-lb -> gateway -> iam 容器内网联通)
     - /gateway/api/labs/templates & /gateway/api/scheduler/queue/stats (容器内网微服务互访)
  6. 基座容器诊断与实时日志拉取 (/api/v1/docker/containers/{id}/inspect & /logs)
"""

import json
import os
import subprocess
import sys
import urllib.error
import urllib.request

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), ".."))
SM2_MOD = os.path.join(ROOT, "lqedu-platform/console/lqedu-console-web/node_modules/sm-crypto-v2")
CONSOLE_API = os.environ.get("LQEDU_TEST_CONSOLE_API", "http://127.0.0.1:8099")
CONSOLE_WEB = os.environ.get("LQEDU_TEST_CONSOLE_WEB", "http://127.0.0.1:8088")
EDGE_LB = os.environ.get("LQEDU_TEST_EDGE_LB", "http://127.0.0.1:18080")


def http_req(method, url, payload=None, token=None, timeout=15):
    headers = {"Accept": "application/json"}
    data = None
    if payload is not None:
        data = json.dumps(payload).encode("utf-8")
        headers["Content-Type"] = "application/json"
    if token:
        headers["Authorization"] = f"Bearer {token}"
    req = urllib.request.Request(url, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            raw = resp.read().decode("utf-8", errors="replace")
            try:
                body = json.loads(raw) if raw else {}
            except Exception:
                body = raw
            return resp.status, body
    except urllib.error.HTTPError as e:
        raw = e.read().decode("utf-8", errors="replace")
        try:
            body = json.loads(raw) if raw else {}
        except Exception:
            body = raw
        return e.code, body


def main():
    print("============================================================")
    print(" FORGE AI LAB 砺器 · 全栈实机联通与自动注册标准测试")
    print("============================================================")

    # 1. 基座 API + 基座 Web + SM2 登录
    st, health = http_req("GET", f"{CONSOLE_API}/actuator/health")
    assert st == 200 and health.get("status") == "UP", f"Console API unhealthy: {st} {health}"
    st_web, web_body = http_req("GET", f"{CONSOLE_WEB}/")
    assert st_web == 200 and "<html" in str(web_body).lower(), f"Console Web error: {st_web}"

    st, pk = http_req("GET", f"{CONSOLE_API}/api/v1/auth/public-key")
    assert st == 200 and pk.get("publicKey"), f"SM2 public-key failed: {st} {pk}"
    cipher = subprocess.check_output(
        [
            "node",
            "-e",
            f"const {{sm2}} = require({json.dumps(SM2_MOD)}); "
            f"process.stdout.write('04' + sm2.doEncrypt('admin', {json.dumps(pk['publicKey'])}, 1));",
        ],
        text=True,
    ).strip()
    st, login = http_req("POST", f"{CONSOLE_API}/api/v1/auth/login", {"username": "admin", "password": cipher})
    assert st == 200 and login.get("token"), f"Console SM2 login failed: {st} {login}"
    token = login["token"]
    print("[PASS] 1. 宿主机基座 API(:8099) + 控制台(:8088) + SM2 加密登录正常")

    # 2. Docker 编排状态 & 宿主机兼容性 & 隔离网络
    st, docker_ov = http_req("GET", f"{CONSOLE_API}/api/v1/docker/overview", token=token)
    assert st == 200 and docker_ov.get("connected") is True, f"Docker overview failed: {st} {docker_ov}"
    running_cnt = docker_ov.get("runningContainerCount", 0)
    assert running_cnt >= 14, f"Expected >=14 running containers, got {running_cnt}"
    nets = {n["name"]: n for n in docker_ov.get("networks", [])}
    assert any("lqedu-internal" in k and v.get("internal") is True for k, v in nets.items()), nets
    compat = docker_ov.get("hostCompatibility", {})
    assert compat.get("zeroJniUnixSocket") is True and compat.get("supportedDistros"), compat
    print(
        f"[PASS] 2. Docker 集群已连接：Engine v{docker_ov.get('engineVersion')}，"
        f"运行中容器 {running_cnt} 个，纯内网 lqedu-internal(internal=true) 隔离就绪"
    )

    # 3. 双通道服务自动注册（Docker Pull 同步 + 微服务 Push 心跳）
    st, sync_res = http_req("POST", f"{CONSOLE_API}/api/v1/services/sync-docker", token=token)
    assert st == 200 and sync_res.get("connected") is True, f"Docker sync failed: {st} {sync_res}"
    assert sync_res.get("syncedServices", 0) >= 8, f"Expected >=8 synced services, got {sync_res}"

    st, svcs = http_req("GET", f"{CONSOLE_API}/api/v1/services", token=token)
    assert st == 200 and len(svcs) == 10, f"Expected 10 unified services, got {len(svcs)}"
    by_code = {s["code"]: s for s in svcs}
    assert "console-web" not in by_code and by_code["console-api"]["name"] == "基座控制服务"

    expected_auto = ["gateway", "iam", "academic", "lab", "audit", "scheduler", "provisioner", "teaching-web"]
    for code in expected_auto:
        row = by_code[code]
        assert row.get("configured") is True, f"{code} not auto-configured: {row}"
        assert row.get("internal_endpoint"), f"{code} missing internal_endpoint: {row}"
        assert row.get("state") == "UP", f"{code} not UP: {row}"
        assert row.get("address_source") == "AUTO", f"{code} address_source != AUTO: {row}"

    assert by_code["gateway"].get("instance_up", 0) >= 2, f"gateway should have >=2 replicas: {by_code['gateway']}"
    assert by_code["iam"].get("instance_up", 0) >= 2, f"iam should have >=2 replicas: {by_code['iam']}"
    print(
        f"[PASS] 3. 服务项自动注册闭环完成：10 固定服务合并生效，8/8 容器服务全部 AUTO/UP "
        f"(gateway={by_code['gateway']['instance_up']} 实例, iam={by_code['iam']['instance_up']} 实例, "
        f"teaching-web={by_code['teaching-web']['internal_endpoint']})"
    )

    # 4. 中间件实时性能监控（Redis + RabbitMQ 标准拓扑）
    st, mw = http_req("GET", f"{CONSOLE_API}/api/v1/middleware/metrics", token=token)
    assert st == 200, f"Middleware metrics failed: {st} {mw}"
    redis_m = mw.get("redis", {})
    mq_m = mw.get("rabbitmq", {})
    assert redis_m.get("online") is True and redis_m.get("aofEnabled") is True, f"Redis metrics: {redis_m}"
    assert mq_m.get("online") is True, f"RabbitMQ metrics: {mq_m}"
    q_names = {q["name"] for q in mq_m.get("queues", [])}
    required_queues = {
        "lqedu.dlq",
        "q.gateway.token-evict",
        "q.lab.evaluation",
        "q.provisioner.jobs",
        "q.audit.events",
        "q.console.notifications",
    }
    assert required_queues.issubset(q_names), f"Missing standard queues: {required_queues - q_names} (got {q_names})"
    print(
        f"[PASS] 4. 中间件性能监控在线：Redis v{redis_m.get('version')} ({redis_m.get('latencyMs')}ms, AOF=ON, "
        f"mem={redis_m.get('usedMemoryHuman')})；RabbitMQ v{mq_m.get('version')} "
        f"({len(q_names)} 标准队列含 lqedu.dlq，DLQ={mq_m.get('dlqMessages')})"
    )

    # 5. Edge-LB (127.0.0.1:18080) -> Frontend / Gateway -> 内网微服务真实链路验证
    st, lb_ok = http_req("GET", f"{EDGE_LB}/lb-health")
    assert st == 200 and "OK" in str(lb_ok), f"edge-lb /lb-health failed: {st} {lb_ok}"

    st, login_html = http_req("GET", f"{EDGE_LB}/login")
    assert st == 200 and "<html" in str(login_html).lower(), f"edge-lb -> frontend /login failed: {st}"

    st, gw_h = http_req("GET", f"{EDGE_LB}/gateway/actuator/health")
    assert st == 200 and gw_h.get("status") == "UP", f"edge-lb -> gateway health failed: {st} {gw_h}"

    st, challenge = http_req("GET", f"{EDGE_LB}/api/auth/challenge")
    assert st == 200 and isinstance(challenge, dict) and challenge.get("publicKey"), (
        f"edge-lb -> frontend /api/auth/challenge failed: {st} {challenge}"
    )

    st, orgs = http_req("GET", f"{EDGE_LB}/gateway/api/auth/organizations")
    assert st == 200 and isinstance(orgs, (list, dict)), (
        f"edge-lb -> gateway -> iam /api/auth/organizations failed: {st} {orgs}"
    )

    # 验证容器内网跨服务代理：gateway -> lab & gateway -> scheduler (受保护接口返回 401/200 说明网关到后端内网路由正常，非 502/503)
    st_lab, _ = http_req("GET", f"{EDGE_LB}/gateway/api/labs/templates")
    assert st_lab in (200, 401, 403), f"gateway -> lab unexpected status: {st_lab}"
    st_sched, _ = http_req("GET", f"{EDGE_LB}/gateway/api/scheduler/queue/stats")
    assert st_sched in (200, 401, 403), f"gateway -> scheduler unexpected status: {st_sched}"
    print(
        f"[PASS] 5. 边缘负载均衡与内网业务链路通畅：edge-lb(:18080) -> frontend(/login 200 + SM2 challenge 200) + "
        f"gateway(UP) -> iam(/api/auth/organizations 200) + lab({st_lab}) + scheduler({st_sched})"
    )

    # 6. 基座在线诊断与日志拉取（抽查 iam 首副本）
    iam_container = next(
        (c for c in docker_ov.get("containers", []) if c.get("service") == "iam" and c.get("state") == "running"),
        None,
    )
    assert iam_container is not None, "No running iam container found"
    st, diag = http_req("GET", f"{CONSOLE_API}/api/v1/docker/containers/{iam_container['id']}/inspect", token=token)
    assert st == 200 and diag.get("running") is True and diag.get("oomKilled") is False, diag
    st, logs = http_req("GET", f"{CONSOLE_API}/api/v1/docker/containers/{iam_container['id']}/logs?tail=30", token=token)
    assert st == 200 and len(str(logs.get("logs", ""))) > 0, logs
    print(
        f"[PASS] 6. 基座容器诊断与实时日志拉取正常（目标 {iam_container['name']}，"
        f"health={diag.get('healthStatus')}，oomKilled=false）"
    )

    print("============================================================")
    print(" ALL 6 LIVE FULL-STACK ACCEPTANCE CHECKS PASSED!")
    print("============================================================")


if __name__ == "__main__":
    main()
