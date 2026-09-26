import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";

type RouteContext = { params: Promise<{ id: string }> };

export async function POST(request: Request, context: RouteContext) {
  try {
    const session = await getSession();
    if (!session || session.role !== "student" || !session.roles.includes("student")) {
      return NextResponse.json({ message: "需要学生权限。" }, { status: 403 });
    }
    const { id } = await context.params;
    const body = await request.json();
    return NextResponse.json(
      await backendAdminJson(`/api/admin/students/${session.userId}/rag/bases/${id}/query`, {
        method: "POST",
        body: JSON.stringify(body),
      })
    );
  } catch (error) {
    const message = error instanceof Error ? error.message : "知识库问答失败。";
    return NextResponse.json({ message }, { status: 400 });
  }
}