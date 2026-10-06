import { sm2, sm3, sm4 } from "sm-crypto";
import { requiredSecretEnv } from "@/lib/server-env";
import type { LoginRole, SecureLoginEnvelope } from "@/lib/auth/secure-login";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.auth");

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

const AUTH_SM2_SEED = process.env.AUTH_SM2_SEED;
let keypair: { publicKey: string; privateKey: string } | undefined;
const challenges = new Map<string, ChallengeRecord>();

function getKeypair() {
  keypair ??= sm2.generateKeyPairHex(
    requiredSecretEnv(AUTH_SM2_SEED, "AUTH_SM2_SEED", {
      minLength: 16,
      developmentFallback: "lqedu-auth-dev-sm2-seed",
    }),
  );
  return keypair;
}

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
    publicKey: getKeypair().publicKey,
    expiresAt: new Date(expiresAt).toISOString(),
    sessionPolicy: "single-device" as const,
  };
}

export function decryptLoginEnvelope(envelope: SecureLoginEnvelope): DecryptedCredentialPayload {
  if (envelope.algorithm !== "SM2-SM4" || envelope.cipherMode !== "C1C3C2") {
    throw new Error(t("cryptoUnsupported"));
  }

  const challenge = challenges.get(envelope.challengeId);
  if (!challenge || challenge.expiresAt < Date.now()) {
    throw new Error(t("challengeExpired"));
  }

  const keyMaterialText = sm2.doDecrypt(envelope.encryptedKey, getKeypair().privateKey, 1);
  const keyMaterial = JSON.parse(String(keyMaterialText)) as { key: string; iv: string };
  const payloadText = sm4.decrypt(envelope.encryptedPayload, keyMaterial.key, {
    mode: "cbc",
    iv: keyMaterial.iv,
  }) as string;
  const payload = JSON.parse(payloadText) as DecryptedCredentialPayload;
  const digest = sm3(`${payload.challengeId}.${payload.nonce}.${payloadText}`);

  if (digest !== envelope.digest || payload.nonce !== challenge.nonce || payload.role !== challenge.role) {
    throw new Error(t("integrityFailed"));
  }

  challenges.delete(envelope.challengeId);
  return payload;
}
