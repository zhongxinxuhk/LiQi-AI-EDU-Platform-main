import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { requireAdminSession } from "@/lib/auth/admin-guard";
import { withBff } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.admin");

/**
 * 管理端数据看板聚合转发。
 *
 * <p>对应方案文档 §4.1「管理·数据看板」新增聚合接口，把原先由前端发起的
 * 多次计数请求收敛为一次调用，避免 N+1。
 */
export const GET = withBff(async () => {
  await requireAdminSession();
  return NextResponse.json(await backendAdminJson("/api/admin/dashboard/summary"));
}, t("dashboardLoadFailed"));
