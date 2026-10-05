import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { requireAdminSession } from "@/lib/auth/admin-guard";
import { withBff } from "@/lib/bff";

export const POST = withBff(async (
  _request: Request,
  { params }: { params: Promise<{ id: string }> }
) => {
  await requireAdminSession();
  const { id } = await params;
  return NextResponse.json(await backendAdminJson(`/api/admin/academic/classes/${id}/archive`, {
    method: "POST",
    body: JSON.stringify({}),
  }));
}, "归档班级失败。");
