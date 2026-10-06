import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { requireAdminSession } from "@/lib/auth/admin-guard";
import { withBff } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.admin");

export const POST = withBff(async (request: Request) => {
  await requireAdminSession();
  const body = await request.json() as { serverId?: string; testEmail?: string };
  return NextResponse.json(await backendAdminJson("/api/admin/iam/smtp/test", {
    method: "POST",
    body: JSON.stringify({ serverId: body.serverId, testEmail: body.testEmail }),
  }));
}, t("smtpTestFailed"));
