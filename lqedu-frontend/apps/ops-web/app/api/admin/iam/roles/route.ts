import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";

export async function GET() {
  try {
    const session = await getSession();
    if (!session || session.role !== "admin" || !session.roles.includes("admin")) {
      return NextResponse.json({ message: "需要管理员权限。" }, { status: 403 });
    }
    return NextResponse.json(await backendAdminJson("/api/admin/iam/roles"));
  } catch (error) {
    const message = error instanceof Error ? error.message : "获取角色目录失败。";
    return NextResponse.json({ message }, { status: 400 });
  }
}
