import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { withBff, requireRole, BffError } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";
const t = getTranslations("ExamWorkflow");
type Context = { params: Promise<{ id: string }> };

export const POST = withBff(async (request: Request, context: Context) => {
  const session = await requireRole("student");
  const { id } = await context.params;

  const body = await request.json();
  if (!body || typeof body !== "object" || Array.isArray(body)) throw BffError.badRequest(t("invalid"));
  const answers = Array.isArray(body.answers) ? body.answers.map((a: Record<string, unknown> | null) => a && ({questionId: a.questionId, answer: a.answer})) : body.answers;

  return NextResponse.json(await backendAdminJson(`/api/admin/students/${session.userId}/exams/${encodeURIComponent(id)}/submissions`, { method: "POST", body: JSON.stringify({ revision: body.revision, answers }) }));
}, t("saveFailed"));
