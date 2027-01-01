import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";

export async function POST(
  request: Request,
  { params }: { params: Promise<{ id: string }> }
) {
  try {
    const session = await getSession();
    if (!session) {
      return NextResponse.json({ message: "未登录。" }, { status: 401 });
    }
    const { id } = await params;
    const body = await request.json();
    const data = await backendAdminJson(`/api/labs/submissions/${encodeURIComponent(id)}/submit`, {
      method: "POST",
      body: JSON.stringify({
        codeContent: typeof body.codeContent === "string" ? body.codeContent : "",
        reportSummary: typeof body.reportSummary === "string" ? body.reportSummary : "",
      }),
    });
    return NextResponse.json(data);
  } catch (error) {
    const message = error instanceof Error ? error.message : "提交实验代码失败。";
    return NextResponse.json({ message }, { status: 400 });
  }
}
