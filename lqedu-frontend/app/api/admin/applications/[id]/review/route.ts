import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { BffError, requireRole, withBff } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";

export const POST = withBff(async (request: Request, { params }: { params: Promise<{ id: string }> }) => {
  await requireRole("admin");
  const { id } = await params;
  const body = await request.json();
  if (!body || typeof body !== "object" || Array.isArray(body)) throw BffError.badRequest(getTranslations("Api.common")("badRequest"));
  return NextResponse.json(await backendAdminJson(`/api/admin/applications/${encodeURIComponent(id)}/review`, {
    method: "POST",
    body: JSON.stringify({ decision: body.decision, comment: body.comment }),
  }));
}, getTranslations("Api.admin")("applicationReviewFailed"));
