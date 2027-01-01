import type { ToolShellTool } from "@/components/tools/tool-shell";

export interface WorkspaceSession {
  sessionId: string;
  userId: string;
  labId: string;
  status: string;
  expiresAt: string;
  tools: ToolShellTool[];
}
