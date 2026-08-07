import type { LabExperiment, LabListQuery, StartWorkspaceInput, WorkspaceSession } from "@/lib/labs/types";

async function parseJson<T>(response: Response): Promise<T> {
  const body = await response.json().catch(() => ({}));
  if (!response.ok) {
    const message =
      typeof body === "object" && body && "message" in body && typeof body.message === "string"
        ? body.message
        : `请求失败（HTTP ${response.status}）`;
    throw new Error(message);
  }
  return body as T;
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

/** 浏览器端实验目录 / 工作区 API 客户端（统一走 BFF） */
export async function listLabs(query: LabListQuery = {}): Promise<LabExperiment[]> {
  const response = await fetch(`/api/labs${buildQuery(query)}`, {
    credentials: "include",
    cache: "no-store",
  });
  return parseJson<LabExperiment[]>(response);
}

export async function getLab(id: string): Promise<LabExperiment> {
  const response = await fetch(`/api/labs/${encodeURIComponent(id)}`, {
    credentials: "include",
    cache: "no-store",
  });
  return parseJson<LabExperiment>(response);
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
  return parseJson<WorkspaceSession>(response);
}

/** 预留：停止工作区（后端未实现时 BFF 返回 stub） */
export async function stopWorkspace(sessionId: string): Promise<{ ok: boolean; message?: string }> {
  const response = await fetch(`/api/workspaces/${encodeURIComponent(sessionId)}/stop`, {
    method: "POST",
    credentials: "include",
  });
  return parseJson(response);
}
