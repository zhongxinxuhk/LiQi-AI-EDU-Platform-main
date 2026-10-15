import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { withBff, requireRole } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";
const t = getTranslations("ExamWorkflow");
type Context = { params: Promise<{ id: string }> };

export const POST = withBff(async (request: Request, context: Context) => {
  const session = await requireRole("student");
  const { id } = await context.params;

  return NextResponse.json(await backendAdminJson(`/api/admin/students/${session.userId}/exams/${encodeURIComponent(id)}/start`, { method: "POST" }));
}, t("saveFailed"));
