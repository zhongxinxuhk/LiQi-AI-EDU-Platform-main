#!/usr/bin/env python3
"""FORGE AI LAB 全栈端到端上线前验收脚本：
1. 版本一致性校验（VERSION / pom.xml / package.json）
2. 基座系统全量实机验收（Jetty 12 + SQLite + sm-crypto-v2 <-> BC 1.87 SM2 + 18 REST + SSE + dist）
3. 教学前端 Next.js Standalone 实机冷启动 + 公开路由 200 + 受保护页面/BFF 鉴权拦截校验
4. Docker Compose 编排模板语法校验（infra + full）
5. 宝塔一键发布归集包校验（package-baota-release.sh）
"""

import json
import os
import subprocess
import sys
import time
import urllib.error
import urllib.request

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
STANDALONE_DIR = os.path.join(ROOT, "lqedu-frontend", ".next", "standalone")
FRONTEND_PORT = int(os.environ.get("E2E_FRONTEND_PORT", "13000"))
FRONTEND_BASE = f"http://127.0.0.1:{FRONTEND_PORT}"


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


NO_REDIRECT_OPENER = urllib.request.build_opener(urllib.request.ProxyHandler({}), NoRedirect())


def http_status(url: str) -> int:
    req = urllib.request.Request(url, method="GET")
    try:
        with NO_REDIRECT_OPENER.open(req, timeout=5) as resp:
            return resp.status
    except urllib.error.HTTPError as e:
        return e.code


def run_step(title: str, cmd: list[str], cwd: str = ROOT):
    print(f"\n[STAGE] {title}", flush=True)
    t0 = time.time()
    res = subprocess.run(cmd, cwd=cwd, text=True, capture_output=True)
    dt = time.time() - t0
    if res.returncode != 0:
        print(res.stdout, flush=True)
        print(res.stderr, file=sys.stderr, flush=True)
        raise RuntimeError(f"Stage failed ({res.returncode}): {title}")
    print(f"  -> PASS ({dt:.2f}s)", flush=True)
    return res.stdout


def verify_frontend_standalone():
    print("\n[STAGE] 3/5 教学前端 Next.js Standalone 实机启动与路由/鉴权验收", flush=True)
    server_js = os.path.join(STANDALONE_DIR, "server.js")
    assert os.path.exists(server_js), f"Missing standalone server.js: {server_js}"
    assert os.path.exists(os.path.join(STANDALONE_DIR, "runtime-config.json")), "Missing standalone runtime-config.json"

    env = os.environ.copy()
    env["PORT"] = str(FRONTEND_PORT)
    env["HOSTNAME"] = "127.0.0.1"
    env["NODE_ENV"] = "production"

    log_path = "/tmp/lqedu-e2e-frontend.log"
    t0 = time.time()
    log_file = open(log_path, "w+", encoding="utf-8")
    proc = subprocess.Popen(
        ["node", "server.js"],
        cwd=STANDALONE_DIR,
        env=env,
        stdout=log_file,
        stderr=subprocess.STDOUT,
        text=True,
    )
    try:
        ready = False
        for _ in range(50):
            try:
                if http_status(f"{FRONTEND_BASE}/login") == 200:
                    ready = True
                    break
            except Exception:
                if proc.poll() is not None:
                    break
                time.sleep(0.2)
        if not ready:
            log_file.flush()
            log_file.seek(0)
            raise RuntimeError(f"Frontend standalone failed to start:\n{log_file.read()}")

        boot_ms = int((time.time() - t0) * 1000)

        public_routes = ["/", "/login", "/login/register", "/forbidden"]
        for route in public_routes:
            st = http_status(f"{FRONTEND_BASE}{route}")
            assert st == 200, f"Expected 200 on public route {route}, got {st}"

        legacy_login_redirects = ["/login/admin", "/login/teacher"]
        for route in legacy_login_redirects:
            st = http_status(f"{FRONTEND_BASE}{route}")
            assert st in (200, 302, 307, 308), f"Unexpected status on {route}: {st}"

        protected_pages = [
            "/onboarding",
            "/student/dashboard",
            "/student/courses",
            "/student/notifications",
            "/student/exam",
            "/student/apps",
            "/student/schedule",
            "/student/applications",
            "/student/ai",
            "/student/competition",
            "/student/profile",
            "/student/settings",
            "/teacher/dashboard",
            "/teacher/courses",
            "/teacher/experiments",
            "/teacher/grading",
            "/teacher/monitor",
            "/teacher/ai-tools",
            "/admin/dashboard",
            "/admin/users/roles",
            "/admin/security/compliance",
            "/admin/resources/compute",
            "/admin/monitoring",
            "/admin/settings",
        ]
        for route in protected_pages:
            st = http_status(f"{FRONTEND_BASE}{route}")
            assert st in (302, 303, 307, 308), f"Expected auth redirect on {route}, got {st}"

        protected_apis = [
            "/api/dashboard/student",
            "/api/dashboard/teacher",
            "/api/dashboard/admin",
            "/api/student/notifications",
            "/api/auth/audit/logs",
        ]
        for route in protected_apis:
            st = http_status(f"{FRONTEND_BASE}{route}")
            assert st in (401, 403), f"Expected 401/403 on unauthenticated API {route}, got {st}"

        print(
            f"  -> PASS (cold boot {boot_ms}ms, {len(public_routes)} public HTTP 200, "
            f"{len(protected_pages)} protected pages guarded, {len(protected_apis)} BFF APIs guarded)"
        )
    finally:
        proc.terminate()
        try:
            proc.wait(timeout=5)
        except subprocess.TimeoutExpired:
            proc.kill()
        log_file.close()


def main():
    run_step("1/5 全仓版本号一致性校验", ["bash", "scripts/check-version-consistency.sh"])
    run_step("2/5 基座控制面全量实机验收 (Jetty 12 + SQLite + SM2 + SSE + dist)", ["python3", "scripts/verify-console-acceptance.py"])
    verify_frontend_standalone()
    run_step(
        "4/5 Docker Compose 生产编排配置校验 (infra + full + ha + host-console)",
        [
            "bash",
            "-c",
            "docker compose -f deploy/docker-compose.infra.yml config -q && docker compose -f deploy/docker-compose.full.yml config -q && docker compose -f deploy/docker-compose.ha.yml config -q && docker compose -f deploy/docker-compose.host-console.yml config -q",
        ],
    )
    run_step("5/5 宝塔全量发布包归集校验", ["bash", "deploy/package-baota-release.sh"])

    version = open(
        os.path.join(ROOT, "lqedu-platform", "console", "lqedu-console-api", "Version"),
        encoding="utf-8",
    ).read().strip()
    manifest_path = os.path.join(ROOT, "deploy", "dist-release", f"forge-ai-lab-baota-{version}", "RELEASE_MANIFEST.json")
    with open(manifest_path, encoding="utf-8") as f:
        manifest = json.load(f)
    assert manifest["backendJarCount"] == 9, f"Expected 9 backend JARs in Baota release bundle, got {manifest}"

    print("\nALL 5 FULL-STACK E2E ACCEPTANCE STAGES PASSED!")
    print(json.dumps(manifest, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
