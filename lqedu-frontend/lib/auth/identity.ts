import "server-only";
import type { UserRole } from "@/shared/types/auth";

export type AuthRole = Extract<UserRole, "student" | "teacher" | "admin">;

export interface AuthenticatedIdentity {
  userId: string;
  roles: AuthRole[];
}

const AUTH_ROLES: AuthRole[] = ["student", "teacher", "admin"];

const DEV_ROLE_DIRECTORY: Record<string, AuthRole[]> = {
  multi: ["student", "teacher"],
  "all-role": ["student", "teacher", "admin"],
  "teacher-admin": ["teacher", "admin"],
  "student-teacher": ["student", "teacher"],
};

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
  const normalized = username.trim().toLowerCase();

  if (!normalized || !password) {
    throw new Error("账号和密码不能为空。");
  }

  return {
    userId: username.trim(),
    roles: resolveRoles(normalized),
  };
}

function resolveRoles(normalizedUsername: string): AuthRole[] {
  const devRoles = DEV_ROLE_DIRECTORY[normalizedUsername];
  if (devRoles) {
    return devRoles;
  }

  if (normalizedUsername.startsWith("a") || normalizedUsername.includes("admin")) {
    return ["admin"];
  }

  if (
    normalizedUsername.startsWith("t") ||
    normalizedUsername.includes("teacher") ||
    normalizedUsername.includes("staff")
  ) {
    return ["teacher"];
  }

  return ["student"];
}
