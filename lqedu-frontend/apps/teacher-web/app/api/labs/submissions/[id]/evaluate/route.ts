import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";

export async function POST(
  _request: Request,
  { params }: { params: Promise<{ id: string }> }
) {
  try {
    const session = await getSession();
    if (!session) {
      return NextResponse.json({ message: "未登录。" }, { status: 401 });
    }
    const { id } = await params;
    const data = await backendAdminJson(`/api/labs/submissions/${encodeURIComponent(id)}/evaluate`, {
      method: "POST",
    });
    return NextResponse.json(data);
  } catch (error) {
    const message = error instanceof Error ? error.message : "自动评测失败。";
    return NextResponse.json({ message }, { status: 400 });
  }
}
