import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";

export async function POST(
  request: Request,
  { params }: { params: Promise<{ id: string }> }
) {
  try {
    const session = await getSession();
    if (!session || session.role !== "student" || !session.roles.includes("student")) {
      return NextResponse.json({ message: "需要学生权限。" }, { status: 403 });
    }
    const { id } = await params;
    const body = await request.json();
    return NextResponse.json(await backendAdminJson(`/api/admin/academic/classes/${id}/students/${session.userId}/reject-invitation`, {
      method: "POST",
      body: JSON.stringify({
        operatorId: session.userId,
        responseMessage: body.responseMessage,
      }),
    }));
  } catch (error) {
    const message = error instanceof Error ? error.message : "拒绝班级邀请失败。";
    return NextResponse.json({ message }, { status: 400 });
  }
}
