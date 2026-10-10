import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { getTranslations } from "@/lib/static-translations";

/**
 * BFF「上游 2xx 但形状不符」契约测试（BFF 全路由冒烟遗留 5 条收口）。
 *
 * <p>遗留背景：上游返回 200 但 body 形状不符契约时，这 5 条路由在下游解引用处
 * （`.filter` / `.map` / `identity.roles.includes(...)`）抛 TypeError，被 withBff
 * 兜底成 500「内部错误」—— 把<b>上游契约漂移</b>误报成<b>BFF 自身缺陷</b>。
 * 本批改为显式形状校验：不符 → BackendShapeError → 502（上游故障）；
 * 既不得静默返回空数组（造假数据），也不得把内部细节透给客户端。
 *
 * <p>检测轮补齐（2026-10-09）：同类「裸解引用」漏网 3 处 —— `me/password`（null 身份体
 * 炸 500）、`current-user`（坏身份穿透布局层炸 500）、OAuth 回调（形状不符的身份落成
 * 坏会话）—— 一并按同一模式收口。
 */

const { getSessionMock, createSessionMock, cookiesGetMock } = vi.hoisted(() => ({
  getSessionMock: vi.fn(),
  createSessionMock: vi.fn(() => Promise.resolve()),
  cookiesGetMock: vi.fn(),
}));

vi.hoisted(() => {
  process.env.BACKEND_API_URL = "http://backend.internal";
  process.env.BACKEND_ADMIN_USERNAME = "bff-admin";
  process.env.BACKEND_ADMIN_PASSWORD = "bff-secret";
});

vi.mock("@/lib/session", () => ({
  getSession: getSessionMock,
  createSession: createSessionMock,
}));

// OAuth 回调读 state cookie；createSession 已 mock，cookie 清理发生在响应对象上。
vi.mock("next/headers", () => ({
  cookies: async () => ({
    get: cookiesGetMock,
    set: () => undefined,
    delete: () => undefined,
  }),
}));

// current-user 在模块层 import `redirect`（仅「会话失效清理」路径调用），测试里替换为桩。
vi.mock("next/navigation", () => ({ redirect: vi.fn() }));

import { BackendShapeError, expectBackendArray } from "@/lib/backend-api";
import { authenticateIdentity, expectAuthenticatedIdentity, toSessionAuthTokens } from "@/lib/auth/identity";
import { getCurrentIdentity } from "@/lib/auth/current-user";
import { GET as modelsGet } from "@/app/api/student/ai/models/route";
import { GET as templatesGet } from "@/app/api/student/ai/prompt-templates/route";
import { GET as courseGet } from "@/app/api/student/courses/[id]/route";
import { GET as assignmentsGet } from "@/app/api/student/courses/[id]/assignments/route";
import { POST as registerPost } from "@/app/api/auth/register/route";
import { PUT as passwordPut } from "@/app/api/auth/me/password/route";
import { GET as oauthGet } from "@/app/api/auth/oauth/[provider]/route";

const tc = getTranslations("Api.common");

const USER_ID = "11111111-1111-1111-1111-111111111111";
const COURSE_ID = "22222222-2222-2222-2222-222222222222";

type FetchHandler = (input: unknown, init?: RequestInit) => Response | Promise<Response>;
const fetchMock = vi.fn<FetchHandler>();

function jsonResponse(payload: unknown, status = 200): Response {
  return new Response(JSON.stringify(payload), {
    status,
    headers: { "content-type": "application/json" },
  });
}

function studentRequest(path: string): Request {
  return new Request(`http://localhost${path}`, { method: "GET" });
}

const COURSE_CONTEXT = { params: Promise.resolve({ id: COURSE_ID }) };

describe("上游形状不符 → 502（不再炸成 500）", () => {
  beforeEach(() => {
    fetchMock.mockReset();
    fetchMock.mockResolvedValue(jsonResponse({}));
    vi.stubGlobal("fetch", fetchMock);
    getSessionMock.mockReset();
    getSessionMock.mockResolvedValue({
      userId: USER_ID,
      role: "student",
      roles: ["student"],
      expiresAt: new Date(Date.now() + 60_000),
    });
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it("AI 模型列表：对象代替数组 → 502，且不回内部细节", async () => {
    const response = await modelsGet(studentRequest("/api/student/ai/models"));

    expect(response.status).toBe(502);
    const body = await response.json();
    expect(body).toEqual({ message: tc("backendRequestFailed") });
    expect(JSON.stringify(body)).not.toContain("shape");
  });

  it("提示词模板列表：null 代替数组 → 502", async () => {
    fetchMock.mockResolvedValue(jsonResponse(null));

    const response = await templatesGet(studentRequest("/api/student/ai/prompt-templates"));

    expect(response.status).toBe(502);
    expect(await response.json()).toEqual({ message: tc("backendRequestFailed") });
  });

  it("学生课程详情：上游课程表非数组 → 502", async () => {
    const response = await courseGet(studentRequest(`/api/student/courses/${COURSE_ID}`), COURSE_CONTEXT);

    expect(response.status).toBe(502);
    expect(await response.json()).toEqual({ message: tc("backendRequestFailed") });
  });

  it("课程作业列表：上游作业表非数组 → 502", async () => {
    const response = await assignmentsGet(
      studentRequest(`/api/student/courses/${COURSE_ID}/assignments`),
      COURSE_CONTEXT,
    );

    expect(response.status).toBe(502);
    expect(await response.json()).toEqual({ message: tc("backendRequestFailed") });
  });

  it("注册：上游身份体缺 roles → 502（不落会话、不炸 500）", async () => {
    const request = new Request("http://localhost/api/auth/register", {
      method: "POST",
      headers: { "content-type": "application/json" },
      body: JSON.stringify({ username: "new-user", password: "p", role: "student" }),
    });

    const response = await registerPost(request);

    expect(response.status).toBe(502);
    expect(await response.json()).toEqual({ message: tc("backendRequestFailed") });
  });

  it("注册：应答带 authTokens → createSession 收到令牌对（deviceId 未绑定）", async () => {
    createSessionMock.mockClear();
    fetchMock.mockResolvedValue(jsonResponse({
      userId: USER_ID,
      username: "new-user",
      roles: ["student"],
      status: "active",
      authTokens: { accessToken: "access-1", refreshToken: "refresh-1", accessTokenExpiresIn: 1800, refreshTokenExpiresIn: 604800 },
    }));

    const request = new Request("http://localhost/api/auth/register", {
      method: "POST",
      headers: { "content-type": "application/json" },
      body: JSON.stringify({ username: "new-user", password: "p", role: "student" }),
    });

    const response = await registerPost(request);

    expect(response.status).toBe(200);
    // authTokens 只保留 access + refresh（过期秒数是展示用元数据，不进会话 claim）。
    expect(createSessionMock).toHaveBeenCalledWith(USER_ID, ["student"], "student", {
      accessToken: "access-1",
      refreshToken: "refresh-1",
    });
  });

  it("注册：authTokens 形状不符 → 502（不落半残会话）", async () => {
    createSessionMock.mockClear();
    fetchMock.mockResolvedValue(jsonResponse({
      userId: USER_ID,
      username: "new-user",
      roles: ["student"],
      status: "active",
      authTokens: { accessToken: "access-only" },
    }));

    const request = new Request("http://localhost/api/auth/register", {
      method: "POST",
      headers: { "content-type": "application/json" },
      body: JSON.stringify({ username: "new-user", password: "p", role: "student" }),
    });

    const response = await registerPost(request);

    expect(response.status).toBe(502);
    expect(createSessionMock).not.toHaveBeenCalled();
  });

  it("形状正确时原样工作（模型列表按 enabled 过滤）", async () => {
    fetchMock.mockResolvedValue(jsonResponse([
      { id: "m1", enabled: true },
      { id: "m2", enabled: false },
    ]));

    const response = await modelsGet(studentRequest("/api/student/ai/models"));

    expect(response.status).toBe(200);
    expect(await response.json()).toEqual([{ id: "m1", enabled: true }]);
  });
});

describe("形状校验助手", () => {
  it("expectBackendArray：数组放行，非数组抛 BackendShapeError", () => {
    expect(expectBackendArray([1, 2], "/probe")).toEqual([1, 2]);
    expect(() => expectBackendArray({}, "/probe")).toThrow(BackendShapeError);
    expect(() => expectBackendArray(null, "/probe")).toThrow(BackendShapeError);
    expect(() => expectBackendArray("[]", "/probe")).toThrow(BackendShapeError);
  });

  it("expectAuthenticatedIdentity：合法身份放行，缺 userId / roles 拒绝", () => {
    const valid = { userId: USER_ID, roles: ["student"] };
    expect(expectAuthenticatedIdentity(valid, "/probe")).toBe(valid);
    expect(() => expectAuthenticatedIdentity({ roles: ["student"] }, "/probe")).toThrow(BackendShapeError);
    expect(() => expectAuthenticatedIdentity({ userId: USER_ID }, "/probe")).toThrow(BackendShapeError);
    expect(() => expectAuthenticatedIdentity({ userId: USER_ID, roles: [1] }, "/probe")).toThrow(BackendShapeError);
    expect(() => expectAuthenticatedIdentity(null, "/probe")).toThrow(BackendShapeError);
  });

  it("expectAuthenticatedIdentity：authTokens 合法则归一（丢展示用元数据），缺席不影响", () => {
    const identity = expectAuthenticatedIdentity({
      userId: USER_ID,
      roles: ["student"],
      authTokens: { accessToken: "a", refreshToken: "r", accessTokenExpiresIn: 1800 },
    }, "/probe");

    expect(identity.authTokens).toEqual({ accessToken: "a", refreshToken: "r" });
    expect(expectAuthenticatedIdentity({ userId: USER_ID, roles: ["student"] }, "/probe").authTokens)
      .toBeUndefined();
  });

  it("expectAuthenticatedIdentity：authTokens 在场但形状不符 → BackendShapeError（不降级为无令牌）", () => {
    expect(() => expectAuthenticatedIdentity(
      { userId: USER_ID, roles: ["student"], authTokens: { accessToken: "a" } },
      "/probe",
    )).toThrow(BackendShapeError);
    expect(() => expectAuthenticatedIdentity(
      { userId: USER_ID, roles: ["student"], authTokens: { accessToken: "", refreshToken: "r" } },
      "/probe",
    )).toThrow(BackendShapeError);
    expect(() => expectAuthenticatedIdentity(
      { userId: USER_ID, roles: ["student"], authTokens: "pair" },
      "/probe",
    )).toThrow(BackendShapeError);
  });

  it("toSessionAuthTokens：补上设备标识（续期必须回传同一值）；无令牌返回 null", () => {
    expect(toSessionAuthTokens(
      { authTokens: { accessToken: "a", refreshToken: "r" } },
      "device-1",
    )).toEqual({ accessToken: "a", refreshToken: "r", deviceId: "device-1" });
    expect(toSessionAuthTokens({ authTokens: { accessToken: "a", refreshToken: "r" } }))
      .toEqual({ accessToken: "a", refreshToken: "r" });
    expect(toSessionAuthTokens({}, "device-1")).toBeNull();
  });
});

describe("检测轮收口：me/password、current-user、OAuth 回调", () => {
  const STATE = "state-0123456789";

  beforeEach(() => {
    fetchMock.mockReset();
    vi.stubGlobal("fetch", fetchMock);
    getSessionMock.mockReset();
    getSessionMock.mockResolvedValue({
      userId: USER_ID,
      role: "student",
      roles: ["student"],
      expiresAt: new Date(Date.now() + 60_000),
    });
    createSessionMock.mockClear();
    cookiesGetMock.mockReset();
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it("getCurrentIdentity：上游身份体形状不符 → null（布局层降级，不炸 500）", async () => {
    fetchMock.mockResolvedValue(jsonResponse({ ok: true }));

    await expect(getCurrentIdentity()).resolves.toBeNull();
  });

  it("getCurrentIdentity：形状正确 → 原样返回", async () => {
    fetchMock.mockResolvedValue(jsonResponse({
      userId: USER_ID,
      username: "probe-user",
      roles: ["student"],
      status: "active",
    }));

    await expect(getCurrentIdentity()).resolves.toMatchObject({
      userId: USER_ID,
      roles: ["student"],
    });
  });

  it("改密接口：上游身份体为 null → 502（此前 TypeError 炸成 500）", async () => {
    fetchMock.mockResolvedValue(jsonResponse(null));

    const response = await passwordPut(new Request("http://localhost/api/auth/me/password", {
      method: "PUT",
      headers: { "content-type": "application/json" },
      body: JSON.stringify({ newPassword: "new-pass-123" }),
    }));

    expect(response.status).toBe(502);
    expect(await response.json()).toEqual({ message: tc("backendRequestFailed") });
  });

  it("OAuth 回调：身份体 roles 非数组 → 不落会话、302 回登录页", async () => {
    fetchMock.mockResolvedValue(jsonResponse({
      userId: USER_ID,
      username: "probe-user",
      roles: "student",
      status: "active",
    }));
    cookiesGetMock.mockReturnValue({ value: STATE });

    const response = await oauthGet(
      new Request(`http://localhost/api/auth/oauth/feishu?code=code-1&state=${STATE}`, { method: "GET" }),
      { params: Promise.resolve({ provider: "feishu" }) },
    );

    expect(createSessionMock).not.toHaveBeenCalled();
    expect(response.status).toBe(307);
    expect(response.headers.get("location")).toContain("/login?error=");
  });

  it("OAuth 回调：形状正确 → 建会话并跳 /login/roles", async () => {
    fetchMock.mockResolvedValue(jsonResponse({
      userId: USER_ID,
      username: "probe-user",
      roles: ["student"],
      status: "active",
    }));
    cookiesGetMock.mockReturnValue({ value: STATE });

    const response = await oauthGet(
      new Request(`http://localhost/api/auth/oauth/feishu?code=code-2&state=${STATE}`, { method: "GET" }),
      { params: Promise.resolve({ provider: "feishu" }) },
    );

    expect(response.status).toBe(307);
    expect(response.headers.get("location")).toContain("/login/roles");
    expect(createSessionMock).toHaveBeenCalledWith(USER_ID, ["student"], "student", null);
  });

  it("OAuth 回调：应答带 authTokens → createSession 收到令牌对（deviceId 未绑定）", async () => {
    fetchMock.mockResolvedValue(jsonResponse({
      userId: USER_ID,
      username: "probe-user",
      roles: ["student"],
      status: "active",
      authTokens: { accessToken: "access-1", refreshToken: "refresh-1" },
    }));
    cookiesGetMock.mockReturnValue({ value: STATE });

    const response = await oauthGet(
      new Request(`http://localhost/api/auth/oauth/feishu?code=code-3&state=${STATE}`, { method: "GET" }),
      { params: Promise.resolve({ provider: "feishu" }) },
    );

    expect(response.status).toBe(307);
    expect(createSessionMock).toHaveBeenCalledWith(USER_ID, ["student"], "student", {
      accessToken: "access-1",
      refreshToken: "refresh-1",
    });
  });
});

describe("密码登录设备标识透传（P0-2 子束 1）", () => {
  beforeEach(() => {
    fetchMock.mockReset();
    vi.stubGlobal("fetch", fetchMock);
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it("带 deviceId：请求体含 deviceId（后端据此把令牌绑定到该设备）", async () => {
    fetchMock.mockResolvedValue(jsonResponse({
      userId: USER_ID,
      username: "probe",
      roles: ["student"],
      status: "active",
    }));

    await authenticateIdentity({ username: " probe ", password: "p", deviceId: "device-1" });

    const body = JSON.parse(String(fetchMock.mock.calls[0]?.[1]?.body));
    expect(body).toMatchObject({ username: "probe", purpose: "login", deviceId: "device-1" });
  });

  it("不带 deviceId（既有调用方）→ 请求体不含该字段", async () => {
    fetchMock.mockResolvedValue(jsonResponse({
      userId: USER_ID,
      username: "probe",
      roles: ["student"],
      status: "active",
    }));

    await authenticateIdentity({ username: "probe", password: "p" });

    const body = JSON.parse(String(fetchMock.mock.calls[0]?.[1]?.body));
    expect(body).not.toHaveProperty("deviceId");
  });
});
