import { sm2, sm3, sm4 } from "sm-crypto";
import type { LoginRole, SecureLoginEnvelope } from "@/lib/auth/secure-login";

interface ChallengeRecord {
  challengeId: string;
  nonce: string;
  role: LoginRole;
  expiresAt: number;
}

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

function serverSecret(name: string, developmentFallback: string) {
  const value = process.env[name];
  if (value) {
    return value;
  }
  if (process.env.NODE_ENV === "production") {
    throw new Error(`Missing required frontend server secret: ${name}`);
  }
  return developmentFallback;
}

const keypair = sm2.generateKeyPairHex(serverSecret("AUTH_SM2_SEED", "lqedu-auth-dev-sm2-seed"));
const challenges = new Map<string, ChallengeRecord>();

function randomHex(bytes: number) {
  const values = new Uint8Array(bytes);
  crypto.getRandomValues(values);
  return Array.from(values, (value) => value.toString(16).padStart(2, "0")).join("");
}

export function createAuthChallenge(role: LoginRole) {
  const challengeId = randomHex(16);
  const nonce = randomHex(16);
  const expiresAt = Date.now() + 2 * 60 * 1000;

  challenges.set(challengeId, {
    challengeId,
    nonce,
    role,
    expiresAt,
  });

  return {
    challengeId,
    nonce,
    publicKey: keypair.publicKey,
    expiresAt: new Date(expiresAt).toISOString(),
    sessionPolicy: "single-device" as const,
  };
}

export function decryptLoginEnvelope(envelope: SecureLoginEnvelope): DecryptedCredentialPayload {
  if (envelope.algorithm !== "SM2-SM4" || envelope.cipherMode !== "C1C3C2") {
    throw new Error("不支持的登录加密算法。");
  }

  const challenge = challenges.get(envelope.challengeId);
  if (!challenge || challenge.expiresAt < Date.now()) {
    throw new Error("认证挑战已过期，请刷新后重试。");
  }

  const keyMaterialText = sm2.doDecrypt(envelope.encryptedKey, keypair.privateKey, 1);
  const keyMaterial = JSON.parse(String(keyMaterialText)) as { key: string; iv: string };
  const payloadText = sm4.decrypt(envelope.encryptedPayload, keyMaterial.key, {
    mode: "cbc",
    iv: keyMaterial.iv,
  }) as string;
  const payload = JSON.parse(payloadText) as DecryptedCredentialPayload;
  const digest = sm3(`${payload.challengeId}.${payload.nonce}.${payloadText}`);

  if (digest !== envelope.digest || payload.nonce !== challenge.nonce || payload.role !== challenge.role) {
    throw new Error("登录报文完整性校验失败。");
  }

  challenges.delete(envelope.challengeId);
  return payload;
}
