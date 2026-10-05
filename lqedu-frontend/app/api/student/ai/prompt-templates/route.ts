import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";
import { withBff } from "@/lib/bff";

export const GET = withBff(async () => {
  const session = await getSession();
  if (!session || session.role !== "student" || !session.roles.includes("student")) {
    return NextResponse.json({ message: "需要学生权限。" }, { status: 403 });
  }
  const templates = (await backendAdminJson("/api/admin/ai-prompt-templates")) as { status: string }[];
  return NextResponse.json(templates.filter((template) => template.status === "ACTIVE"));
}, "获取提示词模板失败。");