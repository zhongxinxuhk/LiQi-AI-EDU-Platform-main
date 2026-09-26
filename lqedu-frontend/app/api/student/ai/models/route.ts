import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";

export async function GET() {
  try {
    const session = await getSession();
    if (!session || session.role !== "student" || !session.roles.includes("student")) {
      return NextResponse.json({ message: "需要学生权限。" }, { status: 403 });
    }
    const models = (await backendAdminJson("/api/admin/ai-models")) as { enabled: boolean }[];
    return NextResponse.json(models.filter((model) => model.enabled));
  } catch (error) {
    const message = error instanceof Error ? error.message : "获取模型列表失败。";
    return NextResponse.json({ message }, { status: 400 });
  }
}