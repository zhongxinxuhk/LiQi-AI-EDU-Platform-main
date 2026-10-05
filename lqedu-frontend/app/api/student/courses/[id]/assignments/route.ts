import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";
import { withBff } from "@/lib/bff";

type RouteContext = { params: Promise<{ id: string }> };

export const GET = withBff(async (_request: Request, context: RouteContext) => {
  const session = await getSession();
  if (!session || session.role !== "student" || !session.roles.includes("student")) {
    return NextResponse.json({ message: "需要学生权限。" }, { status: 403 });
  }
  const { id } = await context.params;
  const assignments = (await backendAdminJson(
    `/api/admin/students/${session.userId}/courses/${id}/assignments`
  )) as { id: string }[];
  const withSubmissions = await Promise.all(
    assignments.map(async (assignment) => {
      const mySubmission = await backendAdminJson(
        `/api/admin/students/${session.userId}/assignments/${assignment.id}/submissions`
      ).catch(() => null);
      return { ...assignment, mySubmission };
    })
  );
  return NextResponse.json(withSubmissions);
}, "获取作业列表失败。");