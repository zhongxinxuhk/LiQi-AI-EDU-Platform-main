import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { requireAdminSession } from "@/lib/auth/admin-guard";

type RouteContext = { params: Promise<{ id: string; action: string }> };

export async function POST(_request: Request, context: RouteContext) {
  try {
    await requireAdminSession();
    const { id, action } = await context.params;
    if (action !== "enable" && action !== "disable") {
      return NextResponse.json({ message: "不支持的操作。" }, { status: 400 });
    }
    return NextResponse.json(
      await backendAdminJson(`/api/admin/ai-model-providers/${id}/${action}`, { method: "POST" })
    );
  } catch (error) {
    const message = error instanceof Error ? error.message : "更新提供商状态失败。";
    return NextResponse.json({ message }, { status: message.includes("管理员") ? 403 : 400 });
  }
}
