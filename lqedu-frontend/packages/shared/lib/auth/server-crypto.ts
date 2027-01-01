import { sm2, sm3, sm4 } from "sm-crypto-v2";
import { getRuntimeConfig } from "@/lib/runtime-config";
import type { LoginRole, SecureLoginEnvelope } from "@/lib/auth/secure-login";

export interface DecryptedCredentialPayload {
  username: string;
  password: string;
  role: LoginRole;
  deviceId: string;
  deviceLabel: string;
  remember: boolean;
  challengeId: string;
  nonce: string;
  issuedAt: string;
}

let cachedSeed: string | undefined;
let keypair: { publicKey: string; privateKey: string } | undefined;
const usedChallengeIds = new Map<string, number>();

function getSeed(): string {
  return getRuntimeConfig().authSm2Seed;
}

function getKeypair() {
  const seed = getSeed();
  if (!keypair || cachedSeed !== seed) {
    cachedSeed = seed;
    // sm-crypto-v2 的自定义随机数透传给 BigInt 构造器，通过 SM3 派生为 256-bit 十六进制整数
    keypair = sm2.generateKeyPairHex(`0x${sm3(seed)}`);
  }
  return keypair;
}

function randomHex(bytes: number) {
  const values = new Uint8Array(bytes);
  crypto.getRandomValues(values);
  return Array.from(values, (value) => value.toString(16).padStart(2, "0")).join("");
}

function signChallenge(rawId: string, nonce: string, role: LoginRole, expiresAt: number): string {
  return sm3(`${rawId}.${nonce}.${role}.${expiresAt}.${getSeed()}`);
}

function pruneUsedChallenges(now: number) {
  if (usedChallengeIds.size < 256) return;
  for (const [id, exp] of usedChallengeIds.entries()) {
    if (exp < now) usedChallengeIds.delete(id);
  }
}

/**
 * 生成无状态多副本兼容的国密认证挑战：
 * challengeId 携带 SM3 签名与过期时间戳，确保在 Nginx 多副本负载均衡下
 * challenge 与 login 命中不同容器副本时仍可严格完成校验并防重放。
 */
export function createAuthChallenge(role: LoginRole) {
  const rawId = randomHex(12);
  const nonce = randomHex(16);
  const expiresAt = Date.now() + 2 * 60 * 1000;
  const sig = signChallenge(rawId, nonce, role, expiresAt);
  const challengeId = `${rawId}.${expiresAt}.${sig}`;

  return {
    challengeId,
    nonce,
    publicKey: getKeypair().publicKey,
    expiresAt: new Date(expiresAt).toISOString(),
    sessionPolicy: "single-device" as const,
  };
}

export function decryptLoginEnvelope(envelope: SecureLoginEnvelope): DecryptedCredentialPayload {
  if (envelope.algorithm !== "SM2-SM4" || envelope.cipherMode !== "C1C3C2") {
    throw new Error("不支持的登录加密算法。");
  }

  const parts = String(envelope.challengeId || "").split(".");
  if (parts.length !== 3) {
    throw new Error("认证挑战无效，请刷新后重试。");
  }
  const [rawId, expRaw, sig] = parts;
  const expiresAt = Number(expRaw);
  const now = Date.now();
  if (!rawId || !Number.isFinite(expiresAt) || expiresAt < now) {
    throw new Error("认证挑战已过期，请刷新后重试。");
  }
  if (usedChallengeIds.has(rawId)) {
    throw new Error("认证挑战已被使用，请刷新后重试。");
  }

  const keyMaterialText = sm2.doDecrypt(envelope.encryptedKey, getKeypair().privateKey, 1);
  const keyMaterial = JSON.parse(String(keyMaterialText)) as { key: string; iv: string };
  const payloadText = sm4.decrypt(envelope.encryptedPayload, keyMaterial.key, {
    mode: "cbc",
    iv: keyMaterial.iv,
  }) as string;
  const payload = JSON.parse(payloadText) as DecryptedCredentialPayload;

  const expectedSig = signChallenge(rawId, payload.nonce, payload.role, expiresAt);
  const digest = sm3(`${payload.challengeId}.${payload.nonce}.${payloadText}`);

  if (
    payload.challengeId !== envelope.challengeId ||
    expectedSig !== sig ||
    digest !== envelope.digest
  ) {
    throw new Error("登录报文完整性校验失败。");
  }

  pruneUsedChallenges(now);
  usedChallengeIds.set(rawId, expiresAt);
  return payload;
}
