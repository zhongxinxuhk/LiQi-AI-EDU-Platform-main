import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { withBff, requireRole, BffError } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";
const t = getTranslations("ExamWorkflow");

export const GET = withBff(async (request: Request) => {
  await requireRole("teacher");
  const query = new URL(request.url).searchParams;
  const params = new URLSearchParams();
  for (const key of ["page", "pageSize"]) if (query.has(key)) params.set(key, query.get(key)!);
  return NextResponse.json(await backendAdminJson(`/api/admin/teacher-exams?${params}`));
}, t("loadFailed"));
export const POST = withBff(async (request: Request) => {
  await requireRole("teacher");
  const body = await request.json();
  if (!body || typeof body !== "object" || Array.isArray(body)) throw BffError.badRequest(t("invalid"));
  const { courseId, title, description, startAt, endAt, durationMinutes } = body;
  const questions = Array.isArray(body.questions) ? body.questions.map((q: Record<string, unknown> | null) => q && ({
    type: q.type, stem: q.stem, options: q.options, referenceAnswer: q.referenceAnswer, score: q.score,
  })) : body.questions;
  return NextResponse.json(await backendAdminJson("/api/admin/teacher-exams", {
    method: "POST", body: JSON.stringify({ courseId, title, description, startAt, endAt, durationMinutes, questions }),
  }), { status: 201 });
}, t("saveFailed"));
