import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";

type RouteContext = { params: Promise<{ id: string }> };

export async function POST(request: Request, context: RouteContext) {
  try {
    const session = await getSession();
    if (!session || session.role !== "teacher" || !session.roles.includes("teacher")) {
      return NextResponse.json({ message: "需要教师权限。" }, { status: 403 });
    }
    const { id } = await context.params;
    const body = await request.json();
    return NextResponse.json(
      await backendAdminJson(`/api/admin/teachers/${session.userId}/submissions/${id}/grade`, {
        method: "POST",
        body: JSON.stringify({ score: body.score, feedback: body.feedback ?? null }),
      })
    );
  } catch (error) {
    const message = error instanceof Error ? error.message : "提交评分失败。";
    return NextResponse.json({ message }, { status: 400 });
  }
}