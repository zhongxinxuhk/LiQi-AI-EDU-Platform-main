import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { requireAdminSession } from "@/lib/auth/admin-guard";
import { withBff } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.admin");

export const GET = withBff(async () => {
  await requireAdminSession();
  return NextResponse.json(await backendAdminJson("/api/admin/ai-model-providers"));
}, t("aiProvidersLoadFailed"));

export const POST = withBff(async (request: Request) => {
  await requireAdminSession();
  const body = await request.json();
  return NextResponse.json(
    await backendAdminJson("/api/admin/ai-model-providers", {
      method: "POST",
      body: JSON.stringify(body),
    })
  );
}, t("aiProviderCreateFailed"));
