import { beforeEach, describe, expect, it, vi } from "vitest";

/**
 * 会话内嵌令牌对的存取契约（P0-2 子束 1，决策点 D1）：
 * ① 带令牌 → 会话 JWT 往返后令牌对原样可读；不带令牌（legacy）→ claim 里<b>不含</b>
 *    该字段（不是「含一个 null」），保证会话与改造前逐字一致；
 * ② 换角色（`activateSessionRole`）必须保留令牌对 —— 丢掉它，角色选择页的后续
 *    业务请求就没有可搬运的凭据（P0-2 子束 4 终态：无令牌即 401 → 回登录）；
 * ③ 续期写回只更换令牌、保留<b>原会话到期时间</b>（续期不延长会话寿命，寿命由
 *    refresh TTL 决定）；坏形状的令牌对视为「无令牌」而不是作废整个会话。
 */

const { store } = vi.hoisted(() => ({ store: new Map<string, string>() }));

vi.mock("next/headers", () => ({
  cookies: async () => ({
    get: (name: string) => (store.has(name) ? { name, value: store.get(name)! } : undefined),
    set: (name: string, value: string) => {
      store.set(name, value);
    },
    delete: (name: string) => {
      store.delete(name);
    },
  }),
}));

import { activateSessionRole, createSession, persistSessionAuthTokens } from "@/lib/session";
import { SESSION_COOKIE_NAME, signSessionToken, verifySessionToken } from "@/lib/auth/session-token";
import type { AuthTokens } from "@/shared/types/auth";

const USER_ID = "11111111-1111-1111-1111-111111111111";
const AUTH: AuthTokens = { accessToken: "access-1", refreshToken: "refresh-1", deviceId: "device-1" };

describe("会话内嵌令牌对（P0-2 子束 1）", () => {
  beforeEach(() => {
    store.clear();
  });

  it("带令牌创建会话 → JWT 往返后令牌对原样可读", async () => {
    await createSession(USER_ID, ["teacher"], "teacher", AUTH);

    const payload = await verifySessionToken(store.get(SESSION_COOKIE_NAME));
    expect(payload?.auth).toEqual(AUTH);
  });

  it("不带令牌（legacy）→ claim 不含 auth 字段，会话与改造前一致", async () => {
    await createSession(USER_ID, ["teacher"], "teacher");

    const raw = store.get(SESSION_COOKIE_NAME)!;
    const claims = JSON.parse(Buffer.from(raw.split(".")[1]!, "base64url").toString("utf8"));
    expect(claims).not.toHaveProperty("auth");
    expect((await verifySessionToken(raw))?.auth).toBeUndefined();
  });

  it("换角色保留令牌对（角色选择页的第二次请求仍带令牌）", async () => {
    await createSession(USER_ID, ["teacher", "student"], "teacher", AUTH);

    const activated = await activateSessionRole("student");

    expect(activated?.role).toBe("student");
    const payload = await verifySessionToken(store.get(SESSION_COOKIE_NAME));
    expect(payload?.role).toBe("student");
    expect(payload?.auth).toEqual(AUTH);
  });

  it("续期写回：更换令牌对、保留原到期时间", async () => {
    await createSession(USER_ID, ["teacher"], "teacher", AUTH);
    const before = await verifySessionToken(store.get(SESSION_COOKIE_NAME));
    const refreshed: AuthTokens = { accessToken: "access-2", refreshToken: "refresh-2", deviceId: "device-1" };

    expect(await persistSessionAuthTokens(refreshed)).toBe(true);

    const after = await verifySessionToken(store.get(SESSION_COOKIE_NAME));
    expect(after?.auth).toEqual(refreshed);
    expect(after?.expiresAt.getTime()).toBe(before?.expiresAt.getTime());
  });

  it("会话不在（未登录 / 已过期）→ 续期写回返回 false 且不写 cookie", async () => {
    expect(await persistSessionAuthTokens(AUTH)).toBe(false);
    expect(store.has(SESSION_COOKIE_NAME)).toBe(false);
  });

  it("坏形状的 auth（只带 access）→ 视为无令牌而非作废会话", async () => {
    // 模拟我方一次序列化 bug：字段在场但形状不符。会话本身仍合法（签名正确、未过期）。
    const token = await signSessionToken({
      userId: USER_ID,
      role: "teacher",
      roles: ["teacher"],
      expiresAt: new Date(Date.now() + 60_000),
      auth: { accessToken: "only-access" } as unknown as AuthTokens,
    });

    const payload = await verifySessionToken(token);

    expect(payload).not.toBeNull();
    expect(payload?.auth).toBeUndefined();
  });

  it("Cookie 体积预算：内嵌一对令牌后仍远低于 4KB 上限（D1 决策的实测口径）", async () => {
    // 「真实量级」的假令牌：各 ~510 字符（后端 HS256 令牌实际约 300~400 字符）；
    // 留出余量即可，本测试锁的是「量级」而不是精确长度。
    const token = (prefix: string) => `${prefix}.${"x".repeat(500)}`;
    await createSession(USER_ID, ["teacher"], "teacher", {
      accessToken: token("access"),
      refreshToken: token("refresh"),
      deviceId: "device-1",
    });

    expect(store.get(SESSION_COOKIE_NAME)!.length).toBeLessThan(4096);
  });
});
