import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";

export async function GET(
  request: Request,
  context: { params: Promise<{ id: string }> },
) {
  const session = await getSession();
  if (!session) {
    return NextResponse.json({ message: "请先登录。" }, { status: 401 });
  }
  try {
    const { id } = await context.params;
    const url = new URL(request.url);
    const limit = url.searchParams.get("limit") || "20";
    return NextResponse.json(
      await backendAdminJson(
        `/api/labs/templates/${encodeURIComponent(id)}/leaderboard?limit=${encodeURIComponent(limit)}`,
      ),
    );
  } catch (error) {
    return NextResponse.json(
      { message: error instanceof Error ? error.message : "获取实训排行榜失败。" },
      { status: 400 },
    );
  }
}
