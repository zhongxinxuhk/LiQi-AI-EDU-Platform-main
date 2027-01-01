import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";

export async function POST(request: Request) {
  const session = await getSession();
  if (!session || (session.role !== "admin" && session.role !== "teacher")) {
    return NextResponse.json({ message: "仅管理员或教师可批量评分。" }, { status: 403 });
  }
  try {
    const body = await request.json().catch(() => ({}));
    return NextResponse.json(
      await backendAdminJson("/api/labs/submissions/batch-grade", {
        method: "POST",
        body: JSON.stringify(body),
      }),
    );
  } catch (error) {
    return NextResponse.json(
      { message: error instanceof Error ? error.message : "批量评分失败。" },
      { status: 400 },
    );
  }
}
