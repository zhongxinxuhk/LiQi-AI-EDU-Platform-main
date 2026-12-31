import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";

export async function POST(request: Request) {
  try {
    const session = await getSession();
    if (!session || (session.role !== "admin" && session.role !== "teacher")) {
      return NextResponse.json({ message: "仅管理员或教师可创建算力预约。" }, { status: 403 });
    }
    const body = await request.json();
    const data = await backendAdminJson("/api/scheduler/reservations", {
      method: "POST",
      body: JSON.stringify({
        ...body,
        createdBy: `${session.role}:${session.userId.slice(0, 8)}`,
      }),
    });
    return NextResponse.json(data, { status: 201 });
  } catch (error) {
    const message = error instanceof Error ? error.message : "创建教学时间窗预约失败。";
    return NextResponse.json({ message }, { status: 400 });
  }
}
