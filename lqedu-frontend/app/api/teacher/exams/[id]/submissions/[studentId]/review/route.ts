import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { BffError, requireRole, withBff } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";
const t = getTranslations("ExamWorkflow");
type Context = { params: Promise<{ id: string; studentId: string }> };
export const POST = withBff(async (request: Request, context: Context) => {
  await requireRole("teacher");
  const { id, studentId } = await context.params;
  const body = await request.json();
  if (!body || !Array.isArray(body.scores) || body.scores.some((item: unknown) => !item || typeof item !== "object" || Array.isArray(item))) throw BffError.badRequest(t("invalid"));
  const scores = body.scores.map((item: { questionId: unknown; score: unknown }) => ({ questionId: item.questionId, score: item.score }));
  return NextResponse.json(await backendAdminJson(`/api/admin/teacher-exams/${encodeURIComponent(id)}/submissions/${encodeURIComponent(studentId)}/review`, { method: "POST", body: JSON.stringify({ scores }) }));
}, t("saveFailed"));
