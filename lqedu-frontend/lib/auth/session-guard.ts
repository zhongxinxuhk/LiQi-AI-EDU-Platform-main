import { backendAdminFetch } from "@/lib/backend-api";
import { BffError } from "@/lib/bff";
import type { LoginRole } from "@/lib/auth/secure-login";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.auth");

interface SessionConflict {
  code: "SESSION_CONFLICT";
  message: string;
  deviceLabel?: string;
  lastSeenAt?: string;
}

/**
 * 单设备登录守卫（P1-12）：状态在后端共享存储（{@code sys_auth_active_login}），
 * 不再是本进程的 Map —— 多实例部署时各节点看到同一份占用；过期占用由后端
 * 按「最近登录 + 7 天」释放（旧实现的内存记录永不释放）。
 *
 * <p>文案仍在这里生成（i18n 归前端），后端只回结构与事实
 * （占用方设备标识 / 最近登录时间）。
 */
export async function verifySingleDeviceLogin({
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
}): Promise<{ ok: true } | { ok: false; conflict: SessionConflict }> {
  const response = await backendAdminFetch("/api/admin/auth/session-guard", {
    method: "POST",
    body: JSON.stringify({ username, role, deviceId, deviceLabel, replaceExisting }),
  });

  if (response.status === 409) {
    const body = (await response.json().catch(() => ({}))) as {
      deviceLabel?: string;
      lastSeenAt?: string;
    };
    return {
      ok: false as const,
      conflict: {
        code: "SESSION_CONFLICT" as const,
        message: t("deviceConflict"),
        deviceLabel: body.deviceLabel,
        lastSeenAt: body.lastSeenAt,
      },
    };
  }

  if (!response.ok) {
    const body = (await response.json().catch(() => ({}))) as { message?: string };
    throw BffError.upstream(
      response.status,
      typeof body.message === "string" ? body.message : t("loginFailedShort"),
    );
  }

  return { ok: true as const };
}
