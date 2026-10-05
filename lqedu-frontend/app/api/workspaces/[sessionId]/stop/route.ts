import { NextResponse } from "next/server";
import { withBff } from "@/lib/bff";
import { getSession } from "@/lib/session";

/**
 * 停止工作区 stub：后端 provisioner 未就绪前仅返回成功契约，便于前端接线。
 */
export const POST = withBff(async (
  _request: Request,
  { params }: { params: Promise<{ sessionId: string }> }
) => {
  const session = await getSession();
  if (!session) {
    return NextResponse.json({ message: "未登录。" }, { status: 401 });
  }

  const { sessionId } = await params;
  if (!sessionId) {
    return NextResponse.json({ message: "会话编号不能为空。" }, { status: 400 });
  }

  return NextResponse.json({
    ok: true,
    sessionId,
    status: "STOPPED",
    message: "工作区已标记停止（前端 stub，后端尚未接入）。",
  });
}, "停止工作区失败。");
