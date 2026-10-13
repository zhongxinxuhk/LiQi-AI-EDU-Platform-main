import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { withBff, requireRole, BffError } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.student");

/**
 * 学生申请列表转发。
 *
 * <p>后端路径 {@code /api/admin/students/{studentId}/applications} 里的 studentId
 * 由会话身份填充（申请是学生本人数据，学生之间不可互看）；返回顺序由后端决定，
 * 前端不传任何查询参数。
 */
export const GET = withBff(async () => {
  const session = await requireRole("student");
  return NextResponse.json(
    await backendAdminJson(`/api/admin/students/${session.userId}/applications`),
  );
}, t("applicationsLoadFailed"));

export const POST = withBff(async (request: Request) => {
  const session = await requireRole("student");
  const body = await request.json();
  if (!body || typeof body !== "object" || Array.isArray(body)) throw BffError.badRequest(getTranslations("Api.common")("badRequest"));
  // 只转发业务字段，丢弃客户端伪造的 studentId / status 等身份与审批字段。
  return NextResponse.json(await backendAdminJson(`/api/admin/students/${session.userId}/applications`, {
    method: "POST",
    body: JSON.stringify({ title: body.title, category: body.category, detail: body.detail }),
  }), { status: 201 });
}, t("applicationCreateFailed"));
