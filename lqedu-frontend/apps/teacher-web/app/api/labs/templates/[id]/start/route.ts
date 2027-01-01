import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";

export async function POST(
  request: Request,
  { params }: { params: Promise<{ id: string }> }
) {
  try {
    const session = await getSession();
    if (!session) {
      return NextResponse.json({ message: "未登录。" }, { status: 401 });
    }
    const { id } = await params;
    const body = await request.json().catch(() => ({}));
    const data = await backendAdminJson(`/api/labs/templates/${encodeURIComponent(id)}/start`, {
      method: "POST",
      body: JSON.stringify({
        userId: session.userId,
        classId: typeof body.classId === "string" ? body.classId : null,
        priority: typeof body.priority === "number" ? body.priority : 100,
      }),
    });
    return NextResponse.json(data, { status: 202 });
  } catch (error) {
    const message = error instanceof Error ? error.message : "启动实验失败。";
    return NextResponse.json({ message }, { status: 400 });
  }
}
