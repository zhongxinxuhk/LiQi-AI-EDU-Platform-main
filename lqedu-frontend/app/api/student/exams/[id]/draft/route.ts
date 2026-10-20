import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { withBff, requireRole, BffError } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";
const t = getTranslations("ExamWorkflow");
type Context = { params: Promise<{ id: string }> };

export const PUT = withBff(async (request: Request, context: Context) => {
  const session = await requireRole("student");
  const { id } = await context.params;
  const body = await request.json();
  if (!body || typeof body !== "object" || Array.isArray(body) || !Number.isSafeInteger(body.revision) || body.revision < 0
    || !Array.isArray(body.answers) || body.answers.some((a: unknown) => !a || typeof a !== "object" || Array.isArray(a)))
    throw BffError.badRequest(t("invalid"));
  const answers = body.answers.map((a: Record<string, unknown>) => ({ questionId: a.questionId, answer: a.answer }));
  return NextResponse.json(await backendAdminJson(`/api/admin/students/${session.userId}/exams/${encodeURIComponent(id)}/draft`,
    { method: "PUT", body: JSON.stringify({ revision: body.revision, answers }) }));
}, t("saveFailed"));
