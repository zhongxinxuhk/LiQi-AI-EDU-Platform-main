import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { BffError, requireRole, withBff } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.labs");


/** 学生实验详情转发：仅返回本人选课内、已发布的实验，其余一律 404（不泄露存在性）。 */
export const GET = withBff(async (
  _request: Request,
  { params }: { params: Promise<{ id: string }> }
) => {
  const session = await requireRole("student");
  const { id } = await params;
  if (!id) {
    throw BffError.badRequest(t("labIdRequired"));
  }
  return NextResponse.json(
    await backendAdminJson(`/api/admin/students/${session.userId}/labs/${encodeURIComponent(id)}`)
  );
}, t("labLoadFailed"));
