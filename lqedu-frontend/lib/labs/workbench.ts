import type { WorkbenchType } from "@/lib/student-labs";

/** 工作台类型 → ToolShell 初始 tab */
export function getInitialToolKey(workbenchType: WorkbenchType): string {
  switch (workbenchType) {
    case "vscode":
      return "vscode";
    case "terminal":
      return "terminal";
    case "ai-studio":
      return "ai-studio";
    case "jupyter":
    default:
      return "jupyter";
  }
}
