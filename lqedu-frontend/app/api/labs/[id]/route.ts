import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { BffError, requireRole, withBff } from "@/lib/bff";

/** 学生实验详情转发：仅返回本人选课内、已发布的实验，其余一律 404（不泄露存在性）。 */
export const GET = withBff(async (
  _request: Request,
  { params }: { params: Promise<{ id: string }> }
) => {
  const session = await requireRole("student");
  const { id } = await params;
  if (!id) {
    throw BffError.badRequest("实验编号不能为空。");
  }
  return NextResponse.json(
    await backendAdminJson(`/api/admin/students/${session.userId}/labs/${encodeURIComponent(id)}`)
  );
}, "获取实验详情失败。");
