import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";
import { withBff } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";
import { isTwoFactorCredential } from "@/lib/auth/two-factor";

const t = getTranslations("Api.auth");
const tc = getTranslations("Api.common");

/**
 * 关闭两步验证：接受认证器验证码或一个未使用的备用码。
 */
export const POST = withBff(async (request: Request) => {
  const session = await getSession();
  if (!session) {
    return NextResponse.json({ message: tc("unauthorized") }, { status: 401 });
  }

  const body = (await request.json().catch(() => null)) as { code?: unknown } | null;
  const raw = typeof body?.code === "string" ? body.code : "";
  if (!isTwoFactorCredential(raw)) {
    return NextResponse.json({ message: t("twoFactorCodeInvalid") }, { status: 400 });
  }

  await backendAdminJson(`/api/admin/iam/users/${session.userId}/two-factor/disable`, {
    method: "POST",
    body: JSON.stringify({ code: raw.trim() }),
  });
  return NextResponse.json({ ok: true });
}, t("twoFactorDisableFailed"));