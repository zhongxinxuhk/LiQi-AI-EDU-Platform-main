import { randomUUID } from "node:crypto";
import { mkdir, writeFile } from "node:fs/promises";
import path from "node:path";
import { NextResponse } from "next/server";
import { getSession } from "@/lib/session";
import { withBff } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.auth");
const tc = getTranslations("Api.common");

export const runtime = "nodejs";

const MAX_AVATAR_BYTES = 2 * 1024 * 1024;
const AVATAR_TYPES = new Map([
  ["image/jpeg", "jpg"],
  ["image/png", "png"],
  ["image/webp", "webp"],
  ["image/gif", "gif"],
]);

export const POST = withBff(async (request: Request) => {
  const session = await getSession();
  if (!session) {
    return NextResponse.json({ message: tc("unauthorized") }, { status: 401 });
  }

  const formData = await request.formData();
  const file = formData.get("avatar");
  if (!(file instanceof File)) {
    return NextResponse.json({ message: t("avatarSelectFile") }, { status: 400 });
  }
  if (file.size <= 0 || file.size > MAX_AVATAR_BYTES) {
    return NextResponse.json({ message: t("avatarTooLarge") }, { status: 400 });
  }

  const extension = AVATAR_TYPES.get(file.type);
  if (!extension) {
    return NextResponse.json({ message: t("avatarTypeUnsupported") }, { status: 400 });
  }

  const uploadDir = path.join(process.cwd(), "public", "uploads", "avatars");
  await mkdir(uploadDir, { recursive: true });

  const filename = `${session.userId}-${randomUUID()}.${extension}`;
  await writeFile(path.join(uploadDir, filename), Buffer.from(await file.arrayBuffer()));

  return NextResponse.json({ avatarUrl: `/uploads/avatars/${filename}` });
}, t("avatarUploadFailed"));
