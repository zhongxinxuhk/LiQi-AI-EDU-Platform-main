import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { requireRole, withBff } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";

export const GET = withBff(async (request: Request) => {
  await requireRole("admin");
  const input = new URL(request.url).searchParams;
  const query = new URLSearchParams();
  for (const key of ["status", "page", "pageSize"]) {
    if (input.has(key)) query.set(key, input.get(key)!);
  }
  return NextResponse.json(await backendAdminJson(`/api/admin/applications?${query}`));
}, getTranslations("Api.admin")("applicationsLoadFailed"));
