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
  headers,
}: {
  username: string;
  password: string;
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
    }),
  });
}
