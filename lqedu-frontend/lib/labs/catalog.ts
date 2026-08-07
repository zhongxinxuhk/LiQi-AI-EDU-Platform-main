import {
  LAB_EXPERIMENTS,
  getDefaultWorkbench,
  getLabExperiment,
  type LabExperiment,
  type LabType,
} from "@/lib/student-labs";
import type { LabListQuery } from "@/lib/labs/types";

/**
 * 实验目录数据源（当前为前端 mock 目录）。
 * 后端实验 CRUD 就绪后，由 BFF 改为调用 Java API，本文件可删除。
 */
export function listLabExperiments(query: LabListQuery = {}): LabExperiment[] {
  const type = query.type && query.type !== "all" ? query.type : undefined;
  const q = query.q?.trim().toLowerCase() ?? "";

  return LAB_EXPERIMENTS.filter((experiment) => {
    const matchType = !type || experiment.type === type;
    const matchSearch =
      !q ||
      experiment.name.toLowerCase().includes(q) ||
      experiment.course.toLowerCase().includes(q) ||
      experiment.summary.toLowerCase().includes(q) ||
      experiment.tags.some((tag) => tag.toLowerCase().includes(q));
    return matchType && matchSearch;
  });
}

export function getLabExperimentById(id: string): LabExperiment | undefined {
  return getLabExperiment(id);
}

export function listLabExperimentIds(): string[] {
  return LAB_EXPERIMENTS.map((experiment) => experiment.id);
}

export { getDefaultWorkbench, LAB_EXPERIMENTS };
export type { LabType };
