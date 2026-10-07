import { sm2, sm3, sm4 } from "sm-crypto";
import { backendAdminJson, BackendResponseError } from "@/lib/backend-api";
import { BffError } from "@/lib/bff";
import { requiredSecretEnv } from "@/lib/server-env";
import type { LoginRole, SecureLoginEnvelope } from "@/lib/auth/secure-login";
import { deriveSm2Keypair } from "@/lib/auth/sm2-keypair";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.auth");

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
  /** 两步验证码：仅第二步提交时由客户端携带（参与 SM3 摘要）。 */
  totpCode?: string;
}

const AUTH_SM2_SEED = process.env.AUTH_SM2_SEED;
let keypair: { publicKey: string; privateKey: string } | undefined;

function getKeypair() {
  keypair ??= deriveSm2Keypair(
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

/**
 * 签发一次性登录挑战（P1-12）。
 *
 * <p>挑战状态存在后端共享存储（{@code sys_auth_challenge}），不再是本进程的 Map ——
 * 多实例部署时任何实例都能消费；过期行由后端写入路径清理。
 */
export async function createAuthChallenge(role: LoginRole) {
  const challengeId = randomHex(16);
  const nonce = randomHex(16);
  const expiresAt = Date.now() + 2 * 60 * 1000;

  await backendAdminJson<void>("/api/admin/auth/challenges", {
    method: "POST",
    body: JSON.stringify({
      challengeId,
      nonce,
      role,
      expiresAt: new Date(expiresAt).toISOString(),
    }),
  });

  return {
    challengeId,
    nonce,
    publicKey: getKeypair().publicKey,
    expiresAt: new Date(expiresAt).toISOString(),
    sessionPolicy: "single-device" as const,
  };
}

/**
 * 消费挑战（一次性）：未命中 / 已过期都映射为「挑战已过期」。
 *
 * <p><b>先消费、后解密</b>：并发提交同一 challengeId 时只有一方拿得到挑战记录，
 * 重放由后端数据库的原子消费挡住。代价是「信封校验失败也会烧掉挑战」——
 * 客户端重新取一次挑战即可，这是安全侧更保守的取舍。
 *
 * <p>复盘修正（P1-12）：未命中抛 {@link BffError#badRequest}，让「挑战已过期」以
 * 400 + 具体文案抵达客户端；此前抛裸 Error 会被 withBff 归一成 500 + 兜底文案，
 * 并在服务端记成 unexpected error。
 */
async function consumeChallenge(challengeId: string) {
  try {
    return await backendAdminJson<{ nonce: string; role: string }>(
      `/api/admin/auth/challenges/${encodeURIComponent(challengeId)}/consume`,
      { method: "POST" },
    );
  } catch (error) {
    if (error instanceof BackendResponseError && error.status === 404) {
      throw BffError.badRequest(t("challengeExpired"));
    }
    throw error;
  }
}

export async function decryptLoginEnvelope(envelope: SecureLoginEnvelope): Promise<DecryptedCredentialPayload> {
  if (envelope.algorithm !== "SM2-SM4" || envelope.cipherMode !== "C1C3C2") {
    throw BffError.badRequest(t("cryptoUnsupported"));
  }

  const challenge = await consumeChallenge(envelope.challengeId);

  const keyMaterialText = sm2.doDecrypt(envelope.encryptedKey, getKeypair().privateKey, 1);
  const keyMaterial = JSON.parse(String(keyMaterialText)) as { key: string; iv: string };
  const payloadText = sm4.decrypt(envelope.encryptedPayload, keyMaterial.key, {
    mode: "cbc",
    iv: keyMaterial.iv,
  }) as string;
  const payload = JSON.parse(payloadText) as DecryptedCredentialPayload;
  const digest = sm3(`${payload.challengeId}.${payload.nonce}.${payloadText}`);

  if (digest !== envelope.digest || payload.nonce !== challenge.nonce || payload.role !== challenge.role) {
    throw BffError.badRequest(t("integrityFailed"));
  }

  return payload;
}
