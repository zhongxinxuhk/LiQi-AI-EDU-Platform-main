import type { LoginRole } from "@/lib/auth/secure-login";

interface ActiveLogin {
  username: string;
  role: LoginRole;
  deviceId: string;
  deviceLabel: string;
  lastSeenAt: string;
}

const activeLogins = new Map<string, ActiveLogin>();

function keyOf(username: string, role: LoginRole) {
  return `${role}:${username.trim().toLowerCase()}`;
}

export function verifySingleDeviceLogin({
  username,
  role,
  deviceId,
  deviceLabel,
  replaceExisting,
}: {
  username: string;
  role: LoginRole;
  deviceId: string;
  deviceLabel: string;
  replaceExisting: boolean;
}) {
  const key = keyOf(username, role);
  const existing = activeLogins.get(key);

  if (existing && existing.deviceId !== deviceId && !replaceExisting) {
    return {
      ok: false as const,
      conflict: {
        code: "SESSION_CONFLICT" as const,
        message: "该账号已在其他设备登录。为避免多地登录，请确认是否替换原会话。",
        deviceLabel: existing.deviceLabel,
        lastSeenAt: existing.lastSeenAt,
      },
    };
  }

  activeLogins.set(key, {
    username,
    role,
    deviceId,
    deviceLabel,
    lastSeenAt: new Date().toISOString(),
  });

  return { ok: true as const };
}
