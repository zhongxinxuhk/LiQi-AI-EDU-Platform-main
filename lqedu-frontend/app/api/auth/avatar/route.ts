import { randomUUID } from "node:crypto";
import { mkdir, writeFile } from "node:fs/promises";
import path from "node:path";
import { NextResponse } from "next/server";
import { getSession } from "@/lib/session";

export const runtime = "nodejs";

const MAX_AVATAR_BYTES = 2 * 1024 * 1024;
const AVATAR_TYPES = new Map([
  ["image/jpeg", "jpg"],
  ["image/png", "png"],
  ["image/webp", "webp"],
  ["image/gif", "gif"],
]);

export async function POST(request: Request) {
  try {
    const session = await getSession();
    if (!session) {
      return NextResponse.json({ message: "未登录。" }, { status: 401 });
    }

    const formData = await request.formData();
    const file = formData.get("avatar");
    if (!(file instanceof File)) {
      return NextResponse.json({ message: "请选择头像文件。" }, { status: 400 });
    }
    if (file.size <= 0 || file.size > MAX_AVATAR_BYTES) {
      return NextResponse.json({ message: "头像文件不能超过 2MB。" }, { status: 400 });
    }

    const extension = AVATAR_TYPES.get(file.type);
    if (!extension) {
      return NextResponse.json({ message: "头像仅支持 JPG、PNG、WebP 或 GIF。" }, { status: 400 });
    }

    const uploadDir = path.join(process.cwd(), "public", "uploads", "avatars");
    await mkdir(uploadDir, { recursive: true });

    const filename = `${session.userId}-${randomUUID()}.${extension}`;
    await writeFile(path.join(uploadDir, filename), Buffer.from(await file.arrayBuffer()));

    return NextResponse.json({ avatarUrl: `/uploads/avatars/${filename}` });
  } catch (error) {
    const message = error instanceof Error ? error.message : "头像上传失败。";
    return NextResponse.json({ message }, { status: 400 });
  }
}
