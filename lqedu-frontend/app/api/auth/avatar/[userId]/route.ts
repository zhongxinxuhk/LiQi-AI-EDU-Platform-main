import { NextResponse } from "next/server";
import { backendAdminFetch } from "@/lib/backend-api";
import { getSession } from "@/lib/session";
import { BffError, withBff } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";
import { AVATAR_CONTENT_TYPES, type AvatarContentType } from "@/lib/image-signature";

const tc = getTranslations("Api.common");

export const runtime = "nodejs";

const UUID_PATTERN = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

/**
 * 头像读取代理（P2 收口）。
 *
 * <p>为什么必须经 BFF：`<img src>` 只能携带 Cookie、不能带自定义头，因此不能直连后端；
 * 由 BFF 用会话校验后再以管理端凭据取字节转发。
 *
 * <p>授权口径：本人，或管理端查看任意用户（用户管理抽屉会展示所选用户的头像）。
 * 其余身份一律 403 —— 头像虽非敏感数据，也没必要向全站开放「按 ID 读任意人」的读取面。
 *
 * <p>响应头只透传嗅探过的规范 Content-Type（白名单外一律按上游故障处理，杜绝把
 * 攻击者可控内容类型以同源身份回给浏览器）；缓存策略由全站 BFF 基线（no-store）统一兜底。
 */
export const GET = withBff(async (_request: Request, { params }: { params: Promise<{ userId: string }> }) => {
  const session = await getSession();
  if (!session) {
    throw BffError.unauthorized();
  }

  const { userId } = await params;
  if (!UUID_PATTERN.test(userId)) {
    throw BffError.badRequest(tc("badRequest"));
  }
  if (userId !== session.userId && session.role !== "admin") {
    throw BffError.forbidden();
  }

  const response = await backendAdminFetch(`/api/admin/iam/users/${userId}/avatar`);
  if (response.status === 404) {
    throw BffError.notFound();
  }
  if (!response.ok) {
    throw BffError.upstream(response.status, tc("internal"));
  }

  const contentType = (response.headers.get("content-type") ?? "").split(";")[0]?.trim() ?? "";
  if (!AVATAR_CONTENT_TYPES.includes(contentType as AvatarContentType)) {
    throw new BffError(502, "UPSTREAM", tc("internal"), `unexpected avatar content-type: ${contentType}`);
  }

  const bytes = await response.arrayBuffer();
  return new NextResponse(bytes, {
    status: 200,
    headers: {
      "Content-Type": contentType,
      "Content-Length": String(bytes.byteLength),
    },
  });
});