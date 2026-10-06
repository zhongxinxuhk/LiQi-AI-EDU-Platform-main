import {
  readLabDetail,
  readLabSummary,
  toLabExperiment,
  type LabSummaryDto,
} from "@/lib/labs/contract";
import type {
  LabExperiment,
  LabListQuery,
  StartWorkspaceInput,
  WorkspaceCapability,
  WorkspaceSession,
} from "@/lib/labs/types";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.labs");

async function parseJson(response: Response): Promise<unknown> {
  const body = await response.json().catch(() => ({}));
  if (!response.ok) {
    const message =
      typeof body === "object" && body && "message" in body && typeof body.message === "string"
        ? body.message
        : t("requestFailedHttp", { status: response.status });
    throw new Error(message);
  }
  return body;
}

function buildQuery(query: LabListQuery = {}) {
  const params = new URLSearchParams();
  if (query.type && query.type !== "all") {
    params.set("type", query.type);
  }
  if (query.q?.trim()) {
    params.set("q", query.q.trim());
  }
  const text = params.toString();
  return text ? `?${text}` : "";
}

/** 浏览器端实验目录 / 工作区 API 客户端（统一走 BFF，数据来自后端真实接口）。 */
export async function listLabs(query: LabListQuery = {}): Promise<LabExperiment[]> {
  const response = await fetch(`/api/labs${buildQuery(query)}`, {
    credentials: "include",
    cache: "no-store",
  });
  const body = await parseJson(response);
  if (!Array.isArray(body)) {
    throw new Error(t("listDataInvalid"));
  }
  return body
    .map(readLabSummary)
    .filter((item): item is LabSummaryDto => item !== null)
    .map((item) => toLabExperiment(item));
}

export async function getLab(id: string): Promise<LabExperiment> {
  const response = await fetch(`/api/labs/${encodeURIComponent(id)}`, {
    credentials: "include",
    cache: "no-store",
  });
  const dto = readLabDetail(await parseJson(response));
  if (!dto) {
    throw new Error(t("detailDataInvalid"));
  }
  return toLabExperiment(dto, dto.notIntegrated);
}

export async function getWorkspaceCapability(): Promise<WorkspaceCapability> {
  const response = await fetch("/api/workspaces/capability", {
    credentials: "include",
    cache: "no-store",
  });
  const body = await parseJson(response);
  if (typeof body !== "object" || body === null) {
    throw new Error(t("envDataInvalid"));
  }
  const record = body as Record<string, unknown>;
  if (typeof record.available !== "boolean") {
    throw new Error(t("envDataInvalid"));
  }
  return {
    available: record.available,
    provisioner: typeof record.provisioner === "string" ? record.provisioner : "unknown",
    message: typeof record.message === "string" ? record.message : null,
  };
}

export async function startWorkspace(
  labId: string,
  input: StartWorkspaceInput
): Promise<WorkspaceSession> {
  const response = await fetch(`/api/labs/${encodeURIComponent(labId)}/workspace/start`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    credentials: "include",
    body: JSON.stringify(input),
  });
  return (await parseJson(response)) as WorkspaceSession;
}

/** 预留：停止工作区（第 6 期后端 stop 接口已实现，前端暂无调用入口）。 */
export async function stopWorkspace(
  sessionId: string
): Promise<{ ok: boolean; sessionId: string; status: string }> {
  const response = await fetch(`/api/workspaces/${encodeURIComponent(sessionId)}/stop`, {
    method: "POST",
    credentials: "include",
  });
  return (await parseJson(response)) as { ok: boolean; sessionId: string; status: string };
}
