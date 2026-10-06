/**
 * 学生实验的展示契约（原 mock 目录已于第 6 期移除，数据来自后端真实接口）。
 *
 * <p>字段口径：
 * <ul>
 *   <li>id / name / course / type / environment / summary / resources 来自
 *       {@code edu_experiment_template} 及其关联的课程、镜像、数据集；</li>
 *   <li><b>status / deadline / progress / duration / objectives / tags / steps /
 *       workbenches 平台暂无数据源</b>（模板无对应字段、也无学生-实验进度表），
 *       保持 {@code null} / 空数组，由页面按「保留外观 + 数据位标注未接入」呈现，
 *       不得用近似值或演示数据填充；</li>
 *   <li>{@code notIntegrated} 是后端对上述缺口的原文声明（仅详情接口返回），前端原样展示。</li>
 * </ul>
 */

export type LabType = "coding" | "training" | "data";
export type LabStatus = "available" | "inProgress" | "completed" | "expired";
export type WorkbenchType = "jupyter" | "vscode" | "terminal" | "ai-studio";

export interface LabStep {
  title: string;
  description: string;
  estimatedMinutes: number;
  status: "done" | "current" | "pending";
}

export interface LabResource {
  label: string;
  value: string;
}

export interface WorkbenchOption {
  type: WorkbenchType;
  name: string;
  description: string;
  bestFor: string;
  startup: string;
}

export interface LabExperiment {
  id: string;
  name: string;
  type: LabType | null;
  course: string;
  environment: string | null;
  summary: string | null;
  resources: LabResource[];
  workbenches: WorkbenchOption[];
  status: LabStatus | null;
  deadline: string | null;
  progress: number | null;
  duration: string | null;
  objectives: string[];
  tags: string[];
  steps: LabStep[];
  /** 后端声明的未接入清单（列表接口为空数组；详情接口原文返回）。 */
  notIntegrated: string[];
}

/** 工作台类型白名单：进入实验控制台时用于校验 query 参数。 */
export const WORKBENCH_TYPES: WorkbenchType[] = ["jupyter", "vscode", "terminal", "ai-studio"];

/**
 * 解析工作台类型：未知 / 缺省一律回落到平台默认的 jupyter。
 *
 * <p>平台当前没有「实验模板 → 实验模块」的映射数据（见 {@code notIntegrated}），
 * 故此处只做白名单收敛，不猜测具体模块。
 */
export function normalizeWorkbenchType(value: unknown): WorkbenchType {
  return typeof value === "string" && WORKBENCH_TYPES.includes(value as WorkbenchType)
    ? (value as WorkbenchType)
    : "jupyter";
}

export function getDefaultWorkbench(experiment: LabExperiment): WorkbenchType {
  return experiment.workbenches[0]?.type ?? "jupyter";
}
