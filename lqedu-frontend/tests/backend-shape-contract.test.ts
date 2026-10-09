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
 */

const { getSessionMock } = vi.hoisted(() => ({ getSessionMock: vi.fn() }));

vi.hoisted(() => {
  process.env.BACKEND_API_URL = "http://backend.internal";
  process.env.BACKEND_ADMIN_USERNAME = "bff-admin";
  process.env.BACKEND_ADMIN_PASSWORD = "bff-secret";
});

vi.mock("@/lib/session", () => ({ getSession: getSessionMock }));

import { BackendShapeError, expectBackendArray } from "@/lib/backend-api";
import { expectAuthenticatedIdentity } from "@/lib/auth/identity";
import { GET as modelsGet } from "@/app/api/student/ai/models/route";
import { GET as templatesGet } from "@/app/api/student/ai/prompt-templates/route";
import { GET as courseGet } from "@/app/api/student/courses/[id]/route";
import { GET as assignmentsGet } from "@/app/api/student/courses/[id]/assignments/route";
import { POST as registerPost } from "@/app/api/auth/register/route";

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
});
