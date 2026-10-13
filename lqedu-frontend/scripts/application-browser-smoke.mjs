/* Production Next.js + isolated HTTP fixture; never connects to the configured application database.
 * Run after npm run build. Install playwright separately, or set PLAYWRIGHT_MODULE to its module path.
 * Optional: BROWSER_EXECUTABLE, SMOKE_SCREENSHOT_DIR. Test credentials are generated per run.
 */
import http from "node:http";
import crypto from "node:crypto";
import path from "node:path";
import fs from "node:fs";
import assert from "node:assert/strict";
import { spawn } from "node:child_process";
import { fileURLToPath, pathToFileURL } from "node:url";
const { chromium } = await import(process.env.PLAYWRIGHT_MODULE
  ? pathToFileURL(path.join(process.env.PLAYWRIGHT_MODULE, "index.mjs")).href : "playwright");

const studentId = "11111111-1111-4111-8111-111111111111";
const adminId = "22222222-2222-4222-8222-222222222222";
const secret = crypto.randomBytes(48).toString("hex");
let application;
let creates = 0;
let reviews = 0;
let failList = false;
let conflict = false;
const listen = server => new Promise(resolve => server.listen(0, "127.0.0.1", () => resolve(server.address().port)));
const fixture = http.createServer(async (req, res) => {
  const url = new URL(req.url, "http://fixture");
  const send = (body, code = 200) => { res.writeHead(code, { "content-type": "application/json" }); res.end(JSON.stringify(body)); };
  let raw = "";
  for await (const chunk of req) raw += chunk;
  const body = raw ? JSON.parse(raw) : null;
  const role = req.headers.authorization === "Bearer smoke-admin" ? "admin" : "student";
  if (url.pathname.startsWith("/api/admin/iam/users/")) return send({
    userId: role === "admin" ? adminId : studentId, username: role, roles: [role], status: "ACTIVE",
    profile: { displayNameZh: role === "admin" ? "审批管理员" : "申请学生" },
  });
  if (url.pathname === `/api/admin/students/${studentId}/applications`) {
    if (req.method === "POST") {
      creates++;
      application = { id: crypto.randomUUID(), studentId, studentName: "申请学生", ...body,
        status: "PENDING", createdAt: new Date().toISOString(), reviewComment: null, reviewedAt: null };
      return send(application, 201);
    }
    return send({ studentId, applications: application ? [application] : [], notIntegrated: ["资源自动执行未接入"] });
  }
  if (application && url.pathname === `/api/admin/students/${studentId}/applications/${application.id}`) return send(application);
  if (url.pathname === "/api/admin/applications") {
    if (failList) return send({ message: "fixture unavailable" }, 503);
    const items = application && (!url.searchParams.get("status") || url.searchParams.get("status") === application.status) ? [application] : [];
    return send({ items, total: items.length, page: 1, pageSize: 20 });
  }
  if (application && url.pathname === `/api/admin/applications/${application.id}/review`) {
    if (conflict) { application.status = "REJECTED"; application.reviewComment = "其他管理员已处理"; application.reviewedAt = new Date().toISOString(); return send({ message: "申请已审批，请刷新查看最新结果。" }, 409); }
    reviews++; application.status = body.decision; application.reviewComment = body.comment; application.reviewedAt = new Date().toISOString();
    return send(application);
  }
  // Nonessential shell notification requests.
  return send({ items: [], total: 0, unreadCount: 0, notifications: [] });
});

function token(role) {
  const base64 = value => Buffer.from(JSON.stringify(value)).toString("base64url");
  const now = Math.floor(Date.now() / 1000);
  const header = base64({ alg: "HS256" });
  const payload = base64({ userId: role === "admin" ? adminId : studentId, role, roles: [role],
    expiresAt: new Date((now + 3600) * 1000).toISOString(), iat: now, exp: now + 3600,
    auth: { accessToken: `smoke-${role}`, refreshToken: "smoke-refresh" } });
  return `${header}.${payload}.${crypto.createHmac("sha256", secret).update(`${header}.${payload}`).digest("base64url")}`;
}

async function main() {
  const backendPort = await listen(fixture);
  const portProbe = http.createServer();
  const port = await listen(portProbe);
  await new Promise(resolve => portProbe.close(resolve));
  const base = `http://127.0.0.1:${port}`;
  const backend = `http://127.0.0.1:${backendPort}`;
  const cwd = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");
  const next = spawn(process.execPath, [path.join(cwd, "node_modules/next/dist/bin/next"), "start", "--hostname", "127.0.0.1", "--port", String(port)], {
    cwd, windowsHide: true, stdio: ["ignore", "pipe", "pipe"],
    env: { ...process.env, NODE_ENV: "production", SESSION_SECRET: secret, AUTH_SM2_SEED: secret,
      BACKEND_API_URL: backend, BACKEND_API_INTERNAL_URL: backend, BACKEND_API_PUBLIC_URL: backend,
      BACKEND_AUTH_MODE: "bearer", BACKEND_ADMIN_USERNAME: "smoke", BACKEND_ADMIN_PASSWORD: secret },
  });
  let serverOutput = "";
  next.stdout.on("data", chunk => { serverOutput += chunk; });
  next.stderr.on("data", chunk => { serverOutput += chunk; });
  let browser;
  try {
    for (let i = 0; i < 80; i++) {
      try { if ((await fetch(base, { signal: AbortSignal.timeout(1000) })).ok) break; } catch { /* startup */ }
      if (i === 79) throw new Error("Next startup failed: " + serverOutput.slice(-1500));
      await new Promise(resolve => setTimeout(resolve, 250));
    }
    browser = await chromium.launch({ headless: true, ...(process.env.BROWSER_EXECUTABLE ? { executablePath: process.env.BROWSER_EXECUTABLE } : {}) });
    const errors = [];
    async function context(role) {
      const ctx = await browser.newContext();
      await ctx.addCookies([{ name: "session", value: token(role), url: base, httpOnly: true, sameSite: "Lax" }]);
      const page = await ctx.newPage();
      page.on("pageerror", error => errors.push(error.message));
      return { ctx, page };
    }
    const { ctx: student, page: sp } = await context("student");
    const { page: ap } = await context("admin");
    await sp.goto(`${base}/student/applications`);
    await sp.getByText("暂无相关申请记录", { exact: true }).waitFor();
    await sp.getByRole("button", { name: "新建申请", exact: true }).click();
    await sp.getByLabel("申请标题", { exact: true }).fill("浏览器验收申请");
    await sp.getByLabel("申请说明", { exact: true }).fill("课程实验需要资源，请审批。");
    await sp.getByRole("button", { name: "提交申请", exact: true }).click();
    await sp.getByText("申请已提交，等待管理员审批。", { exact: true }).waitFor();
    assert.equal(creates, 1);
    assert.equal((await student.request.get(`${base}/api/admin/applications`)).status(), 403);
    await ap.goto(`${base}/admin/applications`);
    await ap.getByRole("button", { name: "审批", exact: true }).click();
    await ap.getByLabel("审批意见", { exact: true }).fill("同意申请，请联系管理员安排。");
    await ap.getByRole("button", { name: "确认审批", exact: true }).click();
    await ap.getByText("审批结果已保存。", { exact: true }).waitFor();
    assert.equal(reviews, 1);
    await sp.reload();
    await sp.getByRole("button", { name: "查看详情", exact: true }).click();
    await sp.getByText("同意申请，请联系管理员安排。", { exact: true }).waitFor();
    if (process.env.SMOKE_SCREENSHOT_DIR) {
      fs.mkdirSync(process.env.SMOKE_SCREENSHOT_DIR, { recursive: true });
      await sp.screenshot({ path: path.join(process.env.SMOKE_SCREENSHOT_DIR, "student-applications.png"), fullPage: true });
      await ap.screenshot({ path: path.join(process.env.SMOKE_SCREENSHOT_DIR, "admin-applications.png"), fullPage: true });
    }
    // An administrator with a stale pending row must receive a conflict and refresh, never claim success.
    application.status = "PENDING"; conflict = true;
    await ap.getByRole("button", { name: "刷新", exact: true }).click();
    await ap.getByRole("button", { name: "审批", exact: true }).click();
    await ap.getByLabel("审批意见", { exact: true }).fill("并发结论");
    await ap.getByRole("button", { name: "确认审批", exact: true }).click();
    await ap.getByText("该申请已被审批，列表已刷新，请查看最新结果。", { exact: true }).waitFor();
    failList = true;
    await ap.getByRole("button", { name: "刷新", exact: true }).click();
    await ap.getByRole("alert").waitFor();
    failList = false;
    await ap.getByRole("button", { name: "重试", exact: true }).click();
    await ap.getByText("暂无相关申请记录", { exact: true }).waitFor();
    assert.deepEqual(errors, []);
    console.log("PASS: create -> admin review -> student result; role denial; concurrent 409; list failure and retry; zero browser exceptions");
  } finally {
    if (browser) await browser.close();
    next.kill();
    fixture.close();
  }
}

main().catch(error => { console.error(error); fixture.close(); process.exitCode = 1; });
