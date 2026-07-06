import "server-only";
import { backendJson } from "@/lib/backend-api";
import type { UserRole } from "@/shared/types/auth";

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
}: {
  username: string;
  password: string;
}): Promise<AuthenticatedIdentity> {
  if (!username.trim() || !password) {
    throw new Error("账号和密码不能为空。");
  }

  return backendJson<AuthenticatedIdentity>("/api/auth/password-login", {
    method: "POST",
    body: JSON.stringify({
      username: username.trim(),
      password,
    }),
  });
}
