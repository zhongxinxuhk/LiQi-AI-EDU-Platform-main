import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";

export async function POST(
  _request: Request,
  { params }: { params: Promise<{ id: string }> }
) {
  try {
    const session = await getSession();
    if (!session || (session.role !== "admin" && session.role !== "teacher")) {
      return NextResponse.json({ message: "无权限触发镜像预热。" }, { status: 403 });
    }
    const { id } = await params;
    const data = await backendAdminJson(`/api/scheduler/reservations/${encodeURIComponent(id)}/prewarm`, {
      method: "POST",
    });
    return NextResponse.json(data);
  } catch (error) {
    const message = error instanceof Error ? error.message : "镜像预热失败。";
    return NextResponse.json({ message }, { status: 400 });
  }
}
