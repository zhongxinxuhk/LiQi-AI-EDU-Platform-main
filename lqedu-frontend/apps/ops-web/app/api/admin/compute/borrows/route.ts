import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";

export async function POST(request: Request) {
  try {
    const session = await getSession();
    if (!session || session.role !== "admin") {
      return NextResponse.json({ message: "仅管理员可发起跨池弹性借用。" }, { status: 403 });
    }
    const body = await request.json();
    const data = await backendAdminJson("/api/scheduler/borrows", {
      method: "POST",
      body: JSON.stringify(body),
    });
    return NextResponse.json(data, { status: 201 });
  } catch (error) {
    const message = error instanceof Error ? error.message : "创建跨池借用租约失败。";
    return NextResponse.json({ message }, { status: 400 });
  }
}
