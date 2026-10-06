import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { BffError, requireRole, withBff } from "@/lib/bff";

const LAB_TYPES = new Set(["coding", "training", "data"]);

/**
 * 学生实验目录转发。
 *
 * <p>studentId 由服务端会话身份填充（前端无法指定他人）；列表只含
 * 「模板已发布 ∩ 本人选课」的实验，过滤与搜索均由后端 SQL 完成。
 */
export const GET = withBff(async (request: Request) => {
  const session = await requireRole("student");
  const url = new URL(request.url);
  const typeParam = url.searchParams.get("type");
  const q = url.searchParams.get("q")?.trim();

  const type = typeParam && typeParam !== "all" ? typeParam : undefined;
  if (type && !LAB_TYPES.has(type)) {
    throw BffError.badRequest("无效的实验类型。");
  }

  const params = new URLSearchParams();
  if (type) {
    params.set("type", type);
  }
  if (q) {
    params.set("q", q);
  }
  const suffix = params.toString();

  return NextResponse.json(
    await backendAdminJson(`/api/admin/students/${session.userId}/labs${suffix ? `?${suffix}` : ""}`)
  );
}, "获取实验列表失败。");
