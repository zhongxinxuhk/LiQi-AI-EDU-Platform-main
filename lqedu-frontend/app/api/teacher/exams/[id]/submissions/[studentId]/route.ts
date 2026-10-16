import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { requireRole, withBff } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";
type Context = { params: Promise<{ id: string; studentId: string }> };
export const GET = withBff(async (_request: Request, context: Context) => {
  await requireRole("teacher");
  const { id, studentId } = await context.params;
  return NextResponse.json(await backendAdminJson(`/api/admin/teacher-exams/${encodeURIComponent(id)}/submissions/${encodeURIComponent(studentId)}`));
}, getTranslations("ExamWorkflow")("loadFailed"));
