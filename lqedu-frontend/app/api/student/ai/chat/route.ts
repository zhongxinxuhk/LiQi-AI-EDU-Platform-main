import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";
import { withBff } from "@/lib/bff";

export const POST = withBff(async (request: Request) => {
  const session = await getSession();
  if (!session || session.role !== "student" || !session.roles.includes("student")) {
    return NextResponse.json({ message: "需要学生权限。" }, { status: 403 });
  }
  const body = await request.json();
  return NextResponse.json(
    await backendAdminJson(`/api/admin/students/${session.userId}/ai/chat`, {
      method: "POST",
      body: JSON.stringify(body),
    })
  );
}, "模型调用失败。");