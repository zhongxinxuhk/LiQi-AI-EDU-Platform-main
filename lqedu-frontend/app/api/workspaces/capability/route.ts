import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { requireRole, withBff } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.workspaces");


/** 实验环境能力声明转发：容器平台未接入时 available=false，页面据此禁用启动并显式提示。 */
export const GET = withBff(async () => {
  await requireRole("student");
  return NextResponse.json(await backendAdminJson("/api/workspaces/capability"));
}, t("capabilityLoadFailed"));
