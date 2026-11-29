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

    return NextResponse.json(await backendAdminJson("/api/workspaces/start", {
      method: "POST",
      body: JSON.stringify({
        userId: session.userId,
        labId: id,
        workbenchType: typeof body.workbenchType === "string" ? body.workbenchType : null,
      }),
    }));
  } catch (error) {
    const message = error instanceof Error ? error.message : "启动实验工作区失败。";
    return NextResponse.json({ message }, { status: 400 });
  }
}
