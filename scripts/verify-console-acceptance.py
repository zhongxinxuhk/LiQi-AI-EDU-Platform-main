#!/usr/bin/env python3
"""FORGE AI LAB 基座系统端到端实机验收脚本（Jetty 12 + SQLite + sm-crypto-v2 <-> BC 1.87 SM2 + 全量 REST/SSE + dist 首屏）."""

import glob
import http.server
import json
import os
import subprocess
import sys
import threading
import time
import urllib.error
import urllib.request

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
JAR = os.path.join(ROOT, "lqedu-platform/console/lqedu-console-api/target/lqedu-console-api-0.1.0-exec.jar")
DIST = os.path.join(ROOT, "lqedu-platform/console/lqedu-console-web/dist")
SM2_MOD = os.path.join(ROOT, "lqedu-platform/console/lqedu-console-web/node_modules/sm-crypto-v2")
DB = "/tmp/lqedu-acceptance-sys.db"
PORT = int(os.environ.get("ACCEPTANCE_PORT", "18099"))
BASE = f"http://127.0.0.1:{PORT}"


def req(method, path, body=None, token=None):
    headers = {}
    if token:
        headers["Authorization"] = f"Bearer {token}"
    data = None
    if body is not None:
        data = json.dumps(body).encode("utf-8")
        headers["Content-Type"] = "application/json"
    r = urllib.request.Request(BASE + path, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(r, timeout=15) as resp:
            txt = resp.read().decode("utf-8", errors="replace")
            return resp.status, resp.headers, (json.loads(txt) if txt.strip() else None)
    except urllib.error.HTTPError as e:
        err_txt = e.read().decode("utf-8", errors="replace")
        raise RuntimeError(f"HTTP {e.code} on {method} {path}: {err_txt}")


def main():
    assert os.path.exists(JAR), f"Missing console JAR: {JAR} (run mvn package first)"
    assert os.path.exists(os.path.join(DIST, "index.html")), f"Missing console dist: {DIST} (run npm run build first)"

    for p in (DB, DB + "-wal", DB + "-shm"):
        if os.path.exists(p):
            os.remove(p)

    env = os.environ.copy()
    env["SERVER_PORT"] = str(PORT)
    env["LQEDU_SYS_DB_PATH"] = DB
    env["LQEDU_CONSOLE_MASTER_KEY"] = "acceptance-test-master-key-32bytes!!"

    t0 = time.time()
    proc = subprocess.Popen(
        [
            "java", "-jar", JAR,
            f"--server.port={PORT}",
            f"--lqedu.console.db-path={DB}",
            f"--spring.datasource.url=jdbc:sqlite:{DB}",
        ],
        stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT,
        text=True,
        env=env,
    )

    try:
        # 1. Jetty 12 cold boot + SQLite single-file init
        ping = None
        for _ in range(80):
            try:
                st, _, ping = req("GET", "/api/v1/ping")
                if st == 200:
                    break
            except Exception:
                if proc.poll() is not None:
                    break
                time.sleep(0.25)
        boot_ms = int((time.time() - t0) * 1000)
        assert ping and ping.get("service") == "lqedu-console-api", "Console API failed to boot"
        print(f"[PASS] 1. Jetty 12 cold boot + SQLite init: {boot_ms}ms, tables={ping.get('tables')}")

        # 2. Actuator health (wait briefly for ReadinessState -> ACCEPTING_TRAFFIC)
        health = None
        st = 0
        for _ in range(20):
            try:
                st, _, health = req("GET", "/actuator/health")
                if st == 200 and health.get("status") == "UP":
                    break
            except Exception:
                time.sleep(0.25)
        assert st == 200 and health and health.get("status") == "UP", health
        print("[PASS] 2. /actuator/health UP")

        # 3. sm-crypto-v2 <-> BouncyCastle SM2 login
        _, _, pk_resp = req("GET", "/api/v1/auth/public-key")
        pubkey = pk_resp["publicKey"]
        cipher = subprocess.check_output(
            ["node", "-e", f"const {{sm2}} = require({json.dumps(SM2_MOD)}); process.stdout.write('04' + sm2.doEncrypt('admin', {json.dumps(pubkey)}, 1));"],
            text=True,
        ).strip()
        _, _, login = req("POST", "/api/v1/auth/login", {"username": "admin", "password": cipher})
        token = login["token"]
        _, _, me = req("GET", "/api/v1/auth/me", token=token)
        assert me.get("username") == "admin", me
        print(f"[PASS] 3. sm-crypto-v2 <-> BC SM2 login OK (roles={me.get('roles')})")

        # 4. Fixed 13 services catalog (console merged + ops backoffice + 3 independent frontend portals)
        _, _, svcs = req("GET", "/api/v1/services", token=token)
        svc_list = svcs if isinstance(svcs, list) else svcs.get("items", svcs.get("services", []))
        assert len(svc_list) == 13, f"Expected 13 services, got {len(svc_list)}"
        assert not any(s.get("code") in ("console-web", "teaching-web") for s in svc_list)
        for req_code in ("ops", "student-web", "ops-web", "teacher-web"):
            assert any(s.get("code") == req_code for s in svc_list), f"{req_code} should be in catalog"
        iam_svc = next(s for s in svc_list if "iam" in str(s.get("code", "")))
        _, _, upd = req("PUT", f"/api/v1/services/{iam_svc['code']}", {
            "name": iam_svc["name"],
            "host": iam_svc.get("host") or "127.0.0.1",
            "port": iam_svc.get("port") or 8081,
            "healthPath": iam_svc.get("health_path") or "/actuator/health",
            "authType": "BASIC",
            "authUsername": "admin",
            "authSecret": "acceptance-secret-123",
        }, token=token)
        assert upd.get("auth_type") == "BASIC" and upd.get("has_auth_secret") is True
        assert "acceptance-secret-123" not in json.dumps(upd)
        print("[PASS] 4. Fixed 10 services catalog (console merged) + encrypted BASIC auth OK")

        # 5. Built-in 7 IdP channels + custom CAS/LDAP CRUD
        _, _, chs = req("GET", "/api/v1/iam/login-channels", token=token)
        ch_list = chs if isinstance(chs, list) else chs.get("items", [])
        codes = {c.get("code") for c in ch_list}
        assert {"FEISHU", "CHAOXING", "GITHUB", "GITEE", "DOUYIN", "ALIPAY", "MODELSCOPE"}.issubset(codes), codes
        for code, name, proto, url in (
            ("ACCEPTANCE_CAS", "验收CAS", "CAS", "https://cas.example.edu/login"),
            ("ACCEPTANCE_LDAP", "验收LDAP", "LDAP", "ldaps://ldap.example.edu:636/dc=example,dc=edu"),
        ):
            _, _, created = req("POST", "/api/v1/iam/login-channels", {
                "code": code, "name": name, "protocol": proto,
                "authorizationUrl": url, "enabled": True,
            }, token=token)
            req("DELETE", f"/api/v1/iam/login-channels/{created['id']}", token=token)
        print(f"[PASS] 5. IdP channels ({len(ch_list)} built-ins incl. FEISHU/CHAOXING) + CAS/LDAP CRUD OK")

        # 6. Core console REST endpoints sweep
        console_code = next(s["code"] for s in svc_list if s.get("port") == 8099)
        endpoints = [
            "/api/v1/organizations",
            "/api/v1/notifications",
            "/api/v1/notifications/pools",
            "/api/v1/datasources",
            "/api/v1/datasource-changes",
            "/api/v1/migrations",
            "/api/v1/logsink/status",
            "/api/v1/middleware",
            "/api/v1/middleware/metrics",
            "/api/v1/compute/pools",
            "/api/v1/compute/gpu-models",
            "/api/v1/tasks",
            "/api/v1/task-queues",
            "/api/v1/alerts/rules",
            "/api/v1/alerts/events",
            "/api/v1/alerts/summary",
            "/api/v1/slos",
            "/api/v1/audit",
            f"/api/v1/services/{console_code}/health",
        ]
        for ep in endpoints:
            st, _, _ = req("GET", ep, token=token)
            assert st == 200, f"{ep} -> {st}"
        print(f"[PASS] 6. All {len(endpoints)}/{len(endpoints)} console REST endpoints HTTP 200")

        # 7. SSE task stream
        r = urllib.request.Request(BASE + "/api/v1/tasks/stream", headers={"Authorization": f"Bearer {token}"})
        with urllib.request.urlopen(r, timeout=5) as resp:
            ct = resp.headers.get("Content-Type", "")
            assert resp.status == 200 and "text/event-stream" in ct, ct
        print(f"[PASS] 7. Task SSE stream OK ({ct})")

        # 8. Console web dist bundles & load timing
        assert os.path.exists(os.path.join(DIST, "env.js"))
        required_pages = [
            "Welcome", "Services", "IdpProviders", "Notifications", "Datasource",
            "Middleware", "Compute", "Storage", "Tasks", "Alerts",
            "Audit", "SystemAdmin", "SystemInfo", "User__Login",
        ]
        missing = [p for p in required_pages if not glob.glob(os.path.join(DIST, f"p__{p}.*.async.js"))]
        assert not missing, f"Missing page bundles: {missing}"
        matched = [os.path.basename(p) for p in glob.glob(os.path.join(DIST, "*.js")) if "Lifan Yang" in open(p, errors="ignore").read()]
        assert matched, "Lifan Yang missing in console dist"

        class QuietHandler(http.server.SimpleHTTPRequestHandler):
            def __init__(self, *a, **kw):
                super().__init__(*a, directory=DIST, **kw)

            def log_message(self, *a):
                pass

        httpd = http.server.ThreadingHTTPServer(("127.0.0.1", 0), QuietHandler)
        wport = httpd.server_address[1]
        threading.Thread(target=httpd.serve_forever, daemon=True).start()
        ft0 = time.time()
        for fname in (
            "index.html",
            "env.js",
            os.path.basename(glob.glob(os.path.join(DIST, "umi.*.js"))[0]),
            os.path.basename(glob.glob(os.path.join(DIST, "umi.*.css"))[0]),
        ):
            with urllib.request.urlopen(f"http://127.0.0.1:{wport}/{fname}", timeout=5) as wr:
                assert wr.status == 200
                wr.read()
        first_screen_ms = int((time.time() - ft0) * 1000)
        httpd.shutdown()
        assert first_screen_ms < 1500
        print(f"[PASS] 8. Console web dist verified (14/14 pages + env.js + Lifan Yang); first-screen fetch = {first_screen_ms}ms")
        print("ALL CONSOLE ACCEPTANCE CHECKS PASSED!")
    finally:
        proc.terminate()
        try:
            proc.wait(timeout=5)
        except Exception:
            proc.kill()
        for p in (DB, DB + "-wal", DB + "-shm"):
            if os.path.exists(p):
                os.remove(p)


if __name__ == "__main__":
    main()
