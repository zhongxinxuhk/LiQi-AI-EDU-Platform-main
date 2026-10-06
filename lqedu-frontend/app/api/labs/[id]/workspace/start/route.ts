import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { BffError, requireRole, withBff } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.labs");

import { WORKBENCH_TYPES, type WorkbenchType } from "@/lib/student-labs";

function parseWorkbenchType(value: unknown): WorkbenchType | null {
  return typeof value === "string" && WORKBENCH_TYPES.includes(value as WorkbenchType)
    ? (value as WorkbenchType)
    : null;
}

/**
 * 启动实验工作区。
 *
 * <p>第 6 期起默认走后端（原 LAB_WORKSPACE_USE_BACKEND mock 开关已移除）：
 * 容器平台未接入时后端返回 503/ApiException，前端由 capability 接口提前禁用并提示，
 * 不再签发假的「模拟环境就绪」会话。
 */
export const POST = withBff(async (
  request: Request,
  { params }: { params: Promise<{ id: string }> }
) => {
  const session = await requireRole("student");
  const { id } = await params;
  if (!id) {
    throw BffError.badRequest(t("labIdRequired"));
  }

  const body = await request.json().catch(() => ({}));
  const workbenchType = parseWorkbenchType(body.workbenchType);
  if (!workbenchType) {
    throw BffError.badRequest(t("invalidModuleType"));
  }

  return NextResponse.json(
    await backendAdminJson("/api/workspaces/start", {
      method: "POST",
      body: JSON.stringify({
        userId: session.userId,
        labId: id,
        workbenchType,
      }),
    })
  );
}, t("workspaceStartFailed"));
