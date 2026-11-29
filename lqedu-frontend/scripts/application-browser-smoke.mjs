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
const teacherId = "33333333-3333-4333-8333-333333333333";
const courseId = "44444444-4444-4444-8444-444444444444";
const courseName = "浏览器验收课程";
let exam, attempt, result, draft;
let examCreates = 0, examSubmits = 0, draftSaves = 0;
let failDraft = false;
const studentExam = () => ({ exam: exam.exam, serverNow: new Date().toISOString(), attempt: attempt ?? null, result: result ?? null,
  draft: attempt && !result ? draft : null,
  questions: attempt ? exam.questions.map(q => ({ id:q.id,type:q.type,stem:q.stem,options:q.options,score:q.score })) : [] });
const secret = crypto.randomBytes(48).toString("hex");
const loginPassword = crypto.randomBytes(24).toString("hex");
const challenges = new Map();
let passwordLogins = 0;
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
  if (url.pathname === "/api/admin/auth/challenges" && req.method === "POST") {
    challenges.set(body.challengeId, body);
    return send({}, 201);
  }
  const challengeMatch = /^\/api\/admin\/auth\/challenges\/([^/]+)\/consume$/.exec(url.pathname);
  if (challengeMatch) {
    const challenge = challenges.get(challengeMatch[1]);
    if (!challenge) return send({ message: "Challenge expired" }, 404);
    challenges.delete(challengeMatch[1]);
    return send({ nonce: challenge.nonce, role: challenge.role });
  }
  if (url.pathname === "/api/auth/password-login") {
    assert.equal(body.username, "smoke-student");
    assert.equal(body.password, loginPassword);
    assert.equal(body.purpose, "login");
    assert.ok(body.deviceId);
    passwordLogins++;
    return send({ userId: studentId, username: "smoke-student", roles: ["student"], status: "ACTIVE",
      authTokens: { accessToken: "smoke-student", refreshToken: "smoke-refresh" } });
  }
  if (url.pathname === "/api/admin/auth/session-guard") return send({ ok: true });
  const role = req.headers.authorization === "Bearer smoke-admin" ? "admin" : req.headers.authorization === "Bearer smoke-teacher" ? "teacher" : "student";
  if (url.pathname.startsWith("/api/admin/iam/users/")) return send({
    userId: role === "admin" ? adminId : role === "teacher" ? teacherId : studentId, username: role, roles: [role], status: "ACTIVE",
    profile: { displayNameZh: role === "admin" ? "审批管理员" : "申请学生" },
  });
  if (url.pathname === `/api/admin/teachers/${teacherId}/courses`) return send([{ id: courseId, name: courseName }]);
  const graded = result?.status === "GRADED";
  const examAverage = graded ? 100 * result.score / exam.exam.totalScore : null;
  if (url.pathname === `/api/admin/teachers/${teacherId}/courses/${courseId}/gradebook`) {
    return send({ courseId, courseName, totalAssignments: 1, rows: [{
      studentId, studentName: "申请学生", username: "smoke-student", submissionCount: 1, gradedCount: 1,
      missingCount: 0, averageScore: 72, examGradedCount: graded ? 1 : 0, examAverageScore: examAverage,
    }] });
  }
  if (url.pathname === `/api/admin/students/${studentId}/profile/summary`) {
    return send({
      score: { averageScore: 72, gradedCourseCount: 1, enrolledCourseCount: 1, submissionCount: 1,
        gradedSubmissionCount: 1, pendingSubmissionCount: 0, examGradedCount: graded ? 1 : 0, examAverageScore: examAverage },
      grades: [{ courseId, courseName, submittedCount: 1, gradedCount: 1, averageScore: 72 }],
      examGrades: graded ? [{ courseId, courseName, gradedCount: 1, averageScore: examAverage }] : [],
      events: [], notIntegrated: [],
    });
  }
  if (graded && url.pathname === `/api/admin/students/${studentId}/notifications/${result.id}`) {
    return send({ id: result.id, type: "GRADE", senderId: null, title: "考试成绩已发布",
      link: `/student/exam/${exam.exam.id}`, unread: false });
  }
  if (url.pathname === "/api/admin/teacher-exams") {
    if (req.method === "POST") {
      examCreates++;
      exam = { exam: { ...body, id: crypto.randomUUID(), status: "DRAFT", totalScore: body.questions.reduce((sum,q)=>sum+q.score,0) },
        questions: body.questions.map(q=>({...q,id:crypto.randomUUID()})), submissions: [] };
      return send(exam,201);
    }
    return send(exam ? [exam.exam] : []);
  }
  if (exam && url.pathname === `/api/admin/teacher-exams/${exam.exam.id}/publish`) { exam.exam.status="PUBLISHED";return send(exam); }
  if (exam && url.pathname === `/api/admin/teacher-exams/${exam.exam.id}`) return send(exam);
  if (exam && url.pathname === `/api/admin/teacher-exams/${exam.exam.id}/submissions/${studentId}/review`) {
    assert.deepEqual(body,{scores:[{questionId:exam.questions[1].id,score:6.25}]});
    result.status="GRADED";result.score=16.25;result.answers[1].score=6.25;
    exam.submissions[0].status="GRADED";exam.submissions[0].score=16.25;
    return send({exam:exam.exam,studentId,questions:exam.questions,result});
  }
  if (exam && url.pathname === `/api/admin/teacher-exams/${exam.exam.id}/submissions/${studentId}`) return send({exam:exam.exam,studentId,questions:exam.questions,result});
  if (exam && url.pathname === `/api/admin/students/${studentId}/exams/${exam.exam.id}/start`) {
    attempt ??= { startedAt: new Date().toISOString(), deadlineAt: new Date(Date.now()+3600000).toISOString(),autoSubmitEnabled:true };
    draft ??= {revision:0,savedAt:null,answers:[]};return send(studentExam());
  }
  if (exam && url.pathname === `/api/admin/students/${studentId}/exams/${exam.exam.id}/draft`) {
    assert.equal(req.method,"PUT");
    if (failDraft) return send({message:"fixture unavailable"},503);
    if (result || body.revision!==draft.revision || Date.now()>=Date.parse(attempt.deadlineAt)) return send({message:"答案版本已变化或已到时"},409);
    draftSaves++;attempt.autoSubmitEnabled=true;
    draft={revision:draft.revision+1,savedAt:new Date().toISOString(),answers:body.answers};return send(draft);
  }
  if (exam && url.pathname === `/api/admin/students/${studentId}/exams/${exam.exam.id}/submissions`) {
    examSubmits++;
    if (result || body.revision!==draft.revision || Date.now()>=Date.parse(attempt.deadlineAt)) return send({message:"答案版本已变化或已到时"},409);
    assert.deepEqual(body.answers.map(a=>a.answer),[["0"],["人工评阅测试答案"]]);
    result={id:crypto.randomUUID(),status:"PENDING_REVIEW",score:null,submissionSource:"MANUAL",submittedAt:new Date().toISOString(),answers:body.answers.map((a,i)=>({...a,score:i===0?10:null}))};
    exam.submissions=[{studentId,studentName:"申请学生",status:result.status,score:null,submittedAt:result.submittedAt}];return send(studentExam());
  }
  if (exam && url.pathname === `/api/admin/students/${studentId}/exams/${exam.exam.id}`) return send(studentExam());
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
  const payload = base64({ userId: role === "admin" ? adminId : role === "teacher" ? teacherId : studentId, role, roles: [role],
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
      if (role !== "student") await ctx.addCookies([{ name: "session", value: token(role), url: base, httpOnly: true, sameSite: "Lax" }]);
      const page = await ctx.newPage();
      page.on("pageerror", error => errors.push(error.message));
      return { ctx, page };
    }
    const { ctx: student, page: sp } = await context("student");
    const { page: ap } = await context("admin");
    // Exercise the shipped browser bundle, real SM2/SM4 envelope and Next login BFF.
    // Only Java identity/challenge persistence is replaced by the fixture above.
    await sp.goto(`${base}/login`);
    await sp.getByTitle("账号密码", { exact: true }).click();
    await sp.locator('input[autocomplete="username"]').fill("smoke-student");
    await sp.locator('input[autocomplete="current-password"]').fill(loginPassword);
    await sp.getByRole("checkbox").first().check();
    const loginResponse = sp.waitForResponse(response => response.url() === `${base}/api/auth/login` && response.request().method() === "POST");
    await sp.locator('button[type="submit"]').click();
    const login = await loginResponse;
    assert.equal(login.status(), 200);
    assert.equal((await login.json()).success, true);
    await sp.waitForURL(/\/student(?:\/|$)/);
    assert.equal(passwordLogins, 1);
    assert.equal(challenges.size, 0);
    assert.ok((await student.cookies()).some(cookie => cookie.name === "session" && cookie.httpOnly));
    await sp.goto(`${base}/student/applications`);
    await sp.getByText("暂无相关申请记录", { exact: true }).waitFor();
    await sp.getByRole("button", { name: "新建申请", exact: true }).click();
    await sp.getByLabel("申请标题", { exact: true }).fill("浏览器验收申请");
    await sp.getByLabel("申请说明", { exact: true }).fill("课程实验需要资源，请审批。");
    await sp.getByRole("button", { name: "提交申请", exact: true }).click();
    await sp.getByText("申请已提交，等待管理员审批。", { exact: true }).waitFor();
    assert.equal(creates, 1);
    // Send the browser's Secure session cookie on loopback using browser fetch.
    assert.equal(await sp.evaluate(async () => (await fetch("/api/admin/applications")).status), 403);
    await ap.goto(`${base}/admin/applications`);
    await ap.getByRole("button", { name: "审批", exact: true }).click();
    await ap.getByLabel("审批意见", { exact: true }).fill("同意申请，请联系管理员安排。");
    await ap.getByRole("button", { name: "确认审批", exact: true }).click();
    await ap.getByText("审批结果已保存。", { exact: true }).waitFor();
    assert.equal(reviews, 1);
    await ap.locator(".ant-drawer-close").click();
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
    // 非精确名匹配：antd 的 Button 在 loading 时会插入 aria-label="loading" 的图标，
    // 会把可访问名变成「loading 刷新」，精确匹配在某些时序下会落空。
    await ap.getByRole("button", { name: "刷新" }).click();
    await ap.getByRole("button", { name: "审批", exact: true }).click();
    await ap.getByLabel("审批意见", { exact: true }).fill("并发结论");
    await ap.getByRole("button", { name: "确认审批", exact: true }).click();
    await ap.getByText("该申请已被审批，列表已刷新，请查看最新结果。", { exact: true }).waitFor();
    await ap.getByRole("dialog").waitFor({state:"hidden"});
    failList = true;
    await ap.getByRole("button", { name: "刷新" }).click();
    await ap.locator(".ant-alert-error").waitFor();
    failList = false;
    await ap.getByRole("button", { name: "重试", exact: true }).click();
    await ap.getByText("暂无相关申请记录", { exact: true }).waitFor();
    const { page: tp } = await context("teacher");
    await tp.goto(`${base}/teacher/exams`);
    await tp.getByRole("button", { name: "新建考试", exact: true }).click();
    await tp.getByLabel("课程", { exact: true }).click();
    await tp.getByText("浏览器验收课程", { exact: true }).click();
    await tp.getByLabel("考试标题", { exact: true }).fill("Ant Design 考试验收");
    const localTime = value => { const date=new Date(value);return new Date(date.getTime()-date.getTimezoneOffset()*60000).toISOString().slice(0,16); };
    await tp.getByLabel("开始时间", { exact: true }).fill(localTime(Date.now()-60000));
    await tp.getByLabel("结束时间", { exact: true }).fill(localTime(Date.now()+7200000));
    await tp.getByLabel("题干", { exact: true }).fill("选择正确答案");
    await tp.getByLabel("选项（每行一项，至少两项）", { exact: true }).fill("正确选项\n错误选项");
    await tp.getByLabel("正确选项序号（从 1 开始，多选以英文逗号分隔）", { exact: true }).fill("1");
    await tp.getByRole("button", {name:"添加题目",exact:true}).click();
    await tp.getByLabel("题型", {exact:true}).last().click();
    await tp.getByText("主观题（待评分）",{exact:true}).last().click();
    await tp.getByLabel("题干",{exact:true}).last().fill("请解释你的解题思路");
    await tp.getByRole("button", { name: "保存草稿", exact: true }).click();
    await tp.getByRole("button", { name: "确认发布（试卷将锁定）", exact: true }).click();
    await tp.getByRole("dialog").getByText("考试已发布。", { exact: true }).waitFor();
    assert.equal(examCreates,1);
    await sp.goto(`${base}/student/exam/${exam.exam.id}`);
    assert.equal(await sp.getByRole("radio").count(),0);
    await sp.getByRole("button", { name: "开始考试", exact: true }).click();
    await sp.getByRole("radio", { name: "1. 正确选项", exact: true }).check();
    await sp.getByLabel("作答内容",{exact:true}).fill("人工评阅测试答案");
    await sp.getByText("答案已保存",{exact:true}).waitFor();
    assert.ok(draftSaves>0);
    const originalDeadline=attempt.deadlineAt;
    await sp.reload();
    await sp.getByText("答案已保存",{exact:true}).waitFor();
    assert.equal(await sp.getByLabel("作答内容",{exact:true}).inputValue(),"人工评阅测试答案");
    assert.equal(await sp.getByRole("radio",{name:"1. 正确选项",exact:true}).isChecked(),true);
    assert.equal(attempt.deadlineAt,originalDeadline);
    // A save outage retains input; reconnect/retry persists the same text.
    failDraft=true;
    await sp.getByLabel("作答内容",{exact:true}).fill("断网期间的新答案");
    await sp.getByText("答案尚未保存成功，请保持页面打开。恢复连接后会自动重试。",{exact:true}).waitFor();
    assert.equal(await sp.getByLabel("作答内容",{exact:true}).inputValue(),"断网期间的新答案");
    assert.equal(draft.answers[1].answer[0],"人工评阅测试答案");
    failDraft=false;
    await sp.getByRole("button",{name:"立即重试保存",exact:true}).click();
    await sp.getByText("答案已保存",{exact:true}).waitFor();
    assert.equal(draft.answers[1].answer[0],"断网期间的新答案");
    // Simulate response loss after the BFF has committed, while keeping the actual HTTP write.
    let loseResponse=true;
    await sp.route("**/api/student/exams/*/draft",async route=>{
      const response=await route.fetch();
      if(loseResponse) {loseResponse=false;await route.abort("failed");}
      else await route.fulfill({response});
    });
    await sp.getByLabel("作答内容",{exact:true}).fill("响应丢失但服务端已保存");
    await sp.getByText("答案已保存",{exact:true}).waitFor();
    assert.equal(draft.answers[1].answer[0],"响应丢失但服务端已保存");
    await sp.unroute("**/api/student/exams/*/draft");
    // Acknowledging an older in-flight save must not erase edits typed during that request.
    let releaseSave, receivedSave;
    const heldSave=new Promise(resolve=>{releaseSave=resolve;});
    const saveReceived=new Promise(resolve=>{receivedSave=resolve;});
    let holdOnce=true;
    await sp.route("**/api/student/exams/*/draft",async route=>{
      const response=await route.fetch();
      if(holdOnce) {holdOnce=false;receivedSave();await heldSave;}
      await route.fulfill({response});
    });
    await sp.getByLabel("作答内容",{exact:true}).fill("保存中的旧内容");
    await saveReceived;
    await sp.getByLabel("作答内容",{exact:true}).fill("保存期间继续编辑的内容");
    releaseSave();
    await sp.getByText("答案已保存",{exact:true}).waitFor();
    assert.equal(await sp.getByLabel("作答内容",{exact:true}).inputValue(),"保存期间继续编辑的内容");
    assert.equal(draft.answers[1].answer[0],"保存期间继续编辑的内容");
    await sp.unroute("**/api/student/exams/*/draft");
    // Two genuine pages share an account; stale tab cannot overwrite the newer draft.
    const other=await student.newPage();
    other.on("pageerror",error=>errors.push(error.message));
    await other.goto(`${base}/student/exam/${exam.exam.id}`);
    await other.getByText("答案已保存",{exact:true}).waitFor();
    await sp.getByLabel("作答内容",{exact:true}).fill("主页面的新答案");
    await sp.getByText("答案已保存",{exact:true}).waitFor();
    await other.getByLabel("作答内容",{exact:true}).fill("过期页面的答案");
    await other.getByRole("button",{name:"读取服务端答案",exact:true}).waitFor();
    assert.equal(await other.getByRole("button",{name:"确认交卷（不可修改）",exact:true}).isDisabled(),true);
    assert.equal(draft.answers[1].answer[0],"主页面的新答案");
    await other.getByRole("button",{name:"读取服务端答案",exact:true}).click();
    await other.getByText("答案已保存",{exact:true}).waitFor();
    assert.equal(await other.getByLabel("作答内容",{exact:true}).inputValue(),"主页面的新答案");
    await other.close();
    await sp.getByLabel("作答内容",{exact:true}).fill("人工评阅测试答案");
    await sp.getByText("答案已保存",{exact:true}).waitFor();
    await sp.getByRole("button", { name: "确认交卷（不可修改）", exact: true }).click();
    await sp.getByText("已交卷", { exact: true }).waitFor();
    assert.equal(examSubmits,1);
    await sp.reload();
    await sp.getByText("已交卷", { exact: true }).waitFor();
    await tp.locator(".ant-drawer-close:visible").click();
    await tp.getByRole("button", { name: "查看试卷与成绩", exact: true }).click();
    await tp.getByRole("cell", { name: "申请学生", exact: true }).waitFor();
    await tp.getByRole("button",{name:"查看答卷与评阅",exact:true}).click();
    await tp.getByLabel("人工得分（满分 10）",{exact:true}).fill("6.25");
    await tp.getByRole("button",{name:"确认评分并发布成绩",exact:true}).click();
    await tp.getByText("成绩已发布。",{exact:true}).waitFor();
    await sp.reload();
    await sp.getByText("分数: 16.25 / 20",{exact:true}).waitFor();
    if(process.env.SMOKE_SCREENSHOT_DIR) await tp.screenshot({path:path.join(process.env.SMOKE_SCREENSHOT_DIR,"teacher-review.png"),fullPage:true});
    await tp.locator(".ant-drawer-close:visible").last().click();
    await tp.getByRole("dialog",{name:"查看答卷与评阅",exact:true}).waitFor({state:"hidden"});
    if(process.env.SMOKE_SCREENSHOT_DIR) {
      await tp.waitForTimeout(350);
      await tp.screenshot({path:path.join(process.env.SMOKE_SCREENSHOT_DIR,"teacher-exams.png"),fullPage:true});
      await sp.screenshot({path:path.join(process.env.SMOKE_SCREENSHOT_DIR,"student-exam.png"),fullPage:true});
    }
    await tp.locator(".ant-drawer-close:visible").click();
    const courseGradebook = await tp.context().newPage();
    await courseGradebook.goto(`${base}/teacher/monitor`);
    const gradeRow = courseGradebook.getByRole("row").filter({ hasText: "smoke-student" });
    await gradeRow.getByRole("cell", { name: "72", exact: true }).waitFor();
    await gradeRow.getByRole("cell", { name: "81.25", exact: true }).waitFor();
    await courseGradebook.close();
    await sp.goto(`${base}/student/profile`);
    await sp.getByRole("tabpanel").getByText("72", { exact: true }).waitFor();
    await sp.getByRole("tab", { name: "考试成绩", exact: true }).click();
    await sp.getByRole("tabpanel").getByText("81.25", { exact: true }).waitFor();
    await sp.goto(`${base}/student/notifications/${result.id}`);
    await sp.getByRole("link", { name: "查看本次考试成绩" }).click();
    await sp.waitForURL(`${base}/student/exam/${exam.exam.id}`);
    await sp.getByText("分数: 16.25 / 20", { exact: true }).waitFor();
    // Shared Ant Dropdown and Drawer adapters must preserve header account actions.
    await sp.locator("header").getByRole("button", { name: /申请学生/ }).click();
    if(process.env.SMOKE_SCREENSHOT_DIR) await sp.screenshot({path:path.join(process.env.SMOKE_SCREENSHOT_DIR,"account-menu.png"),fullPage:true});
    await sp.getByRole("menuitem", { name: /切换.*角色/ }).click();
    await sp.getByRole("dialog").waitFor();
    await sp.keyboard.press("Escape");
    await sp.getByRole("dialog").waitFor({state:"hidden"});
    for(const [name,page] of [["admin",ap],["teacher",tp],["student",sp]]) {
      await page.setViewportSize({width:390,height:844});
      await page.waitForTimeout(400);
      assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1),true,`${name} mobile overflow`);
      if(process.env.SMOKE_SCREENSHOT_DIR) await page.screenshot({path:path.join(process.env.SMOKE_SCREENSHOT_DIR,`${name}-mobile.png`),fullPage:true});
    }
    // Isolated fixture publishes a timeout result asynchronously; browser must stop editing and poll it.
    // Actual no-browser processing, deadline checks and scoring are covered by ExamWorkflowDbIT.
    exam={...exam,exam:{...exam.exam,id:crypto.randomUUID()},submissions:[]};result=undefined;
    attempt={startedAt:new Date().toISOString(),deadlineAt:new Date(Date.now()+6000).toISOString(),autoSubmitEnabled:true};
    draft={revision:1,savedAt:new Date().toISOString(),answers:exam.questions.map((q,i)=>({questionId:q.id,answer:[i===0?"0":"已保存的到时答案"]}))};
    failDraft=true;
    const timeoutResult=setTimeout(()=>{
      result={id:crypto.randomUUID(),status:"PENDING_REVIEW",score:null,submissionSource:"TIMEOUT",submittedAt:attempt.deadlineAt,
        answers:draft.answers.map((a,i)=>({...a,score:i===0?10:null}))};
    },6500);
    try {
      await sp.goto(`${base}/student/exam/${exam.exam.id}`);
      await sp.getByLabel("作答内容",{exact:true}).fill("截止前未保存的修改");
      await sp.getByText("答案尚未保存成功，请保持页面打开。恢复连接后会自动重试。",{exact:true}).waitFor();
      await sp.getByText("已由服务端到时自动收卷",{exact:true}).waitFor();
      assert.equal(await sp.getByLabel("作答内容",{exact:true}).inputValue(),"已保存的到时答案");
      assert.equal(await sp.getByLabel("作答内容",{exact:true}).isDisabled(),true);
      assert.equal(examSubmits,1,"browser must not POST late local answers");
      assert.equal(await sp.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1),true,"exam status mobile overflow");
      if(process.env.SMOKE_SCREENSHOT_DIR) await sp.screenshot({path:path.join(process.env.SMOKE_SCREENSHOT_DIR,"student-timeout.png"),fullPage:true});
    } finally {clearTimeout(timeoutResult);failDraft=false;}
    exam={...exam,exam:{...exam.exam,id:crypto.randomUUID()},submissions:[]};result=undefined;
    attempt={startedAt:new Date(Date.now()-3600000).toISOString(),deadlineAt:new Date(Date.now()-60000).toISOString(),autoSubmitEnabled:false};
    draft={revision:0,savedAt:null,answers:[]};
    await sp.goto(`${base}/student/exam/${exam.exam.id}`);
    await sp.getByText("本次历史考试已截止，且未启用答案保存与到时收卷。系统不会补交空卷，请联系教师核实。",{exact:true}).waitFor();
    assert.equal(await sp.getByRole("button",{name:"确认交卷（不可修改）",exact:true}).isDisabled(),true);
    assert.deepEqual(errors, []);
    console.log("PASS: encrypted browser login and session; application workflow; exam create/publish/draft/reload/retry/lost-response/in-flight-edits/multi-tab/submit/review/timeout/legacy; three mobile layouts; zero browser exceptions");
  } finally {
    if (browser) await browser.close();
    next.kill();
    fixture.close();
  }
}

main().catch(error => { console.error(error); fixture.close(); process.exitCode = 1; });
