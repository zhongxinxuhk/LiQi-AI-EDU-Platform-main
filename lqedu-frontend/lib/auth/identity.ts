import "server-only";
import { BackendShapeError, backendJson } from "@/lib/backend-api";
import { getTranslations } from "@/lib/static-translations";
import type { AuthTokens, UserRole } from "@/shared/types/auth";

const t = getTranslations("Api.auth");

export type AuthRole = Extract<UserRole, "student" | "teacher" | "admin">;

export interface AuthenticatedIdentity {
  userId: string;
  username: string;
  roles: AuthRole[];
  status: string;
  /**
   * 后端在 dual / bearer 下附加的用户令牌对（P0-2 子束 1）；legacy 应答没有该字段。
   * 形状校验见 {@link expectAuthenticatedIdentity}。
   */
  authTokens?: AuthTokens;
  rootAdmin?: boolean;
  passwordConfigured?: boolean;
  externalIdentities?: Array<{
    id: string;
    provider: string;
    externalSubjectId?: string;
    providerUserId?: string;
    openId?: string;
    unionId?: string;
    tenantKey?: string;
    employeeNo?: string;
    displayLabel?: string;
    identityNumber?: string;
    schoolName?: string;
    collegeName?: string;
    majorName?: string;
    status?: string;
  }>;
  profile?: {
    displayNameZh?: string;
    displayNameEn?: string;
    avatarUrl?: string;
    mobile?: string;
    email?: string;
    departmentInfo?: string;
    identityNumber?: string;
    schoolName?: string;
    collegeName?: string;
    majorName?: string;
    activeIdentityId?: string;
  };
}

const AUTH_ROLES: AuthRole[] = ["student", "teacher", "admin"];

export function getDefaultRole(roles: AuthRole[]): AuthRole {
  return roles[0] ?? "student";
}

export function isAuthRole(role: string): role is AuthRole {
  return AUTH_ROLES.includes(role as AuthRole);
}

/**
 * 校验并归一 `authTokens` 字段（P0-2 子束 1）。
 *
 * <p>缺字段合法（legacy 应答）；<b>在场但形状不符</b>属上游契约漂移 → 抛
 * {@link BackendShapeError}（由 `lib/bff.ts` 归一到 502）。不能降级为「无令牌」：
 * 那是「后端声称签发了令牌，但 BFF 拿不到」——登录会以半残状态继续，随后的
 * 请求在 dual 下静默退回 Basic、在 bearer 下全线 401，故障点离现场很远。
 */
function normalizeAuthTokens(value: unknown, endpoint: string): AuthTokens | undefined {
  if (value === undefined || value === null) {
    return undefined;
  }

  const candidate = value as Partial<AuthTokens> | null;
  const valid = candidate !== null
    && typeof candidate === "object"
    && typeof candidate.accessToken === "string"
    && candidate.accessToken.length > 0
    && typeof candidate.refreshToken === "string"
    && candidate.refreshToken.length > 0;

  if (!valid) {
    throw new BackendShapeError(`${endpoint} authTokens shape mismatch`);
  }

  return {
    accessToken: candidate.accessToken!,
    refreshToken: candidate.refreshToken!,
  };
}

/**
 * 把身份应答里的令牌对整理成会话 claim 形态，并补上本次登录的设备标识。
 *
 * <p>deviceId 是后端签发令牌时写入的绑定值：登录路由从 SM2 信封内取出后，同时上送
 * 后端（`PasswordLoginRequest.deviceId`）与单设备守卫（P1-12 同一值），并随令牌对写入
 * 会话 —— 透明续期必须回传一致值，换设备即被后端拒绝。注册 / OAuth 回调后端未绑定
 * 设备（deviceId 为 null），此处保持无绑定。
 */
export function toSessionAuthTokens(
  identity: Pick<AuthenticatedIdentity, "authTokens">,
  deviceId?: string,
): AuthTokens | null {
  if (!identity.authTokens) {
    return null;
  }
  return deviceId ? { ...identity.authTokens, deviceId } : identity.authTokens;
}

/**
 * 校验登录 / 注册应答的身份形状（userId 为非空字符串、roles 为字符串数组）。
 *
 * <p>形状不符属<b>上游契约漂移</b> → 抛 {@link BackendShapeError}（由 `lib/bff.ts`
 * 归一到 502）。不校验的话，`identity.roles.includes(...)` 这类解引用会在下游炸成
 * TypeError → 500，「上游故障」被误报成「BFF 缺陷」。
 */
export function expectAuthenticatedIdentity(value: unknown, endpoint: string): AuthenticatedIdentity {
  const candidate = value as Partial<AuthenticatedIdentity> | null;
  const valid = candidate !== null
    && typeof candidate === "object"
    && typeof candidate.userId === "string"
    && candidate.userId.length > 0
    && Array.isArray(candidate.roles)
    && candidate.roles.every((role) => typeof role === "string");
  if (!valid) {
    const observed = candidate === null ? "null" : typeof candidate;
    throw new BackendShapeError(`${endpoint} identity shape mismatch (${observed})`);
  }
  const identity = candidate as AuthenticatedIdentity;
  const authTokens = normalizeAuthTokens(identity.authTokens, endpoint);
  return authTokens ? { ...identity, authTokens } : identity;
}

export async function authenticateIdentity({
  username,
  password,
  totpCode,
  twoFactorProven = false,
  deviceId,
  headers,
}: {
  username: string;
  password: string;
  /** 两步验证码（已开启两步验证的账号第二步提交时携带）。 */
  totpCode?: string;
  /**
   * 调用方已用「两步验证刚通过」的短时票据担保（登录路由的「替换会话」重试专用）：
   * 本次只验密码，不重复拦两步验证。purpose 仍由本函数决定，客户端无法注入。
   */
  twoFactorProven?: boolean;
  /**
   * 设备标识（P0-2 子束 1）：随密码登录上送后端，令牌对据此绑定设备；
   * 与单设备守卫使用的是同一值（登录路由从 SM2 信封内取）。
   */
  deviceId?: string;
  headers?: Record<string, string>;
}): Promise<AuthenticatedIdentity> {
  if (!username.trim() || !password) {
    throw new Error(t("credentialsRequired"));
  }

  const response = await backendJson<unknown>("/api/auth/password-login", {
    method: "POST",
    headers,
    body: JSON.stringify({
      username: username.trim(),
      password,
      // purpose 由 BFF 侧决定，客户端不能注入：
      // - login：正常登录；已开启两步验证的账号若缺码，后端回 TWO_FACTOR_REQUIRED，
      //   由登录路由转成第二步提示（见 app/api/auth/login/route.ts）。
      // - verify-password：仅当登录路由已验签「两步验证刚通过」的短时票据时才使用
      //   （「替换会话」重试）；后端仍会真实验证密码，只跳过两步验证拦截。
      purpose: twoFactorProven ? "verify-password" : "login",
      ...(totpCode ? { totpCode } : {}),
      // P0-2 子束 1：dual / bearer 下后端按该值绑定令牌对（legacy 忽略）。
      ...(deviceId ? { deviceId } : {}),
    }),
  });
  return expectAuthenticatedIdentity(response, "/api/auth/password-login");
}
