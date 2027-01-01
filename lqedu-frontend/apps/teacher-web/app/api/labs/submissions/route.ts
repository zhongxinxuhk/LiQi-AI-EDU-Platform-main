import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";

export async function GET(request: Request) {
  try {
    const session = await getSession();
    if (!session) {
      return NextResponse.json({ message: "未登录。" }, { status: 401 });
    }
    const url = new URL(request.url);
    const params = new URLSearchParams();
    const templateId = url.searchParams.get("templateId");
    const limit = url.searchParams.get("limit");
    const requestedUserId = url.searchParams.get("userId");

    if (session.role === "student") {
      params.set("userId", session.userId);
    } else if (requestedUserId) {
      params.set("userId", requestedUserId);
    }
    if (templateId) params.set("templateId", templateId);
    if (limit) params.set("limit", limit);

    const query = params.toString();
    const data = await backendAdminJson(`/api/labs/submissions${query ? `?${query}` : ""}`);
    return NextResponse.json(data);
  } catch (error) {
    const message = error instanceof Error ? error.message : "获取实验提交记录失败。";
    return NextResponse.json({ message }, { status: 502 });
  }
}
