import { SignJWT, jwtVerify } from "jose";
import type { JWTPayload } from "jose";
import { requiredSecretEnv } from "@/lib/server-env";
import type { SessionPayload, UserRole } from "@/shared/types/auth";

const SESSION_SECRET = process.env.SESSION_SECRET;
let encodedKey: Uint8Array | undefined;

export const SESSION_COOKIE_NAME = "session";
export const SESSION_EXPIRY_MS = 7 * 24 * 60 * 60 * 1000;

type RawSessionPayload = JWTPayload & {
  userId?: unknown;
  role?: unknown;
  roles?: unknown;
  expiresAt?: unknown;
};

function isUserRole(role: unknown): role is UserRole {
  return typeof role === "string"
    && ["student", "teacher", "admin", "researcher", "mentor", "auditor"].includes(role);
}

function normalizeExpiresAt(value: unknown): Date | null {
  if (value instanceof Date) {
    return Number.isNaN(value.getTime()) ? null : value;
  }

  if (typeof value === "string" || typeof value === "number") {
    const expiresAt = new Date(value);
    return Number.isNaN(expiresAt.getTime()) ? null : expiresAt;
  }

  return null;
}

function normalizePayload(payload: RawSessionPayload): SessionPayload | null {
  if (typeof payload.userId !== "string") {
    return null;
  }

  const roles = Array.isArray(payload.roles) ? payload.roles.filter(isUserRole) : [];
  if (roles.length === 0) {
    return null;
  }

  const role = payload.role === null || payload.role === undefined
    ? null
    : isUserRole(payload.role)
      ? payload.role
      : null;
  const expiresAt = normalizeExpiresAt(payload.expiresAt);

  if (!expiresAt || expiresAt.getTime() <= Date.now()) {
    return null;
  }

  return {
    userId: payload.userId,
    role,
    roles,
    expiresAt,
  };
}

function getEncodedKey() {
  encodedKey ??= new TextEncoder().encode(
    requiredSecretEnv(SESSION_SECRET, "SESSION_SECRET", {
      minLength: 32,
      developmentFallback: "lqedu-dev-secret-key-change-in-production",
    }),
  );
  return encodedKey;
}

export async function signSessionToken(payload: SessionPayload): Promise<string> {
  return new SignJWT({
    userId: payload.userId,
    role: payload.role,
    roles: payload.roles,
    expiresAt: payload.expiresAt.toISOString(),
  })
    .setProtectedHeader({ alg: "HS256" })
    .setIssuedAt()
    .setExpirationTime("7d")
    .sign(getEncodedKey());
}

export async function verifySessionToken(session: string | undefined = ""): Promise<SessionPayload | null> {
  if (!session) {
    return null;
  }

  try {
    const { payload } = await jwtVerify(session, getEncodedKey(), {
      algorithms: ["HS256"],
    });
    return normalizePayload(payload as RawSessionPayload);
  } catch {
    return null;
  }
}
