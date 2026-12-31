import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";

export async function POST(request: Request) {
  try {
    const session = await getSession();
    if (!session || session.role !== "admin" || !session.roles.includes("admin")) {
      return NextResponse.json({ message: "需要管理员权限。" }, { status: 403 });
    }
    const body = await request.json();
    return NextResponse.json(
      await backendAdminJson("/api/admin/iam/users/batch-import", {
        method: "POST",
        body: JSON.stringify(body),
      })
    );
  } catch (error) {
    const message = error instanceof Error ? error.message : "批量导入用户失败。";
    return NextResponse.json({ message }, { status: 400 });
  }
}
