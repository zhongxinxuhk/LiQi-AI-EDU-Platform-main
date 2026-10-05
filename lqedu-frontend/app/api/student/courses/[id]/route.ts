import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";
import { withBff } from "@/lib/bff";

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
    return NextResponse.json({ message: "需要学生权限。" }, { status: 403 });
  }
  const { id } = await context.params;
  const courses = (await backendAdminJson(
    `/api/admin/students/${session.userId}/courses`
  )) as StudentCourse[];
  const course = courses.find((item) => item.id === id);
  if (!course) {
    return NextResponse.json({ message: "该课程未对您开放。" }, { status: 403 });
  }
  const chapters = await backendAdminJson(
    `/api/admin/students/${session.userId}/courses/${id}/curriculum`
  );
  return NextResponse.json({ course, chapters });
}, "获取课程大纲失败。");