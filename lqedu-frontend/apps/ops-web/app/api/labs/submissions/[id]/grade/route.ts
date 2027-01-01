import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";

export async function PUT(
  request: Request,
  { params }: { params: Promise<{ id: string }> }
) {
  try {
    const session = await getSession();
    if (!session || (session.role !== "admin" && session.role !== "teacher")) {
      return NextResponse.json({ message: "仅教师或管理员可批改成绩。" }, { status: 403 });
    }
    const { id } = await params;
    const body = await request.json();
    const data = await backendAdminJson(`/api/labs/submissions/${encodeURIComponent(id)}/grade`, {
      method: "PUT",
      body: JSON.stringify({
        score: body.score,
        evaluator:
          typeof body.evaluator === "string" && body.evaluator.trim()
            ? body.evaluator.trim()
            : `${session.role}:${session.userId.slice(0, 8)}`,
        feedback: typeof body.feedback === "string" ? body.feedback : "",
      }),
    });
    return NextResponse.json(data);
  } catch (error) {
    const message = error instanceof Error ? error.message : "成绩批改失败。";
    return NextResponse.json({ message }, { status: 400 });
  }
}
