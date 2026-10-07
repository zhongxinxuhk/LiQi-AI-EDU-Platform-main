"use client";

import { sm2, sm3, sm4 } from "sm-crypto";
import { getTranslations } from "@/lib/static-translations";
import type { UserRole } from "@/shared/types/auth";

const t = getTranslations("Api.auth");

export type LoginRole = Extract<UserRole, "student" | "teacher" | "admin">;

export interface AuthChallenge {
  challengeId: string;
  publicKey: string;
  nonce: string;
  expiresAt: string;
  sessionPolicy: "single-device" | "allow-multiple";
}

export interface SecureLoginEnvelope {
  challengeId: string;
  algorithm: "SM2-SM4";
  cipherMode: "C1C3C2";
  encryptedKey: string;
  encryptedPayload: string;
  digest: string;
}

export interface LoginConflict {
  code: "SESSION_CONFLICT";
  message: string;
  deviceLabel?: string;
  lastSeenAt?: string;
  /**
   * 「替换会话」重试专用短时票据：由 BFF 在 409 响应里签发（两步验证已通过），
   * 重试时原样带回即可免二次要码；不能由客户端构造（服务端验签 + 绑定账号/设备）。
   */
  twoFactorTicket?: string;
}

interface CredentialPayload {
  username: string;
  password: string;
  role: LoginRole;
  deviceId: string;
  deviceLabel: string;
  remember: boolean;
  challengeId: string;
  nonce: string;
  issuedAt: string;
  /** 两步验证码：仅第二步提交时携带；参与 SM3 摘要，防中途篡改。 */
  totpCode?: string;
}

/** 登录接口成功响应：正常登录带跳转信息；两步验证账号第一步回 requiresTwoFactor。 */
export type SecureLoginResult =
  | { requiresTwoFactor: true; message?: string }
  | {
      requiresTwoFactor?: false;
      success: boolean;
      roles: string[];
      requiresRoleSelection: boolean;
      redirectTo: string;
    };

function randomHex(bytes: number) {
  const values = new Uint8Array(bytes);
  crypto.getRandomValues(values);
  return Array.from(values, (value) => value.toString(16).padStart(2, "0")).join("");
}

export async function getDeviceId() {
  const key = "lqedu_device_id";
  const existing = localStorage.getItem(key);
  if (existing) return existing;

  const deviceId = randomHex(16);
  localStorage.setItem(key, deviceId);
  return deviceId;
}

export function getDeviceLabel() {
  const platform = navigator.platform || "Unknown";
  const browser = navigator.userAgent.includes("Edg")
    ? "Edge"
    : navigator.userAgent.includes("Chrome")
      ? "Chrome"
      : navigator.userAgent.includes("Safari")
        ? "Safari"
        : "Browser";

  return `${browser} / ${platform}`;
}

export async function fetchAuthChallenge(role: LoginRole): Promise<AuthChallenge> {
  const response = await fetch(`/api/auth/challenge?role=${role}`, {
    cache: "no-store",
    credentials: "include",
  });

  if (!response.ok) {
    throw new Error(t("challengeFetchFailed"));
  }

  return response.json();
}

export async function createSecureLoginEnvelope({
  username,
  password,
  role,
  remember,
  challenge,
  totpCode,
}: {
  username: string;
  password: string;
  role: LoginRole;
  remember: boolean;
  challenge: AuthChallenge;
  totpCode?: string;
}): Promise<SecureLoginEnvelope> {
  if (!sm2.verifyPublicKey(challenge.publicKey)) {
    throw new Error(t("publicKeyInvalid"));
  }

  const sm4Key = randomHex(16);
  const iv = randomHex(16);
  const payload: CredentialPayload = {
    username,
    password,
    role,
    remember,
    challengeId: challenge.challengeId,
    nonce: challenge.nonce,
    deviceId: await getDeviceId(),
    deviceLabel: getDeviceLabel(),
    issuedAt: new Date().toISOString(),
    ...(totpCode ? { totpCode } : {}),
  };

  const payloadText = JSON.stringify(payload);
  const encryptedPayload = sm4.encrypt(payloadText, sm4Key, {
    mode: "cbc",
    iv,
  }) as string;

  return {
    challengeId: challenge.challengeId,
    algorithm: "SM2-SM4",
    cipherMode: "C1C3C2",
    encryptedKey: sm2.doEncrypt(JSON.stringify({ key: sm4Key, iv }), challenge.publicKey, 1),
    encryptedPayload,
    digest: sm3(`${challenge.challengeId}.${challenge.nonce}.${payloadText}`),
  };
}

export async function submitSecureLogin({
  envelope,
  replaceExisting,
  twoFactorTicket,
}: {
  envelope: SecureLoginEnvelope;
  replaceExisting: boolean;
  /** 409 冲突响应下发的短时票据；「替换会话」重试时原样带回。 */
  twoFactorTicket?: string;
}) {
  const response = await fetch("/api/auth/login", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    credentials: "include",
    body: JSON.stringify({
      envelope,
      conflictStrategy: replaceExisting ? "replace" : "reject",
      ...(twoFactorTicket ? { twoFactorTicket } : {}),
    }),
  });

  if (response.status === 409) {
    return {
      ok: false as const,
      conflict: (await response.json()) as LoginConflict,
    };
  }

  if (!response.ok) {
    const body = await response.json().catch(() => ({ message: t("loginFailed") }));
    throw new Error(body.message ?? t("loginFailed"));
  }

  return {
    ok: true as const,
    data: (await response.json()) as SecureLoginResult,
  };
}
