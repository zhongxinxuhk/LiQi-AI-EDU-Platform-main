import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";

export async function POST(request: Request) {
  try {
    const session = await getSession();
    if (!session || session.role !== "student" || !session.roles.includes("student")) {
      return NextResponse.json({ message: "需要学生权限。" }, { status: 403 });
    }
    const body = await request.json();
    return NextResponse.json(await backendAdminJson("/api/admin/academic/classes/join", {
      method: "POST",
      body: JSON.stringify({
        studentId: session.userId,
        joinCode: body.joinCode,
        requestMessage: body.requestMessage,
      }),
    }));
  } catch (error) {
    const message = error instanceof Error ? error.message : "加入班级失败。";
    return NextResponse.json({ message }, { status: 400 });
  }
}
