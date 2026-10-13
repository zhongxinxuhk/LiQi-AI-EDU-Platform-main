import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { requireRole, withBff } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";

export const GET = withBff(async (_request: Request, { params }: { params: Promise<{ id: string }> }) => {
  const session = await requireRole("student");
  const { id } = await params;
  return NextResponse.json(await backendAdminJson(
    `/api/admin/students/${session.userId}/applications/${encodeURIComponent(id)}`,
  ));
}, getTranslations("Api.student")("applicationsLoadFailed"));
