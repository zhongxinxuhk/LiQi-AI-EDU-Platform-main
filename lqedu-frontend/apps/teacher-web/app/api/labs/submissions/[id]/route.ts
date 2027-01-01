import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";

export async function GET(
  request: Request,
  { params }: { params: Promise<{ id: string }> }
) {
  try {
    const session = await getSession();
    if (!session) {
      return NextResponse.json({ message: "未登录。" }, { status: 401 });
    }
    const { id } = await params;
    const url = new URL(request.url);
    const syncJob = url.searchParams.get("syncJob") === "true" ? "?syncJob=true" : "";
    const data = await backendAdminJson(`/api/labs/submissions/${encodeURIComponent(id)}${syncJob}`);
    return NextResponse.json(data);
  } catch (error) {
    const message = error instanceof Error ? error.message : "获取实验提交详情失败。";
    return NextResponse.json({ message }, { status: 502 });
  }
}
