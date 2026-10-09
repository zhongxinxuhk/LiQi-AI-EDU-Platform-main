import { NextResponse } from "next/server";
import { backendAdminJson, expectBackendArray } from "@/lib/backend-api";
import { getSession } from "@/lib/session";
import { withBff } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.student");
const tc = getTranslations("Api.common");


type RouteContext = { params: Promise<{ id: string }> };

interface StudentCourse {
  id: string;
  name: string;
  code?: string | null;
  description?: string | null;
  status: string;
  studentCount: number;
  teachers?: { userId: string; name: string }[];
}

export const GET = withBff(async (_request: Request, context: RouteContext) => {
  const session = await getSession();
  if (!session || session.role !== "student" || !session.roles.includes("student")) {
    return NextResponse.json({ message: tc("needStudent") }, { status: 403 });
  }
  const { id } = await context.params;
  const courses = expectBackendArray<StudentCourse>(
    await backendAdminJson(`/api/admin/students/${session.userId}/courses`),
    "/api/admin/students/{id}/courses",
  );
  const course = courses.find((item) => item.id === id);
  if (!course) {
    return NextResponse.json({ message: t("courseNotOpen") }, { status: 403 });
  }
  const chapters = await backendAdminJson(
    `/api/admin/students/${session.userId}/courses/${id}/curriculum`
  );
  return NextResponse.json({ course, chapters });
}, t("curriculumLoadFailed"));
