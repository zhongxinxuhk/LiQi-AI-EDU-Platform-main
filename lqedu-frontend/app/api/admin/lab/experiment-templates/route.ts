import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { requireAdminSession } from "@/lib/auth/admin-guard";
import { withBff } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.admin");

export const GET = withBff(async (request: Request) => {
  await requireAdminSession();
  const url = new URL(request.url);
  const params = new URLSearchParams();
  for (const key of ["courseId", "status", "page", "pageSize"]) {
    const value = url.searchParams.get(key);
    if (value) params.set(key, value);
  }
  const query = params.toString();
  return NextResponse.json(
    await backendAdminJson(`/api/admin/experiment-templates${query ? `?${query}` : ""}`)
  );
}, t("experimentTemplatesLoadFailed"));

export const POST = withBff(async (request: Request) => {
  const session = await requireAdminSession();
  const body = await request.json();
  return NextResponse.json(
    await backendAdminJson("/api/admin/experiment-templates", {
      method: "POST",
      body: JSON.stringify(body),
      headers: { "X-LQEDU-Actor-User-Id": session.userId },
    })
  );
}, t("experimentTemplateCreateFailed"));
