import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { requireAdminSession } from "@/lib/auth/admin-guard";
import { withBff } from "@/lib/bff";

type RouteContext = { params: Promise<{ id: string; action: string }> };

export const POST = withBff(async (_request: Request, context: RouteContext) => {
  await requireAdminSession();
  const { id, action } = await context.params;
  if (action !== "publish" && action !== "archive") {
    return NextResponse.json({ message: "不支持的操作。" }, { status: 400 });
  }
  return NextResponse.json(
    await backendAdminJson(`/api/admin/experiment-templates/${id}/${action}`, { method: "POST" })
  );
}, "更新实验模板状态失败。");
