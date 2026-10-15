import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { withBff, requireRole } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";
const t = getTranslations("ExamWorkflow");
type Context = { params: Promise<{ id: string }> };

export const POST = withBff(async (request: Request, context: Context) => {
  await requireRole("teacher");
  const { id } = await context.params;

  return NextResponse.json(await backendAdminJson(`/api/admin/teacher-exams/${encodeURIComponent(id)}/publish`, { method: "POST" }));
}, t("saveFailed"));
