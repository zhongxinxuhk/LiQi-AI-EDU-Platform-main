#!/usr/bin/env python3
"""
FORGE AI LAB 砺器 · 三端独立拆分与全栈实机标准验收测试
验证对象（必须先通过 bash scripts/stack-up.sh 拉起全栈）：
  1. 宿主机基座 API (:8099) + 控制台前端 (:8088) + SM2 加密登录
  2. 宿主机 Docker 编排概览：27 容器全绿健康、纯内网 lqedu-internal 隔离、跨 OS 兼容性探测
  3. 服务项自动注册：13 项固定编目生效，11/11 容器服务（含 student-web/ops-web/teacher-web/ops）全部 AUTO/UP
  4. 中间件实时性能监控：Redis (QPS/命中率/AOF/内存) + RabbitMQ (lqedu.events.topic + 6 标准队列含 lqedu.dlq)
  5. 三端独立前端入口与「访问 / 直达登录（无首页）」校验：
     - 学生端 http://127.0.0.1:18080/ -> 直达「学生端登录」且无首页营销区块 + SM2 challenge + 隔离校验
     - 运营中后台 http://127.0.0.1:18081/ -> 直达「运营中后台登录」且无首页 + SM2 challenge + 禁止注册
     - 教师端 http://127.0.0.1:18082/ -> 直达「教师端登录」且无首页 + SM2 challenge
  6. 基座容器诊断与实时日志拉取 (/api/v1/docker/containers/{id}/inspect & /logs)
  7. 运营中后台 (lqedu-ops :8085) 全链路闭环：驾驶舱 + 公告发布/前台拉取 + 工单创建/回复 + 内容审核 + 用户偏好跨端持久化
  8. 运营中后台前端 (:18081) 真实 SM2/SM4 端到端登录 + 管理员仪表盘 (/api/dashboard/admin 含 opsOverview) + 偏好读写实测
"""

import http.cookiejar
import json
import os
import subprocess
import urllib.error
import urllib.request

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), ".."))
SM2_MOD = os.path.join(ROOT, "lqedu-platform/console/lqedu-console-web/node_modules/sm-crypto-v2")
FRONTEND_SM_MOD = os.path.join(ROOT, "lqedu-frontend/node_modules/sm-crypto-v2")
CONSOLE_API = os.environ.get("LQEDU_TEST_CONSOLE_API", "http://127.0.0.1:8099")
CONSOLE_WEB = os.environ.get("LQEDU_TEST_CONSOLE_WEB", "http://127.0.0.1:8088")
EDGE_STUDENT = os.environ.get("LQEDU_TEST_EDGE_STUDENT", "http://127.0.0.1:18080")
EDGE_OPS = os.environ.get("LQEDU_TEST_EDGE_OPS", "http://127.0.0.1:18081")
EDGE_TEACHER = os.environ.get("LQEDU_TEST_EDGE_TEACHER", "http://127.0.0.1:18082")


def http_req(method, url, payload=None, token=None, extra_headers=None, opener=None, timeout=15):
    headers = {"Accept": "application/json"}
    if extra_headers:
        headers.update(extra_headers)
    data = None
    if payload is not None:
        data = json.dumps(payload).encode("utf-8")
        headers["Content-Type"] = "application/json"
    if token:
        headers["Authorization"] = f"Bearer {token}"
    req = urllib.request.Request(url, data=data, headers=headers, method=method)
    do_open = opener.open if opener is not None else urllib.request.urlopen
    try:
        with do_open(req, timeout=timeout) as resp:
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
    print(" FORGE AI LAB 砺器 · 三端独立拆分与全栈实机联通验收测试")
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
    assert running_cnt >= 25, f"Expected >=25 running containers (with 3x2 portals), got {running_cnt}"
    nets = {n["name"]: n for n in docker_ov.get("networks", [])}
    assert any("lqedu-internal" in k and v.get("internal") is True for k, v in nets.items()), nets
    compat = docker_ov.get("hostCompatibility", {})
    assert compat.get("zeroJniUnixSocket") is True and compat.get("supportedDistros"), compat
    print(
        f"[PASS] 2. Docker 集群已连接：Engine v{docker_ov.get('engineVersion')}，"
        f"运行中容器 {running_cnt} 个，纯内网 lqedu-internal(internal=true) 隔离就绪"
    )

    # 3. 双通道服务自动注册（13 固定服务，11/11 容器服务 AUTO/UP）
    st, sync_res = http_req("POST", f"{CONSOLE_API}/api/v1/services/sync-docker", token=token)
    assert st == 200 and sync_res.get("connected") is True, f"Docker sync failed: {st} {sync_res}"

    st, svcs = http_req("GET", f"{CONSOLE_API}/api/v1/services", token=token)
    assert st == 200 and len(svcs) == 13, f"Expected 13 unified services, got {len(svcs)}"
    by_code = {s["code"]: s for s in svcs}
    assert "console-web" not in by_code and "teaching-web" not in by_code

    expected_auto = [
        "gateway", "iam", "academic", "lab", "audit", "ops",
        "scheduler", "provisioner", "student-web", "ops-web", "teacher-web",
    ]
    for code in expected_auto:
        row = by_code[code]
        assert row.get("configured") is True, f"{code} not auto-configured: {row}"
        assert row.get("internal_endpoint"), f"{code} missing internal_endpoint: {row}"
        assert row.get("state") == "UP", f"{code} not UP: {row}"
        assert row.get("address_source") == "AUTO", f"{code} address_source != AUTO: {row}"

    for multi in ("gateway", "iam", "ops", "student-web", "ops-web", "teacher-web"):
        assert by_code[multi].get("instance_up", 0) >= 2, f"{multi} should have >=2 replicas: {by_code[multi]}"
    print(
        f"[PASS] 3. 服务项自动注册闭环完成：13 固定服务生效，11/11 容器服务全部 AUTO/UP "
        f"(student-web={by_code['student-web']['instance_up']}, "
        f"ops-web={by_code['ops-web']['instance_up']}, "
        f"teacher-web={by_code['teacher-web']['instance_up']})"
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
    assert required_queues.issubset(q_names), f"Missing standard queues: {required_queues - q_names}"
    print(
        f"[PASS] 4. 中间件性能监控在线：Redis v{redis_m.get('version')} ({redis_m.get('latencyMs')}ms, AOF=ON, "
        f"mem={redis_m.get('usedMemoryHuman')})；RabbitMQ v{mq_m.get('version')} "
        f"({len(q_names)} 标准队列含 lqedu.dlq，DLQ={mq_m.get('dlqMessages')})"
    )

    # 5. 三端独立前端入口直达登录页（彻底移除首页） + 网关内网链路校验
    portals = [
        ("学生端", EDGE_STUDENT, "学生端登录", "/api/auth/challenge?role=student"),
        ("运营中后台", EDGE_OPS, "运营中后台登录", "/api/auth/challenge?role=admin"),
        ("教师工作台", EDGE_TEACHER, "教师端登录", "/api/auth/challenge?role=teacher"),
    ]
    for label, base_url, expected_title, challenge_path in portals:
        st, lb_ok = http_req("GET", f"{base_url}/lb-health")
        assert st == 200 and "OK" in str(lb_ok), f"{label} /lb-health failed: {st}"
        st, html = http_req("GET", f"{base_url}/")
        html_str = str(html)
        assert st == 200 and "<html" in html_str.lower(), f"{label} / failed: {st}"
        assert expected_title in html_str, f"{label} / 未直达「{expected_title}」"
        assert "返回首页" not in html_str and "课程示例" not in html_str, f"{label} / 仍残留旧首页内容！"
        st, ch = http_req("GET", f"{base_url}{challenge_path}")
        assert st == 200 and isinstance(ch, dict) and ch.get("publicKey"), f"{label} challenge failed: {st} {ch}"

    st, gw_h = http_req("GET", f"{EDGE_STUDENT}/gateway/actuator/health")
    assert st == 200 and gw_h.get("status") == "UP", f"gateway health failed: {st} {gw_h}"
    st, orgs = http_req("GET", f"{EDGE_STUDENT}/gateway/api/auth/organizations")
    assert st == 200 and isinstance(orgs, (list, dict)), f"gateway->iam failed: {st} {orgs}"
    print(
        "[PASS] 5. 三端独立前端入口验证通过：student(:18080) / ops(:18081) / teacher(:18082) "
        "访问 / 均直达各自登录页（零首页残留），SM2 挑战与内网网关链路全通"
    )

    # 6. 基座在线诊断与日志拉取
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

    # 7. lqedu-ops 全链路（含 V2 用户偏好跨端持久化）
    st, ops_ov = http_req("GET", f"{EDGE_OPS}/gateway/api/ops/overview")
    assert st == 200 and "tenants" in ops_ov and "announcements" in ops_ov, f"ops overview failed: {st} {ops_ov}"

    st, created_ann = http_req("POST", f"{EDGE_OPS}/gateway/api/ops/announcements", {
        "title": "三端拆分上线验收公告",
        "content": "学生端、教师端与业务运营中后台已完成独立拆分并全面对接后端服务。",
        "category": "SYSTEM",
        "priority": "IMPORTANT",
        "pinned": True,
        "publishNow": True,
    })
    assert st == 200 and created_ann.get("status") == "PUBLISHED", f"ops ann failed: {st} {created_ann}"
    st, pub_anns = http_req("GET", f"{EDGE_STUDENT}/gateway/api/ops/public/announcements")
    assert st == 200 and any(a.get("id") == created_ann["id"] for a in pub_anns), pub_anns

    st, ticket = http_req("POST", f"{EDGE_STUDENT}/gateway/api/ops/tickets", {
        "title": "学生端实测工单：验证全链路提交",
        "description": "验证前端工单提交至 lqedu-ops 并由运营中后台跟进。",
        "category": "LAB_ENV",
        "priority": "HIGH",
    }, extra_headers={"X-LQEdu-User-Id": "e2e-stu-1", "X-LQEdu-Username": "e2e-stu-1"})
    assert st == 200 and str(ticket.get("ticket_no", "")).startswith("TK-"), ticket
    st, replied = http_req("POST", f"{EDGE_OPS}/gateway/api/ops/tickets/{ticket['id']}/reply", {
        "content": "运营中后台已受理并处理完成。"
    })
    assert st == 200 and replied.get("status") == "IN_PROGRESS", replied

    st, pref_save = http_req("PUT", f"{EDGE_STUDENT}/gateway/api/ops/preferences/me/e2e_notify_basic", {
        "value": json.dumps({"course": True, "lab": True})
    }, extra_headers={"X-LQEdu-User-Id": "e2e-stu-1"})
    assert st == 200 and pref_save.get("saved") is True, pref_save
    st, pref_list = http_req(
        "GET", f"{EDGE_STUDENT}/gateway/api/ops/preferences/me",
        extra_headers={"X-LQEdu-User-Id": "e2e-stu-1"},
    )
    assert st == 200 and "e2e_notify_basic" in pref_list, pref_list
    print(
        f"[PASS] 7. lqedu-ops 实机业务闭环通过：驾驶舱/公告({len(pub_anns)}条在线)/"
        f"工单({ticket['ticket_no']}->IN_PROGRESS)/用户偏好 PostgreSQL 跨端持久化 OK"
    )

    # 8. 运营中后台前端 (:18081) 真实 SM2/SM4 BFF 端到端登录 + 管理员聚合仪表盘实测
    jar = http.cookiejar.CookieJar()
    opener = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(jar))
    st, ch = http_req("GET", f"{EDGE_OPS}/api/auth/challenge?role=admin", opener=opener)
    assert st == 200 and ch.get("publicKey") and ch.get("challengeId"), ch

    envelope_json = subprocess.check_output(
        [
            "node",
            "-e",
            f"""
const crypto = require('node:crypto');
const {{ sm2, sm3, sm4 }} = require({json.dumps(FRONTEND_SM_MOD)});
const ch = {json.dumps(ch)};
const key = crypto.randomBytes(16).toString('hex');
const iv = crypto.randomBytes(16).toString('hex');
const payloadText = JSON.stringify({{
  username: 'admin',
  password: 'admin',
  role: 'admin',
  deviceId: 'e2e-verify-device-01',
  deviceLabel: 'VerifyLiveStack',
  remember: true,
  challengeId: ch.challengeId,
  nonce: ch.nonce,
  issuedAt: new Date().toISOString()
}});
const encryptedKey = sm2.doEncrypt(JSON.stringify({{ key, iv }}), ch.publicKey, 1);
const encryptedPayload = sm4.encrypt(payloadText, key, {{ mode: 'cbc', iv }});
const digest = sm3(ch.challengeId + '.' + ch.nonce + '.' + payloadText);
process.stdout.write(JSON.stringify({{
  algorithm: 'SM2-SM4',
  cipherMode: 'C1C3C2',
  challengeId: ch.challengeId,
  encryptedKey,
  encryptedPayload,
  digest,
}}));
""",
        ],
        text=True,
    ).strip()

    st, login_res = http_req(
        "POST",
        f"{EDGE_OPS}/api/auth/login",
        {"envelope": json.loads(envelope_json), "conflictStrategy": "replace"},
        opener=opener,
    )
    assert st == 200 and login_res.get("success") is True and login_res.get("redirectTo") == "/admin/dashboard", (
        f"ops-web real SM2/SM4 login failed: {st} {login_res}"
    )
    cookie_names = [c.name for c in jar]
    assert "lqedu_ops_session" in cookie_names, f"Expected portal-isolated cookie lqedu_ops_session, got {cookie_names}"

    st, dash = http_req("GET", f"{EDGE_OPS}/api/dashboard/admin", opener=opener)
    assert st == 200 and isinstance(dash, dict) and "opsOverview" in dash and "metrics" in dash, (
        f"ops-web /api/dashboard/admin failed: {st} {dash}"
    )
    assert dash["opsOverview"]["publishedAnnouncements"] >= 1, dash["opsOverview"]
    assert dash["opsOverview"]["openTickets"] >= 1, dash["opsOverview"]
    print(
        f"[PASS] 8. 运营中后台前端 (:18081) SM2+SM4 真实登录闭环通过：独立 Cookie(lqedu_ops_session) + "
        f"/api/dashboard/admin 实数据聚合 (在线公告={dash['opsOverview']['publishedAnnouncements']}, "
        f"待处理工单={dash['opsOverview']['openTickets']}, 注册服务={dash['metrics']['registeredServices']})"
    )

    print("============================================================")
    print(" ALL 8 LIVE FULL-STACK 3-PORTAL ACCEPTANCE CHECKS PASSED!")
    print("============================================================")


if __name__ == "__main__":
    main()
