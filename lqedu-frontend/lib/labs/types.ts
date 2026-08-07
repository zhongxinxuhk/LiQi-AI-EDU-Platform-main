import type { ToolShellTool } from "@/components/tools/tool-shell";
import type { LabExperiment, LabType, WorkbenchType } from "@/lib/student-labs";

export type { LabExperiment, LabType, LabStatus, WorkbenchType, WorkbenchOption, LabStep, LabResource } from "@/lib/student-labs";
export type { ToolShellTool };

/** 与后端 WorkspaceSessionResponse 对齐的工作区会话契约 */
export interface WorkspaceSession {
  sessionId: string;
  userId: string;
  labId: string;
  status: string;
  expiresAt: string;
  tools: ToolShellTool[];
  /** mock 模式下为 true，便于前端区分真实容器与占位页 */
  mock?: boolean;
}

export interface LabListQuery {
  type?: LabType | "all";
  q?: string;
}

export interface StartWorkspaceInput {
  workbenchType: WorkbenchType;
}

export interface LabApiErrorBody {
  message: string;
}
