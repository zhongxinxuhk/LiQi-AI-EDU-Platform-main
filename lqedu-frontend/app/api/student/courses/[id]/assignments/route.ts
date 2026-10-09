import { NextResponse } from "next/server";
import { backendAdminJson, expectBackendArray } from "@/lib/backend-api";
import { getSession } from "@/lib/session";
import { withBff } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.student");
const tc = getTranslations("Api.common");


type RouteContext = { params: Promise<{ id: string }> };

export const GET = withBff(async (_request: Request, context: RouteContext) => {
  const session = await getSession();
  if (!session || session.role !== "student" || !session.roles.includes("student")) {
    return NextResponse.json({ message: tc("needStudent") }, { status: 403 });
  }
  const { id } = await context.params;
  const assignments = expectBackendArray<{ id: string }>(
    await backendAdminJson(`/api/admin/students/${session.userId}/courses/${id}/assignments`),
    "/api/admin/students/{id}/courses/{id}/assignments",
  );
  const withSubmissions = await Promise.all(
    assignments.map(async (assignment) => {
      const mySubmission = await backendAdminJson(
        `/api/admin/students/${session.userId}/assignments/${assignment.id}/submissions`
      ).catch(() => null);
      return { ...assignment, mySubmission };
    })
  );
  return NextResponse.json(withSubmissions);
}, t("assignmentsLoadFailed"));
