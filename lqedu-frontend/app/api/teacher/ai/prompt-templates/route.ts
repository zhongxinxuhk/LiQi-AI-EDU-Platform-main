import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";

export async function GET() {
  try {
    const session = await getSession();
    if (!session || session.role !== "teacher" || !session.roles.includes("teacher")) {
      return NextResponse.json({ message: "需要教师权限。" }, { status: 403 });
    }
    return NextResponse.json(await backendAdminJson("/api/admin/ai-prompt-templates"));
  } catch (error) {
    const message = error instanceof Error ? error.message : "获取提示词模板失败。";
    return NextResponse.json({ message }, { status: 400 });
  }
}

export async function POST(request: Request) {
  try {
    const session = await getSession();
    if (!session || session.role !== "teacher" || !session.roles.includes("teacher")) {
      return NextResponse.json({ message: "需要教师权限。" }, { status: 403 });
    }
    const body = await request.json();
    return NextResponse.json(
      await backendAdminJson("/api/admin/ai-prompt-templates", {
        method: "POST",
        body: JSON.stringify(body),
      })
    );
  } catch (error) {
    const message = error instanceof Error ? error.message : "创建提示词模板失败。";
    return NextResponse.json({ message }, { status: 400 });
  }
}