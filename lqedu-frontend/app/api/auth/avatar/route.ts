import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";
import { withBff } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";
import { sniffAvatarContentType } from "@/lib/image-signature";

const t = getTranslations("Api.auth");
const tc = getTranslations("Api.common");

export const runtime = "nodejs";

/** 与后端 UserAvatarService.MAX_AVATAR_BYTES / i18n「头像文件不能超过 2MB」同口径。 */
const MAX_AVATAR_BYTES = 2 * 1024 * 1024;
/** 请求体上限（含 multipart 边界与字段名开销）：解析 formData 之前先按 Content-Length 快速拒绝。 */
const MAX_UPLOAD_REQUEST_BYTES = 3 * 1024 * 1024;

type UploadResponse = {
  contentType?: unknown;
  byteSize?: unknown;
  updatedAtEpochMillis?: unknown;
};

/**
 * 头像上传（P2 收口）。
 *
 * <p>此前把文件写进 `public/uploads/avatars/`：Serverless / 容器重建即丢、多实例不共享，
 * 且类型校验只看客户端声明的 MIME。现在改为：BFF 先校验（尺寸 + 魔数嗅探），
 * 再以 multipart 转发后端落 PostgreSQL，返回 BFF 读取路径。
 *
 * <p>校验口径：类型只认字节魔数 —— 客户端声明的 `File.type` 不参与判定
 * （「扩展名 .png、内容是 JPEG」按 JPEG 收，「声明 image/png、内容是文本」直接拒绝）。
 *
 * <p>返回的 `avatarUrl` 带 `v=<写入时间毫秒>` 版号：地址不变而字节变化时
 * （用户连续两次上传），`<img>` 才能可靠地重新拉取而不是复用旧元素 / 旧缓存。
 */
export const POST = withBff(async (request: Request) => {
  const session = await getSession();
  if (!session) {
    return NextResponse.json({ message: tc("unauthorized") }, { status: 401 });
  }

  const declaredLength = Number(request.headers.get("content-length") ?? "");
  if (Number.isFinite(declaredLength) && declaredLength > MAX_UPLOAD_REQUEST_BYTES) {
    return NextResponse.json({ message: t("avatarTooLarge") }, { status: 400 });
  }

  // 非 multipart 请求体（如 JSON）会让 formData() 抛 TypeError —— 那是调用方输入问题，
  // 必须按「非法请求体 → 400」归一，不能让 withBff 的兜底把它升成 500。
  const formData = await request.formData().catch(() => null);
  if (!formData) {
    return NextResponse.json({ message: tc("badRequest") }, { status: 400 });
  }
  const file = formData.get("avatar");
  if (!(file instanceof File)) {
    return NextResponse.json({ message: t("avatarSelectFile") }, { status: 400 });
  }
  if (file.size <= 0 || file.size > MAX_AVATAR_BYTES) {
    return NextResponse.json({ message: t("avatarTooLarge") }, { status: 400 });
  }

  const content = new Uint8Array(await file.arrayBuffer());
  const contentType = sniffAvatarContentType(content);
  if (!contentType) {
    return NextResponse.json({ message: t("avatarTypeUnsupported") }, { status: 400 });
  }

  const backendForm = new FormData();
  // 用嗅探出的类型而非客户端声明，让 multipart 头部与字节一致（后端会再嗅一次裁决）。
  backendForm.set("avatar", new File([content], "avatar", { type: contentType }));
  const upload = await backendAdminJson<UploadResponse>(
    `/api/admin/iam/users/${session.userId}/avatar`,
    { method: "POST", body: backendForm },
  );

  const version = typeof upload.updatedAtEpochMillis === "number"
    ? upload.updatedAtEpochMillis
    : Date.now();
  return NextResponse.json({ avatarUrl: `/api/auth/avatar/${session.userId}?v=${version}` });
}, t("avatarUploadFailed"));