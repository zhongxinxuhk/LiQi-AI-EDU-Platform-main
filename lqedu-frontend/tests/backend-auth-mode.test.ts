import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

/**
 * P0-2 子束 4 终态：`BACKEND_AUTH_MODE` 只认 `bearer`（缺省即 bearer，
 * legacy / dual 已退场 → 启动配置错误），业务请求的凭据搬运固定为
 * 会话内嵌 Bearer + 透明续期。
 *
 * <p>锁定语义：
 * ① 缺省 / 空串 / `bearer` → `"bearer"`；`legacy` / `dual` / 未知值 → 抛错
 *    （回退方式 = 回滚发布版本，不引入第三态）；
 * ② 业务请求：有令牌 → `Authorization: Bearer`，旧身份头零写入；
 * ③ 无令牌旧会话 → 不发任何凭据（fail-closed，由后端 401 裁决）；
 * ④ 401 + `TOKEN_EXPIRED` 机器码 → refresh + deviceId 续期 → 原请求重试一次
 *    （判据是机器码，不是文案）；
 * ⑤ 续期被<b>明确拒绝</b> → 清会话 + {@link BackendSessionExpiredError}（fail-closed）；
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

import { backendAuthMode } from "@/lib/backend-auth-mode";
import {
  BackendResponseError,
  BackendSessionExpiredError,
  BackendShapeError,
  backendAdminFetch,
} from "@/lib/backend-api";

const USER_ID = "11111111-1111-1111-1111-111111111111";
const AUTH = { accessToken: "access-1", refreshToken: "refresh-1", deviceId: "device-1" };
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

describe("BACKEND_AUTH_MODE 终态解析（P0-2 子束 4）", () => {
  afterEach(() => {
    delete process.env.BACKEND_AUTH_MODE;
  });

  it("缺省 / 空白 → bearer（终端态默认值）", () => {
    delete process.env.BACKEND_AUTH_MODE;
    expect(backendAuthMode()).toBe("bearer");
    process.env.BACKEND_AUTH_MODE = "  ";
    expect(backendAuthMode()).toBe("bearer");
  });

  it("显式 bearer（含大小写 / 空白）→ bearer", () => {
    process.env.BACKEND_AUTH_MODE = " Bearer ";
    expect(backendAuthMode()).toBe("bearer");
  });

  it("legacy / dual → 抛错（已退场，提示回滚发布版本）", () => {
    process.env.BACKEND_AUTH_MODE = "legacy";
    expect(() => backendAuthMode()).toThrow(/已随 P0-2 子束 4 退场/);
    process.env.BACKEND_AUTH_MODE = "dual";
    expect(() => backendAuthMode()).toThrow(/已随 P0-2 子束 4 退场/);
  });

  it("未知取值 → 抛错（终态仅支持 bearer）", () => {
    process.env.BACKEND_AUTH_MODE = "duall";
    expect(() => backendAuthMode()).toThrow(/终态仅支持 bearer/);
  });
});

describe("业务请求 Bearer 转发与透明续期（P0-2 子束 1/4 终态）", () => {
  beforeEach(() => {
    fetchMock.mockReset();
    getSessionMock.mockReset();
    deleteSessionMock.mockReset();
    persistAuthTokensMock.mockReset();
    deleteSessionMock.mockResolvedValue(undefined);
    persistAuthTokensMock.mockResolvedValue(true);
    vi.stubGlobal("fetch", fetchMock);
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it("会话带令牌 → Authorization: Bearer，旧身份头零写入，不发 Basic", async () => {
    getSessionMock.mockResolvedValue(sessionWithAuth());
    fetchMock.mockResolvedValue(jsonResponse({ ok: true }));

    const response = await backendAdminFetch(BUSINESS_PATH);

    expect(response.status).toBe(200);
    expect(fetchMock).toHaveBeenCalledTimes(1);
    expect(callHeaders(0).get("Authorization")).toBe("Bearer access-1");
    expect(callHeaders(0).get("X-LQEDU-Actor-User-Id")).toBeNull();
    expect(callHeaders(0).get("X-LQEDU-Actor-Role")).toBeNull();
    expect(persistAuthTokensMock).not.toHaveBeenCalled();
  });

  it("旧会话（无令牌）→ 不发凭据，401 + TOKEN_EXPIRED 也不触发续期（由后端裁决）", async () => {
    getSessionMock.mockResolvedValue({
      userId: USER_ID,
      role: "teacher",
      roles: ["teacher"],
      expiresAt: new Date(Date.now() + 3_600_000),
    });
    fetchMock.mockResolvedValue(tokenExpiredResponse());

    const response = await backendAdminFetch(BUSINESS_PATH);

    expect(response.status).toBe(401);
    expect(fetchMock).toHaveBeenCalledTimes(1);
    expect(callHeaders(0).get("Authorization")).toBeNull();
    expect(persistAuthTokensMock).not.toHaveBeenCalled();
    expect(deleteSessionMock).not.toHaveBeenCalled();
  });

  it("401 TOKEN_EXPIRED → refresh（带 deviceId）→ 新令牌重试一次并写回会话", async () => {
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

  it("续期被明确拒绝（401）→ 清会话 + BackendSessionExpiredError（fail-closed）", async () => {
    getSessionMock.mockResolvedValue(sessionWithAuth());
    fetchMock
      .mockResolvedValueOnce(tokenExpiredResponse())
      .mockResolvedValueOnce(jsonResponse({ message: "刷新令牌已过期。", code: "TOKEN_EXPIRED" }, 401));

    await expect(backendAdminFetch(BUSINESS_PATH)).rejects.toBeInstanceOf(BackendSessionExpiredError);

    expect(deleteSessionMock).toHaveBeenCalledTimes(1);
    expect(persistAuthTokensMock).not.toHaveBeenCalled();
  });

  it("续期端点 5xx → 不销毁会话，按上游故障上抛（一次抖动不踢人）", async () => {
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

  it("重试仍 401 TOKEN_EXPIRED → 只续期一次，返回该 401（不无界循环）", async () => {
    getSessionMock.mockResolvedValue(sessionWithAuth());
    fetchMock
      .mockResolvedValueOnce(tokenExpiredResponse())
      .mockResolvedValueOnce(jsonResponse({ accessToken: "access-2", refreshToken: "refresh-2" }))
      .mockResolvedValueOnce(tokenExpiredResponse());

    const response = await backendAdminFetch(BUSINESS_PATH);

    expect(response.status).toBe(401);
    expect(fetchMock).toHaveBeenCalledTimes(3);
  });

  it("401 但不是 TOKEN_EXPIRED（如 TOKEN_INVALID）→ 不续期，原样返回", async () => {
    getSessionMock.mockResolvedValue(sessionWithAuth());
    fetchMock.mockResolvedValue(jsonResponse({ message: "会话令牌无效。", code: "TOKEN_INVALID" }, 401));

    const response = await backendAdminFetch(BUSINESS_PATH);

    expect(response.status).toBe(401);
    expect(fetchMock).toHaveBeenCalledTimes(1);
  });

  it("续期 200 但形状不符 → BackendShapeError，且不清会话", async () => {
    getSessionMock.mockResolvedValue(sessionWithAuth());
    fetchMock
      .mockResolvedValueOnce(tokenExpiredResponse())
      .mockResolvedValueOnce(jsonResponse({ accessToken: "access-2" }));

    await expect(backendAdminFetch(BUSINESS_PATH)).rejects.toBeInstanceOf(BackendShapeError);
    expect(deleteSessionMock).not.toHaveBeenCalled();
  });

  it("续期写回失败（RSC 渲染期）→ 仍用新令牌完成本次重试", async () => {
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
});
