import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";

export async function GET() {
  try {
    const session = await getSession();
    if (!session || session.role !== "student" || !session.roles.includes("student")) {
      return NextResponse.json({ message: "需要学生权限。" }, { status: 403 });
    }
    const templates = (await backendAdminJson("/api/admin/ai-prompt-templates")) as { status: string }[];
    return NextResponse.json(templates.filter((template) => template.status === "ACTIVE"));
  } catch (error) {
    const message = error instanceof Error ? error.message : "获取提示词模板失败。";
    return NextResponse.json({ message }, { status: 400 });
  }
}