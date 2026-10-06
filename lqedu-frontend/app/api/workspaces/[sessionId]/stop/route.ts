import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { BffError, requireRole, withBff } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.workspaces");


/**
 * 停止工作区（第 6 期：真实实现，替代原前端 stub）。
 *
 * <p>userId 由服务端会话身份填充，后端校验会话归属 —— 只能停止本人的工作区；
 * 重复停止幂等（后端对已停止会话直接返回当前状态）。
 */
export const POST = withBff(async (
  _request: Request,
  { params }: { params: Promise<{ sessionId: string }> }
) => {
  const session = await requireRole("student");
  const { sessionId } = await params;
  if (!sessionId) {
    throw BffError.badRequest(t("sessionIdRequired"));
  }

  return NextResponse.json(
    await backendAdminJson(`/api/workspaces/${encodeURIComponent(sessionId)}/stop`, {
      method: "POST",
      body: JSON.stringify({ userId: session.userId }),
    })
  );
}, t("workspaceStopFailed"));
