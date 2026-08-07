import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getLabExperimentById } from "@/lib/labs/catalog";
import { buildMockWorkspaceSession, shouldUseBackendWorkspace } from "@/lib/labs/mock-workspace";
import type { WorkbenchType } from "@/lib/student-labs";
import { getSession } from "@/lib/session";

const WORKBENCH_TYPES: WorkbenchType[] = ["jupyter", "vscode", "terminal", "ai-studio"];

function parseWorkbenchType(value: unknown): WorkbenchType | null {
  return typeof value === "string" && WORKBENCH_TYPES.includes(value as WorkbenchType)
    ? (value as WorkbenchType)
    : null;
}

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
    const experiment = getLabExperimentById(id);
    if (!experiment) {
      return NextResponse.json({ message: "实验不存在。" }, { status: 404 });
    }

    const body = await request.json().catch(() => ({}));
    const workbenchType = parseWorkbenchType(body.workbenchType);
    if (!workbenchType) {
      return NextResponse.json({ message: "请选择有效的实验模块类型。" }, { status: 400 });
    }

    if (!experiment.workbenches.some((item) => item.type === workbenchType)) {
      return NextResponse.json({ message: "当前实验不支持该实验模块。" }, { status: 400 });
    }

    // 默认 mock：前端可独立跑通工作台数据流；后端就绪后设 LAB_WORKSPACE_USE_BACKEND=1
    if (!shouldUseBackendWorkspace()) {
      return NextResponse.json(
        buildMockWorkspaceSession({
          userId: session.userId,
          labId: id,
          workbenchType,
        })
      );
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
  } catch (error) {
    const message = error instanceof Error ? error.message : "启动实验工作区失败。";
    return NextResponse.json({ message }, { status: 400 });
  }
}
