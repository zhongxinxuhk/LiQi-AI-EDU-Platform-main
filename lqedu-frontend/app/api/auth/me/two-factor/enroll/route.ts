import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";
import { withBff } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.auth");
const tc = getTranslations("Api.common");

/**
 * 生成（或重新生成）待确认的 TOTP 密钥与 otpauth 链接。
 *
 * <p>密钥只在本次响应回显一次；重复调用会作废旧密钥（后端把状态拉回 PENDING），
 * 因此刷新页面后重新点「开启」不会产生两把可用密钥。
 */
export const POST = withBff(async () => {
  const session = await getSession();
  if (!session) {
    return NextResponse.json({ message: tc("unauthorized") }, { status: 401 });
  }
  return NextResponse.json(
    await backendAdminJson(`/api/admin/iam/users/${session.userId}/two-factor/enroll`, {
      method: "POST",
    }),
  );
}, t("twoFactorEnrollFailed"));