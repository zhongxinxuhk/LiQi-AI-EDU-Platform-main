import { NextResponse } from "next/server";
import { backendAdminFetch } from "@/lib/backend-api";
import { requireAdminSession } from "@/lib/auth/admin-guard";
import { withBff } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.system");


/**
 * 中间件健康转发。
 *
 * <p>后端 {@code MiddlewareHealthController} 在存在 DOWN 组件时返回
 * <b>503 Service Unavailable</b>——这是「有组件降级」的正常业务语义，
 * 不是调用失败。因此本路由不能用 {@code backendAdminJson}（它会把
 * 非 2xx 直接抛错），而要走原始 fetch 并把 503 归一为 200，
 * 由页面按 {@code status} 字段渲染降级态。
 */
export const GET = withBff(async () => {
  await requireAdminSession();

  const response = await backendAdminFetch("/api/system/middleware/health");
  const body = await response.json().catch(() => null);

  if (!response.ok && response.status !== 503) {
    return NextResponse.json(
      { message: t("healthCheckFailed", { status: response.status }) },
      { status: response.status === 401 || response.status === 403 ? 403 : 400 },
    );
  }

  return NextResponse.json(
    body ?? { status: "UNKNOWN", checkedAt: null, components: [] },
  );
}, t("healthLoadFailed"));
