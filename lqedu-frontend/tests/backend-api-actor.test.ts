import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { backendAdminFetch } from "@/lib/backend-api";

/**
 * P1-8 回归：管理端请求头装配 —— 身份/凭据头不可被调用方覆盖。
 *
 * <p>后端在 P0-2 立项前只能信任 `X-LQEDU-Actor-*`，因此 BFF 侧必须保证这两个头
 * 只从服务端会话派生。该不变式此前只靠「调用方自觉」，本测试把它锁死：
 * ① 有会话 ⇔ 头值与会话一致；② 调用方传入的同名头（含大小写变体）被剥离；
 * ③ Authorization 恒为服务端主凭据，调用方覆盖无效；④ 无会话不写身份头。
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
const EXPECTED_AUTHORIZATION = "Basic " + Buffer.from("bff-admin:bff-secret").toString("base64");

describe("backendAdminFetch 身份头装配（P1-8 收口）", () => {
  beforeEach(() => {
    fetchMock.mockClear();
    getSessionMock.mockReset();
    vi.stubGlobal("fetch", fetchMock);
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it("有会话：身份头取自服务端会话，Authorization 为服务端主凭据", async () => {
    getSessionMock.mockResolvedValue({
      userId: SESSION_USER_ID,
      role: "teacher",
      roles: ["teacher"],
      expiresAt: new Date(Date.now() + 60_000),
    });

    await backendAdminFetch("/api/admin/example");

    const headers = capturedHeaders();
    expect(headers.get("X-LQEDU-Actor-User-Id")).toBe(SESSION_USER_ID);
    expect(headers.get("X-LQEDU-Actor-Role")).toBe("teacher");
    expect(headers.get("Authorization")).toBe(EXPECTED_AUTHORIZATION);
    expect(headers.get("Content-Type")).toBe("application/json");
  });

  it("调用方伪造身份头（含大小写变体）与 Authorization 一律被覆盖", async () => {
    getSessionMock.mockResolvedValue({
      userId: SESSION_USER_ID,
      role: "student",
      roles: ["student"],
      expiresAt: new Date(Date.now() + 60_000),
    });

    await backendAdminFetch("/api/admin/example", {
      method: "POST",
      headers: {
        "X-LQEDU-Actor-User-Id": "ffffffff-ffff-ffff-ffff-ffffffffffff",
        "x-lqedu-actor-role": "admin",
        Authorization: "Basic Zm9yZ2VkOmZvcmdlZA==",
      },
    });

    const headers = capturedHeaders();
    expect(headers.get("X-LQEDU-Actor-User-Id")).toBe(SESSION_USER_ID);
    expect(headers.get("X-LQEDU-Actor-Role")).toBe("student");
    expect(headers.get("Authorization")).toBe(EXPECTED_AUTHORIZATION);
    // 大小写变体被剥离后，不得残留第三个 actor 头（正常应恰好 2 个）。
    const actorKeys = [...headers.keys()].filter((key) => key.toLowerCase().includes("x-lqedu-actor"));
    expect(actorKeys).toHaveLength(2);
  });

  it("无会话：不写身份头，主凭据与 Content-Type 仍在", async () => {
    getSessionMock.mockResolvedValue(null);

    await backendAdminFetch("/api/admin/example");

    const headers = capturedHeaders();
    expect(headers.get("X-LQEDU-Actor-User-Id")).toBeNull();
    expect(headers.get("X-LQEDU-Actor-Role")).toBeNull();
    expect(headers.get("Authorization")).toBe(EXPECTED_AUTHORIZATION);
  });

  it("其余自定义头原样保留，Content-Type 可被调用方显式覆盖", async () => {
    getSessionMock.mockResolvedValue(null);

    await backendAdminFetch("/api/admin/example", {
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
    await backendAdminFetch("/api/admin/example", { method: "POST", body: form });

    const requestHeaders = capturedHeaders();
    expect(requestHeaders.get("Content-Type")).toBeNull();
    expect(fetchMock.mock.calls[0]?.[1]?.body).toBe(form);
  });
});
