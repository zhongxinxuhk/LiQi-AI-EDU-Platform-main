import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";
import { withBff } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.auth");
const tc = getTranslations("Api.common");

/**
 * 两步验证自服务状态查询。
 *
 * <p>与 {@code /api/auth/me/password} 同构：后端路径挂 {@code /api/admin/iam/users/{id}}，
 * 但 BFF 不接收前端传入的 userId，一律用会话身份填充，从根上消除越权面。
 */
export const GET = withBff(async () => {
  const session = await getSession();
  if (!session) {
    return NextResponse.json({ message: tc("unauthorized") }, { status: 401 });
  }
  return NextResponse.json(
    await backendAdminJson(`/api/admin/iam/users/${session.userId}/two-factor`),
  );
}, t("twoFactorStatusLoadFailed"));