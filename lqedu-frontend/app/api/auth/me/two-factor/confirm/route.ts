import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";
import { withBff } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";
import { normalizeTotpInput } from "@/lib/auth/two-factor";

const t = getTranslations("Api.auth");
const tc = getTranslations("Api.common");

/**
 * 用一次有效认证器验证码确认启用。
 *
 * <p>确认码只接受 6 位数字 TOTP（备用码此时尚未生成），在 BFF 先做格式校验，
 * 把非法输入挡在往返之前；真实校验以后端为准。
 */
export const POST = withBff(async (request: Request) => {
  const session = await getSession();
  if (!session) {
    return NextResponse.json({ message: tc("unauthorized") }, { status: 401 });
  }

  const body = (await request.json().catch(() => null)) as { code?: unknown } | null;
  const code = normalizeTotpInput(body?.code);
  if (!code) {
    return NextResponse.json({ message: t("twoFactorCodeInvalid") }, { status: 400 });
  }

  return NextResponse.json(
    await backendAdminJson(`/api/admin/iam/users/${session.userId}/two-factor/confirm`, {
      method: "POST",
      body: JSON.stringify({ code }),
    }),
  );
}, t("twoFactorConfirmFailed"));