import type { LabExperiment, LabResource, LabType } from "@/lib/student-labs";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.labs");

/**
 * 学生实验的数据契约：后端 DTO（{@code StudentLabSummaryResponse} /
 * {@code StudentLabDetailResponse}）→ 展示模型 {@link LabExperiment}。
 *
 * <p>校验器必须覆盖渲染期会被解引用的<b>每个</b>字段（项目约定）：列表里单条不合法
 * 只丢弃该条，详情不合法则抛错交由页面呈现错误态 —— 能降级一条，不能崩整页。
 *
 * <p>映射口径：只映射后端真实存在的字段；暂无数据源的字段（状态/进度/截止时间/
 * 目标/步骤/资料/实验模块）一律置 null 或空数组，由页面按「未接入」呈现，
 * 前端不猜测、不补造。
 */

/** 与后端 StudentLabSummaryResponse 对齐 */
export interface LabSummaryDto {
  id: string;
  courseId: string;
  courseName: string;
  title: string;
  type: string;
  imageName: string | null;
  datasetName: string | null;
  cpuMilli: number;
  memoryMb: number;
  gpu: number;
  instructions: string | null;
  updatedAt: string;
}

/** 与后端 StudentLabDetailResponse 对齐 */
export interface LabDetailDto extends LabSummaryDto {
  notIntegrated: string[];
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

function readString(source: Record<string, unknown>, key: string): string | null {
  const value = source[key];
  return typeof value === "string" ? value : null;
}

function readNumber(source: Record<string, unknown>, key: string): number | null {
  const value = source[key];
  return typeof value === "number" && Number.isFinite(value) ? value : null;
}

export function readLabSummary(data: unknown): LabSummaryDto | null {
  if (!isRecord(data)) {
    return null;
  }
  const id = readString(data, "id");
  const courseName = readString(data, "courseName");
  const title = readString(data, "title");
  const updatedAt = readString(data, "updatedAt");
  const cpuMilli = readNumber(data, "cpuMilli");
  const memoryMb = readNumber(data, "memoryMb");
  const gpu = readNumber(data, "gpu");
  if (!id || !courseName || !title || !updatedAt
      || cpuMilli === null || memoryMb === null || gpu === null) {
    return null;
  }
  return {
    id,
    courseId: readString(data, "courseId") ?? "",
    courseName,
    title,
    type: readString(data, "type") ?? "",
    imageName: readString(data, "imageName"),
    datasetName: readString(data, "datasetName"),
    cpuMilli,
    memoryMb,
    gpu,
    instructions: readString(data, "instructions"),
    updatedAt,
  };
}

export function readLabDetail(data: unknown): LabDetailDto | null {
  const summary = readLabSummary(data);
  if (!summary || !isRecord(data)) {
    return null;
  }
  const raw = data.notIntegrated;
  const notIntegrated = Array.isArray(raw)
    ? raw.filter((item): item is string => typeof item === "string")
    : [];
  return { ...summary, notIntegrated };
}

const LAB_TYPE_MAP: Record<string, LabType> = {
  CODING: "coding",
  TRAINING: "training",
  DATA: "data",
};

export function toLabExperiment(dto: LabSummaryDto, notIntegrated: string[] = []): LabExperiment {
  return {
    id: dto.id,
    name: dto.title,
    type: LAB_TYPE_MAP[dto.type.trim().toUpperCase()] ?? null,
    course: dto.courseName,
    environment: dto.imageName,
    summary: dto.instructions,
    resources: buildResources(dto),
    // 平台暂无「模板 → 实验模块」映射数据；详见后端 notIntegrated 声明
    workbenches: [],
    // 以下字段暂无数据源：保持 null / 空数组，由页面标注「未接入」
    status: null,
    deadline: null,
    progress: null,
    duration: null,
    objectives: [],
    tags: [],
    steps: [],
    notIntegrated,
  };
}

function buildResources(dto: LabSummaryDto): LabResource[] {
  const resources: LabResource[] = [
    { label: "CPU", value: t("unitCores", { count: (dto.cpuMilli / 1000).toFixed(1) }) },
    { label: t("resourceMemory"), value: formatMemory(dto.memoryMb) },
    { label: "GPU", value: t("unitCards", { count: dto.gpu }) },
  ];
  if (dto.imageName) {
    resources.push({ label: t("resourceImage"), value: dto.imageName });
  }
  if (dto.datasetName) {
    resources.push({ label: t("resourceDataset"), value: dto.datasetName });
  }
  return resources;
}

function formatMemory(memoryMb: number): string {
  return memoryMb > 0 && memoryMb % 1024 === 0
    ? `${memoryMb / 1024} GB`
    : `${memoryMb} MB`;
}
