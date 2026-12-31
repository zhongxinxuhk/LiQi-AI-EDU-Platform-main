import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";

export async function POST() {
  try {
    const session = await getSession();
    if (!session || session.role !== "admin") {
      return NextResponse.json({ message: "仅管理员可执行到期租约回收。" }, { status: 403 });
    }
    const data = await backendAdminJson("/api/scheduler/borrows/reclaim-expired", {
      method: "POST",
    });
    return NextResponse.json(data);
  } catch (error) {
    const message = error instanceof Error ? error.message : "到期租约回收失败。";
    return NextResponse.json({ message }, { status: 400 });
  }
}
