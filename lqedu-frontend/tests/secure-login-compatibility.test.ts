import { afterAll, afterEach, beforeAll, beforeEach, describe, expect, it, vi } from "vitest";
import { createSecureLoginEnvelope } from "@/lib/auth/secure-login";
import { BackendResponseError } from "@/lib/backend-api";

const { backend } = vi.hoisted(() => ({ backend: vi.fn() }));
vi.mock("@/lib/backend-api", async (importOriginal) => ({
  ...await importOriginal<typeof import("@/lib/backend-api")>(),
  backendAdminJson: backend,
}));

let server: typeof import("@/lib/auth/server-crypto");
beforeAll(async () => {
  vi.stubEnv("AUTH_SM2_SEED", "unit-test-login-compatibility-0123456789");
  server = await import("@/lib/auth/server-crypto");
});
afterAll(() => vi.unstubAllEnvs());
afterEach(() => vi.unstubAllGlobals());

beforeEach(() => {
  const storage = new Map<string, string>();
  vi.stubGlobal("localStorage", {
    getItem: (key: string) => storage.get(key) ?? null,
    setItem: (key: string, value: string) => storage.set(key, value),
  });
  vi.stubGlobal("navigator", { platform: "test-platform", userAgent: "test Chrome" });
  // 只替代后端挑战存储；浏览器侧与服务端的 SM2/SM3/SM4 均使用真实实现。
  const challenges = new Map<string, { nonce: string; role: string }>();
  backend.mockReset().mockImplementation(async (url: string, options: RequestInit) => {
    if (url === "/api/admin/auth/challenges") {
      const data = JSON.parse(String(options.body));
      challenges.set(data.challengeId, { nonce: data.nonce, role: data.role });
      return;
    }
    const id = /\/challenges\/([^/]+)\/consume$/.exec(url)?.[1];
    const challenge = id ? challenges.get(id) : undefined;
    if (!id || !challenge) throw new BackendResponseError(404, "Challenge missing");
    challenges.delete(id);
    return challenge;
  });
});

describe("依赖升级后的真实登录加密兼容性", () => {
  it.each(["student", "teacher", "admin"] as const)("%s 挑战、加密、解密往返保留凭据与两步验证码", async (role) => {
    const challenge = await server.createAuthChallenge(role);
    const envelope = await createSecureLoginEnvelope({
      username: "测试账号", password: "synthetic-password-中文", role,
      remember: true, challenge, totpCode: "123456",
    });
    expect(await server.decryptLoginEnvelope(envelope)).toMatchObject({
      username: "测试账号", password: "synthetic-password-中文", role,
      remember: true, challengeId: challenge.challengeId, nonce: challenge.nonce, totpCode: "123456",
    });
    await expect(server.decryptLoginEnvelope(envelope)).rejects.toMatchObject({ status: 400 });
  });

  it("篡改摘要被拒绝且挑战不能被再次消费", async () => {
    const challenge = await server.createAuthChallenge("student");
    const envelope = await createSecureLoginEnvelope({ username: "student", password: "fixture", role: "student", remember: false, challenge });
    const changed = { ...envelope, digest: (envelope.digest[0] === "0" ? "1" : "0") + envelope.digest.slice(1) };
    await expect(server.decryptLoginEnvelope(changed)).rejects.toMatchObject({ status: 400 });
    await expect(server.decryptLoginEnvelope(envelope)).rejects.toMatchObject({ status: 400 });
  });

  it("加密载荷角色与服务端挑战角色不一致时拒绝", async () => {
    const challenge = await server.createAuthChallenge("student");
    const envelope = await createSecureLoginEnvelope({ username: "student", password: "fixture", role: "admin", remember: false, challenge });
    await expect(server.decryptLoginEnvelope(envelope)).rejects.toMatchObject({ status: 400 });
  });
});
