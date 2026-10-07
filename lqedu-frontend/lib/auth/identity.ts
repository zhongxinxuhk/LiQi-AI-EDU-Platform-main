import "server-only";
import { backendJson } from "@/lib/backend-api";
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

  return backendJson<AuthenticatedIdentity>("/api/auth/password-login", {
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
}
