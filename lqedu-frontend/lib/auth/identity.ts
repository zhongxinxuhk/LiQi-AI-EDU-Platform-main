import "server-only";
import { BackendShapeError, backendJson } from "@/lib/backend-api";
import { getTranslations } from "@/lib/static-translations";
import type { UserRole } from "@/shared/types/auth";

const t = getTranslations("Api.auth");

export type AuthRole = Extract<UserRole, "student" | "teacher" | "admin">;

export interface AuthenticatedIdentity {
  userId: string;
  username: string;
  roles: AuthRole[];
  status: string;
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
  return candidate as AuthenticatedIdentity;
}

export async function authenticateIdentity({
  username,
  password,
  totpCode,
  twoFactorProven = false,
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
    }),
  });
  return expectAuthenticatedIdentity(response, "/api/auth/password-login");
}
