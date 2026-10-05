import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { requireAdminSession } from "@/lib/auth/admin-guard";
import { withBff } from "@/lib/bff";

export const POST = withBff(async (
  request: Request,
  { params }: { params: Promise<{ id: string }> }
) => {
  await requireAdminSession();
  const { id } = await params;
  const body = await request.json();
  return NextResponse.json(await backendAdminJson(`/api/admin/academic/classes/${id}/teachers`, {
    method: "POST",
    body: JSON.stringify(body),
  }));
}, "分配班级教师失败。");
