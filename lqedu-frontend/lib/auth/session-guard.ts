import type { LoginRole } from "@/lib/auth/secure-login";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.auth");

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
        message: t("deviceConflict"),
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
