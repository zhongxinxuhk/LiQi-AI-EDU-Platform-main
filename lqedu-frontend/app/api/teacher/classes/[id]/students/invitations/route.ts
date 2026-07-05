import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";

export async function POST(
  request: Request,
  { params }: { params: Promise<{ id: string }> }
) {
  try {
    const session = await getSession();
    if (!session || session.role !== "teacher" || !session.roles.includes("teacher")) {
      return NextResponse.json({ message: "需要教师权限。" }, { status: 403 });
    }
    const { id } = await params;
    const body = await request.json();
    return NextResponse.json(await backendAdminJson(`/api/admin/academic/classes/${id}/students/invitations`, {
      method: "POST",
      body: JSON.stringify({
        userIds: body.userIds,
        operatorId: session.userId,
      }),
    }));
  } catch (error) {
    const message = error instanceof Error ? error.message : "邀请学生失败。";
    return NextResponse.json({ message }, { status: 400 });
  }
}
