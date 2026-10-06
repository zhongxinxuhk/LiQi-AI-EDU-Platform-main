import type { ToolShellTool } from "@/components/tools/tool-shell";
import type { WorkbenchType } from "@/lib/student-labs";

export type {
  LabExperiment,
  LabResource,
  LabStatus,
  LabStep,
  LabType,
  WorkbenchOption,
  WorkbenchType,
} from "@/lib/student-labs";
export type { ToolShellTool };

/** 与后端 WorkspaceSessionResponse 对齐的工作区会话契约 */
export interface WorkspaceSession {
  sessionId: string;
  userId: string;
  labId: string;
  status: string;
  expiresAt: string;
  tools: ToolShellTool[];
}

/** 与后端 WorkspaceCapabilityResponse 对齐的实验环境能力声明 */
export interface WorkspaceCapability {
  available: boolean;
  provisioner: string;
  message: string | null;
}

export interface LabListQuery {
  type?: "coding" | "training" | "data" | "all";
  q?: string;
}

export interface StartWorkspaceInput {
  workbenchType: WorkbenchType;
}

export interface LabApiErrorBody {
  message: string;
}
