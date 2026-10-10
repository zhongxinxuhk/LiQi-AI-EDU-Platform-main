import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

/**
 * P0-2 子束 1：BFF 侧令牌转发与透明续期契约测试（`BACKEND_AUTH_MODE`）。
 *
 * <p>锁定四条不可回退的语义：
 * ① 默认 legacy 逐字沿用旧路径（Basic + 身份头），401 也不触发续期 —— 本批的
 *    「升级代码零行为变化」验收口径；
 * ② dual / bearer 且有令牌 → `Authorization: Bearer`（不再发 Basic；身份头按子束 1
 *    口径保留），无令牌的旧会话退回 Basic；
 * ③ 401 + `TOKEN_EXPIRED` 机器码 → 用 refresh + deviceId 续期 → 原请求重试一次
 *    （判据是机器码，不是文案）；
 * ④ 续期被<b>明确拒绝</b> → 清会话 + {@link BackendSessionExpiredError}（fail-closed）；
 *    续期遇 5xx / 传输失败 → <b>不</b>销毁会话，按上游故障上抛。
 */

const { getSessionMock, deleteSessionMock, persistAuthTokensMock } = vi.hoisted(() => ({
  getSessionMock: vi.fn(),
  deleteSessionMock: vi.fn(),
  persistAuthTokensMock: vi.fn(),
}));

vi.hoisted(() => {
  process.env.BACKEND_API_URL = "http://backend.internal";
  process.env.BACKEND_ADMIN_USERNAME = "bff-admin";
  process.env.BACKEND_ADMIN_PASSWORD = "bff-secret";
});

vi.mock("@/lib/session", () => ({
  getSession: getSessionMock,
  deleteSession: deleteSessionMock,
  persistSessionAuthTokens: persistAuthTokensMock,
}));

import {
  BackendResponseError,
  BackendSessionExpiredError,
  BackendShapeError,
  backendAdminFetch,
} from "@/lib/backend-api";

const USER_ID = "11111111-1111-1111-1111-111111111111";
const AUTH = { accessToken: "access-1", refreshToken: "refresh-1", deviceId: "device-1" };
const EXPECTED_BASIC = "Basic " + Buffer.from("bff-admin:bff-secret").toString("base64");
const BUSINESS_PATH = "/api/admin/example";

type FetchHandler = (input: unknown, init?: RequestInit) => Response | Promise<Response>;
const fetchMock = vi.fn<FetchHandler>();

function jsonResponse(payload: unknown, status = 200): Response {
  return new Response(JSON.stringify(payload), {
    status,
    headers: { "content-type": "application/json" },
  });
}

function tokenExpiredResponse(): Response {
  return jsonResponse({ message: "会话令牌已过期，请重新登录。", code: "TOKEN_EXPIRED" }, 401);
}

function sessionWithAuth() {
  return {
    userId: USER_ID,
    role: "teacher",
    roles: ["teacher"],
    expiresAt: new Date(Date.now() + 3_600_000),
    auth: { ...AUTH },
  };
}

function callHeaders(index: number): Headers {
  return fetchMock.mock.calls[index]?.[1]?.headers as Headers;
}

function callUrl(index: number): string {
  return String(fetchMock.mock.calls[index]?.[0]);
}

describe("BACKEND_AUTH_MODE 下的 Bearer 转发与透明续期（P0-2 子束 1）", () => {
  beforeEach(() => {
    fetchMock.mockReset();
    getSessionMock.mockReset();
    deleteSessionMock.mockReset();
    persistAuthTokensMock.mockReset();
    deleteSessionMock.mockResolvedValue(undefined);
    persistAuthTokensMock.mockResolvedValue(true);
    delete process.env.BACKEND_AUTH_MODE;
    vi.stubGlobal("fetch", fetchMock);
  });

  afterEach(() => {
    vi.unstubAllGlobals();
    delete process.env.BACKEND_AUTH_MODE;
  });

  it("legacy（默认）：即使会话带令牌也走 Basic，不触发任何令牌逻辑", async () => {
    getSessionMock.mockResolvedValue(sessionWithAuth());
    fetchMock.mockResolvedValue(jsonResponse({ ok: true }));

    const response = await backendAdminFetch(BUSINESS_PATH);

    expect(response.status).toBe(200);
    expect(fetchMock).toHaveBeenCalledTimes(1);
    expect(callHeaders(0).get("Authorization")).toBe(EXPECTED_BASIC);
    expect(callHeaders(0).get("X-LQEDU-Actor-User-Id")).toBe(USER_ID);
    expect(persistAuthTokensMock).not.toHaveBeenCalled();
  });

  it("legacy：401 + TOKEN_EXPIRED 不被当成续期信号（零行为变化）", async () => {
    getSessionMock.mockResolvedValue(sessionWithAuth());
    fetchMock.mockResolvedValue(tokenExpiredResponse());

    const response = await backendAdminFetch(BUSINESS_PATH);

    expect(response.status).toBe(401);
    expect(fetchMock).toHaveBeenCalledTimes(1);
    expect(persistAuthTokensMock).not.toHaveBeenCalled();
    expect(deleteSessionMock).not.toHaveBeenCalled();
  });

  it("dual：会话带令牌 → 改发 Bearer，身份头保留，不再发 Basic", async () => {
    process.env.BACKEND_AUTH_MODE = "dual";
    getSessionMock.mockResolvedValue(sessionWithAuth());
    fetchMock.mockResolvedValue(jsonResponse({ ok: true }));

    await backendAdminFetch(BUSINESS_PATH);

    expect(fetchMock).toHaveBeenCalledTimes(1);
    expect(callHeaders(0).get("Authorization")).toBe("Bearer access-1");
    expect(callHeaders(0).get("X-LQEDU-Actor-User-Id")).toBe(USER_ID);
    expect(callHeaders(0).get("X-LQEDU-Actor-Role")).toBe("teacher");
  });

  it("dual：旧会话（无令牌）退回 Basic —— 过渡期两端可独立升级", async () => {
    process.env.BACKEND_AUTH_MODE = "dual";
    getSessionMock.mockResolvedValue({
      userId: USER_ID,
      role: "teacher",
      roles: ["teacher"],
      expiresAt: new Date(Date.now() + 3_600_000),
    });
    fetchMock.mockResolvedValue(jsonResponse({ ok: true }));

    await backendAdminFetch(BUSINESS_PATH);

    expect(callHeaders(0).get("Authorization")).toBe(EXPECTED_BASIC);
  });

  it("dual：401 TOKEN_EXPIRED → refresh（带 deviceId）→ 新令牌重试一次并写回会话", async () => {
    process.env.BACKEND_AUTH_MODE = "dual";
    getSessionMock.mockResolvedValue(sessionWithAuth());
    const responses = [
      tokenExpiredResponse(),
      jsonResponse({ accessToken: "access-2", refreshToken: "refresh-2", accessTokenExpiresIn: 1800, refreshTokenExpiresIn: 604800 }),
      jsonResponse({ ok: true }),
    ];
    fetchMock
      .mockResolvedValueOnce(responses[0])
      .mockResolvedValueOnce(responses[1])
      .mockResolvedValueOnce(responses[2]);

    const response = await backendAdminFetch(BUSINESS_PATH);

    expect(fetchMock).toHaveBeenCalledTimes(3);
    expect(callHeaders(0).get("Authorization")).toBe("Bearer access-1");
    expect(callUrl(1)).toBe("http://backend.internal/api/auth/token/refresh");
    expect(fetchMock.mock.calls[1]?.[1]?.method).toBe("POST");
    expect(JSON.parse(String(fetchMock.mock.calls[1]?.[1]?.body))).toEqual({
      refreshToken: "refresh-1",
      deviceId: "device-1",
    });
    expect(callHeaders(2).get("Authorization")).toBe("Bearer access-2");
    expect(response).toBe(responses[2]);
    expect(persistAuthTokensMock).toHaveBeenCalledWith({
      accessToken: "access-2",
      refreshToken: "refresh-2",
      deviceId: "device-1",
    });
    expect(deleteSessionMock).not.toHaveBeenCalled();
  });

  it("dual：续期被明确拒绝（401）→ 清会话 + BackendSessionExpiredError（fail-closed）", async () => {
    process.env.BACKEND_AUTH_MODE = "dual";
    getSessionMock.mockResolvedValue(sessionWithAuth());
    fetchMock
      .mockResolvedValueOnce(tokenExpiredResponse())
      .mockResolvedValueOnce(jsonResponse({ message: "刷新令牌已过期。", code: "TOKEN_EXPIRED" }, 401));

    await expect(backendAdminFetch(BUSINESS_PATH)).rejects.toBeInstanceOf(BackendSessionExpiredError);

    expect(deleteSessionMock).toHaveBeenCalledTimes(1);
    expect(persistAuthTokensMock).not.toHaveBeenCalled();
  });

  it("dual：续期端点 5xx → 不销毁会话，按上游故障上抛（一次抖动不踢人）", async () => {
    process.env.BACKEND_AUTH_MODE = "dual";
    getSessionMock.mockResolvedValue(sessionWithAuth());
    fetchMock
      .mockResolvedValueOnce(tokenExpiredResponse())
      .mockResolvedValueOnce(jsonResponse({ message: "服务端错误" }, 500));

    const failure = await backendAdminFetch(BUSINESS_PATH).catch((error: unknown) => error);

    expect(failure).toBeInstanceOf(BackendResponseError);
    expect((failure as BackendResponseError).status).toBe(500);
    expect(deleteSessionMock).not.toHaveBeenCalled();
    expect(persistAuthTokensMock).not.toHaveBeenCalled();
  });

  it("dual：重试仍 401 TOKEN_EXPIRED → 只续期一次，返回该 401（不无界循环）", async () => {
    process.env.BACKEND_AUTH_MODE = "dual";
    getSessionMock.mockResolvedValue(sessionWithAuth());
    fetchMock
      .mockResolvedValueOnce(tokenExpiredResponse())
      .mockResolvedValueOnce(jsonResponse({ accessToken: "access-2", refreshToken: "refresh-2" }))
      .mockResolvedValueOnce(tokenExpiredResponse());

    const response = await backendAdminFetch(BUSINESS_PATH);

    expect(response.status).toBe(401);
    expect(fetchMock).toHaveBeenCalledTimes(3);
  });

  it("dual：401 但不是 TOKEN_EXPIRED（如 TOKEN_INVALID）→ 不续期，原样返回", async () => {
    process.env.BACKEND_AUTH_MODE = "dual";
    getSessionMock.mockResolvedValue(sessionWithAuth());
    fetchMock.mockResolvedValue(jsonResponse({ message: "会话令牌无效。", code: "TOKEN_INVALID" }, 401));

    const response = await backendAdminFetch(BUSINESS_PATH);

    expect(response.status).toBe(401);
    expect(fetchMock).toHaveBeenCalledTimes(1);
  });

  it("dual：续期 200 但形状不符 → BackendShapeError，且不清会话", async () => {
    process.env.BACKEND_AUTH_MODE = "dual";
    getSessionMock.mockResolvedValue(sessionWithAuth());
    fetchMock
      .mockResolvedValueOnce(tokenExpiredResponse())
      .mockResolvedValueOnce(jsonResponse({ accessToken: "access-2" }));

    await expect(backendAdminFetch(BUSINESS_PATH)).rejects.toBeInstanceOf(BackendShapeError);
    expect(deleteSessionMock).not.toHaveBeenCalled();
  });

  it("dual：续期写回失败（RSC 渲染期）→ 仍用新令牌完成本次重试", async () => {
    process.env.BACKEND_AUTH_MODE = "dual";
    getSessionMock.mockResolvedValue(sessionWithAuth());
    persistAuthTokensMock.mockResolvedValue(false);
    fetchMock
      .mockResolvedValueOnce(tokenExpiredResponse())
      .mockResolvedValueOnce(jsonResponse({ accessToken: "access-2", refreshToken: "refresh-2" }))
      .mockResolvedValueOnce(jsonResponse({ ok: true }));

    const response = await backendAdminFetch(BUSINESS_PATH);

    expect(response.status).toBe(200);
    expect(callHeaders(2).get("Authorization")).toBe("Bearer access-2");
  });

  it("未知 BACKEND_AUTH_MODE → 抛配置错误（不静默按 legacy 跑）", async () => {
    process.env.BACKEND_AUTH_MODE = "duall";
    getSessionMock.mockResolvedValue(sessionWithAuth());

    await expect(backendAdminFetch(BUSINESS_PATH)).rejects.toThrow(/BACKEND_AUTH_MODE/);
    expect(fetchMock).not.toHaveBeenCalled();
  });
});
