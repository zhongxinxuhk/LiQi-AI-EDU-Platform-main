import { describe, expect, it } from "vitest";
import { SignJWT } from "jose";
import { issueTwoFactorTicket, verifyTwoFactorTicket } from "@/lib/auth/two-factor-ticket";
import { signSessionToken } from "@/lib/auth/session-token";

const CLAIMS = {
  userId: "11111111-1111-1111-1111-111111111111",
  deviceId: "device-aaaa",
};

describe("two-factor-ticket（两步验证已通过短时票据）", () => {
  it("合法票据往返：userId / deviceId 原样命中", async () => {
    const token = await issueTwoFactorTicket(CLAIMS);
    const claims = await verifyTwoFactorTicket(token, { deviceId: CLAIMS.deviceId });
    expect(claims).toEqual(CLAIMS);
  });

  it("空票直接失败（fail-closed）", async () => {
    expect(await verifyTwoFactorTicket(undefined, { deviceId: CLAIMS.deviceId })).toBeNull();
    expect(await verifyTwoFactorTicket("", { deviceId: CLAIMS.deviceId })).toBeNull();
  });

  it("过期票据失败", async () => {
    const token = await issueTwoFactorTicket(CLAIMS, { ttlSeconds: -30 });
    expect(await verifyTwoFactorTicket(token, { deviceId: CLAIMS.deviceId })).toBeNull();
  });

  it("篡改签名失败", async () => {
    const token = await issueTwoFactorTicket(CLAIMS);
    // 必须按字节篡改：直接替换 base64url 末位字符会踩「补位比特」——末位仅 4 位有效数据，
    // 原末位恰为 A-D 时换成 A/B 解码字节不变，签名仍合法（历史偶发 ~8% 假失败的根因）。
    const [header, payload, signature] = token.split(".");
    const signatureBytes = Buffer.from(signature, "base64url");
    signatureBytes[0] ^= 0x01;
    const tampered = [header, payload, signatureBytes.toString("base64url")].join(".");
    expect(tampered).not.toBe(token);
    expect(await verifyTwoFactorTicket(tampered, { deviceId: CLAIMS.deviceId })).toBeNull();
  });

  it("换设备（deviceId 不匹配）失败", async () => {
    const token = await issueTwoFactorTicket(CLAIMS);
    expect(await verifyTwoFactorTicket(token, { deviceId: "device-bbbb" })).toBeNull();
  });

  it("不同密钥签发的同载体票据失败", async () => {
    const forged = await new SignJWT({ uid: CLAIMS.userId, did: CLAIMS.deviceId })
      .setProtectedHeader({ alg: "HS256", typ: "JWT" })
      .setIssuer("lqedu-two-factor-ticket")
      .setAudience("lqedu-login-replace")
      .setIssuedAt()
      .setExpirationTime(Math.floor(Date.now() / 1000) + 300)
      .sign(new TextEncoder().encode("another-32-byte-secret-padding-000"));
    expect(await verifyTwoFactorTicket(forged, { deviceId: CLAIMS.deviceId })).toBeNull();
  });

  it("会话令牌不能冒充票据（跨协议拒绝）", async () => {
    const sessionToken = await signSessionToken({
      userId: CLAIMS.userId,
      role: "student",
      roles: ["student"],
      expiresAt: new Date(Date.now() + 60_000),
    });
    expect(await verifyTwoFactorTicket(sessionToken, { deviceId: CLAIMS.deviceId })).toBeNull();
  });
});