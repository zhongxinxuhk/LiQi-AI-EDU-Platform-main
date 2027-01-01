import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";

export async function GET() {
  try {
    const session = await getSession();
    if (!session || session.role !== "admin" || !session.roles.includes("admin")) {
      return NextResponse.json({ message: "需要管理员权限。" }, { status: 403 });
    }
    return NextResponse.json(await backendAdminJson("/api/admin/iam/security-policy"));
  } catch (error) {
    const message = error instanceof Error ? error.message : "获取 IAM 安全策略失败。";
    return NextResponse.json({ message }, { status: 400 });
  }
}

export async function PUT(request: Request) {
  try {
    const session = await getSession();
    if (!session || session.role !== "admin" || !session.roles.includes("admin")) {
      return NextResponse.json({ message: "需要管理员权限。" }, { status: 403 });
    }
    const body = await request.json();
    return NextResponse.json(
      await backendAdminJson("/api/admin/iam/security-policy", {
        method: "PUT",
        body: JSON.stringify(body),
      })
    );
  } catch (error) {
    const message = error instanceof Error ? error.message : "更新 IAM 安全策略失败。";
    return NextResponse.json({ message }, { status: 400 });
  }
}
