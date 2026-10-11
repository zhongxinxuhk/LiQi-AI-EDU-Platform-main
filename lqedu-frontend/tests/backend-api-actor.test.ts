import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { backendAdminFetch } from "@/lib/backend-api";

/**
 * 管理端请求头装配 —— P1-8 收口 + P0-2 子束 4 终态。
 *
 * <p>锁定四条不变式：
 * ① 业务端点只搬运会话内嵌令牌（`Authorization: Bearer`），旧身份头
 *    `X-LQEDU-Actor-*` 零写入（后端读取点已退场，BFF 仍主动剥离作纵深防御）；
 * ② 无令牌的旧会话不发任何凭据（fail-closed，由后端 401 显式裁决）；
 * ③ 服务账号 Basic 只存于登录前系统端点（`/api/admin/auth/**`，与后端
 *    `SecurityConfig` 授权分支一一对应）；
 * ④ 调用方传入的同名头（含大小写变体）与 `Authorization` 一律先剥离 ——
 *    任何 BFF handler 都无法伪造身份或凭据。
 */

// getSession 桩 + 环境变量：都必须在被测模块 import 之前生效（模块读取 env 快照），
// 故用 vi.hoisted 提前于静态 import 求值。
const { getSessionMock } = vi.hoisted(() => ({ getSessionMock: vi.fn() }));

vi.hoisted(() => {
  process.env.BACKEND_API_URL = "http://backend.internal";
  process.env.BACKEND_ADMIN_USERNAME = "bff-admin";
  process.env.BACKEND_ADMIN_PASSWORD = "bff-secret";
});

vi.mock("@/lib/session", () => ({ getSession: getSessionMock }));

const fetchMock = vi.fn<(input: unknown, init?: RequestInit) => Promise<Response>>(
  async () => new Response("{}", { status: 200 }),
);

function capturedHeaders(call = 0): Headers {
  return fetchMock.mock.calls[call]?.[1]?.headers as Headers;
}

const SESSION_USER_ID = "11111111-1111-1111-1111-111111111111";
const AUTH = { accessToken: "access-1", refreshToken: "refresh-1", deviceId: "device-1" };
const BUSINESS_PATH = "/api/admin/example";
const SYSTEM_PATH = "/api/admin/auth/session-guard";
const EXPECTED_BASIC = "Basic " + Buffer.from("bff-admin:bff-secret").toString("base64");

function sessionWithAuth() {
  return {
    userId: SESSION_USER_ID,
    role: "teacher",
    roles: ["teacher"],
    expiresAt: new Date(Date.now() + 60_000),
    auth: { ...AUTH },
  };
}

describe("backendAdminFetch 凭据头装配（P1-8 收口 / P0-2 子束 4）", () => {
  beforeEach(() => {
    fetchMock.mockClear();
    getSessionMock.mockReset();
    vi.stubGlobal("fetch", fetchMock);
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it("业务端点：Authorization 取会话内嵌令牌（Bearer），零身份头", async () => {
    getSessionMock.mockResolvedValue(sessionWithAuth());

    await backendAdminFetch(BUSINESS_PATH);

    const headers = capturedHeaders();
    expect(headers.get("Authorization")).toBe("Bearer access-1");
    expect(headers.get("X-LQEDU-Actor-User-Id")).toBeNull();
    expect(headers.get("X-LQEDU-Actor-Role")).toBeNull();
    expect(headers.get("Content-Type")).toBe("application/json");
  });

  it("调用方伪造旧身份头（含大小写变体）与 Authorization 一律被剥离后按会话重写", async () => {
    getSessionMock.mockResolvedValue(sessionWithAuth());

    await backendAdminFetch(BUSINESS_PATH, {
      method: "POST",
      headers: {
        "X-LQEDU-Actor-User-Id": "ffffffff-ffff-ffff-ffff-ffffffffffff",
        "x-lqedu-actor-role": "admin",
        Authorization: "Basic Zm9yZ2VkOmZvcmdlZA==",
      },
    });

    const headers = capturedHeaders();
    const actorKeys = [...headers.keys()].filter((key) => key.toLowerCase().includes("x-lqedu-actor"));
    expect(actorKeys).toHaveLength(0);
    expect(headers.get("Authorization")).toBe("Bearer access-1");
  });

  it("未登录（业务端点）：不发任何凭据，交后端 401 裁决", async () => {
    getSessionMock.mockResolvedValue(null);

    await backendAdminFetch(BUSINESS_PATH);

    const headers = capturedHeaders();
    expect(headers.get("Authorization")).toBeNull();
    expect(headers.get("X-LQEDU-Actor-User-Id")).toBeNull();
  });

  it("无令牌的旧会话（业务端点）：同样不发凭据（fail-closed）", async () => {
    getSessionMock.mockResolvedValue({
      userId: SESSION_USER_ID,
      role: "teacher",
      roles: ["teacher"],
      expiresAt: new Date(Date.now() + 60_000),
    });

    await backendAdminFetch(BUSINESS_PATH);

    const headers = capturedHeaders();
    expect(headers.get("Authorization")).toBeNull();
    expect(headers.get("X-LQEDU-Actor-User-Id")).toBeNull();
  });

  it("系统端点：无论有无会话都发服务账号 Basic（登录前唯一可达面）", async () => {
    getSessionMock.mockResolvedValue(null);
    await backendAdminFetch(SYSTEM_PATH);
    expect(capturedHeaders(0).get("Authorization")).toBe(EXPECTED_BASIC);

    getSessionMock.mockResolvedValue(sessionWithAuth());
    await backendAdminFetch(SYSTEM_PATH);
    const headers = capturedHeaders(1);
    expect(headers.get("Authorization")).toBe(EXPECTED_BASIC);
    expect(headers.get("X-LQEDU-Actor-User-Id")).toBeNull();
  });

  it("其余自定义头原样保留，Content-Type 可被调用方显式覆盖", async () => {
    getSessionMock.mockResolvedValue(null);

    await backendAdminFetch(BUSINESS_PATH, {
      headers: { Accept: "text/event-stream", "Content-Type": "application/octet-stream" },
    });

    const headers = capturedHeaders();
    expect(headers.get("Accept")).toBe("text/event-stream");
    expect(headers.get("Content-Type")).toBe("application/octet-stream");
  });

  it("FormData 请求体：不预置 JSON，Content-Type 交给 fetch 生成 multipart 边界", async () => {
    getSessionMock.mockResolvedValue(null);

    const form = new FormData();
    form.set("avatar", new File([new Uint8Array([1, 2, 3])], "avatar.png", { type: "image/png" }));
    await backendAdminFetch(BUSINESS_PATH, { method: "POST", body: form });

    const requestHeaders = capturedHeaders();
    expect(requestHeaders.get("Content-Type")).toBeNull();
    expect(fetchMock.mock.calls[0]?.[1]?.body).toBe(form);
  });
});
