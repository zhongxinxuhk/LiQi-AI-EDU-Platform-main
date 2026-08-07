import type { ToolShellTool } from "@/components/tools/tool-shell";
import type { WorkbenchType } from "@/lib/student-labs";
import type { WorkspaceSession } from "@/lib/labs/types";

const PLACEHOLDER_BASE = "/lab-placeholders";

function tool(
  partial: Omit<ToolShellTool, "statusLabel" | "statusTone" | "timeoutMs"> &
    Partial<Pick<ToolShellTool, "statusLabel" | "statusTone" | "timeoutMs">>
): ToolShellTool {
  return {
    timeoutMs: 12000,
    statusLabel: "模拟环境就绪",
    statusTone: "success",
    ...partial,
  };
}

/** 按工作台类型签发与真实契约同形的 tools，src 指向本地占位页 */
export function buildMockTools(workbenchType: WorkbenchType): ToolShellTool[] {
  switch (workbenchType) {
    case "vscode":
      return [
        tool({
          key: "vscode",
          label: "代码编辑",
          title: "VS Code Web",
          src: `${PLACEHOLDER_BASE}/vscode.html`,
          resources: [
            { label: "CPU", value: "4 vCPU" },
            { label: "MEM", value: "8 GB" },
          ],
        }),
        tool({
          key: "terminal",
          label: "终端",
          title: "终端",
          src: `${PLACEHOLDER_BASE}/terminal.html`,
          resources: [
            { label: "SHELL", value: "bash" },
            { label: "CWD", value: "/workspace" },
          ],
        }),
      ];
    case "terminal":
      return [
        tool({
          key: "terminal",
          label: "终端",
          title: "终端",
          src: `${PLACEHOLDER_BASE}/terminal.html`,
          resources: [
            { label: "SHELL", value: "bash" },
            { label: "CWD", value: "/workspace" },
          ],
        }),
      ];
    case "ai-studio":
      return [
        tool({
          key: "ai-studio",
          label: "AI Studio",
          title: "AI Studio",
          src: `${PLACEHOLDER_BASE}/ai-studio.html`,
          resources: [
            { label: "GPU", value: "模拟" },
            { label: "JOB", value: "idle" },
          ],
        }),
        tool({
          key: "tensorboard",
          label: "训练可视化",
          title: "TensorBoard",
          src: `${PLACEHOLDER_BASE}/tensorboard.html`,
          statusTone: "warning",
          statusLabel: "日志同步中（模拟）",
          resources: [
            { label: "STEP", value: "0" },
            { label: "RUN", value: "demo" },
          ],
        }),
      ];
    case "jupyter":
    default:
      return [
        tool({
          key: "jupyter",
          label: "Notebook 编程",
          title: "JupyterLab",
          src: `${PLACEHOLDER_BASE}/jupyter.html`,
          resources: [
            { label: "CPU", value: "2 vCPU" },
            { label: "MEM", value: "4 GB" },
          ],
        }),
        tool({
          key: "mlflow",
          label: "实验跟踪",
          title: "MLflow",
          src: `${PLACEHOLDER_BASE}/mlflow.html`,
          resources: [
            { label: "RUNS", value: "0" },
            { label: "MODEL", value: "N/A" },
          ],
        }),
      ];
  }
}

export function buildMockWorkspaceSession(input: {
  userId: string;
  labId: string;
  workbenchType: WorkbenchType;
  sessionTtlHours?: number;
}): WorkspaceSession {
  const hours = input.sessionTtlHours ?? 4;
  const expiresAt = new Date(Date.now() + hours * 60 * 60 * 1000).toISOString();

  return {
    sessionId: crypto.randomUUID(),
    userId: input.userId,
    labId: input.labId,
    status: "RUNNING",
    expiresAt,
    tools: buildMockTools(input.workbenchType),
    mock: true,
  };
}

export { getInitialToolKey } from "@/lib/labs/workbench";

/** 默认走 mock；设置 LAB_WORKSPACE_USE_BACKEND=1 后走 Java 工作区 */
export function shouldUseBackendWorkspace(): boolean {
  return process.env.LAB_WORKSPACE_USE_BACKEND === "1";
}
