import { apiUrl } from '@/config/env';
import { authHeaders } from './auth';

export interface DockerServicePolicy {
  serviceCode: string;
  desiredReplicas: number;
  autoFailover: boolean;
  lbStrategy: 'ROUND_ROBIN' | 'LEAST_CONN' | 'IP_HASH' | string;
  updatedAt?: string;
}

export interface DockerServiceGroup {
  service: string;
  tier: string;
  desiredReplicas: number;
  totalReplicas: number;
  runningReplicas: number;
  retainedStoppedReplicas: number;
  autoFailover: boolean;
  lbStrategy: string;
  loadBalanced: boolean;
  networks: string[];
}

export interface DockerContainerRow {
  id: string;
  shortId: string;
  name: string;
  service: string;
  tier: string;
  loadBalanced: boolean;
  retained: boolean;
  image: string;
  state: string;
  status: string;
  networks: string[];
  publishedPorts: string[];
}

export interface DockerNetworkRow {
  name: string;
  driver: string;
  internal: boolean;
  containerCount: number;
}

export interface DockerOverviewResponse {
  enabled: boolean;
  connected: boolean;
  endpoint: string;
  composeProject: string;
  message?: string;
  engineVersion?: string;
  hostCpus?: number;
  hostMemoryBytes?: number;
  managedContainerCount?: number;
  runningContainerCount?: number;
  retainedStoppedCount?: number;
  serviceCount?: number;
  loadBalancedServiceCount?: number;
  policies?: DockerServicePolicy[];
  services: DockerServiceGroup[];
  containers: DockerContainerRow[];
  networks: DockerNetworkRow[];
}

export interface DockerLogsResponse {
  containerId: string;
  name: string;
  service: string;
  tail: number;
  logs: string;
}

async function dockerReq<T>(url: string, options: RequestInit = {}): Promise<T> {
  const headers: Record<string, string> = {
    Accept: 'application/json',
    ...authHeaders(),
    ...((options.headers as Record<string, string>) || {}),
  };
  if (options.body) {
    headers['Content-Type'] = 'application/json';
  }
  const res = await fetch(apiUrl(url), { ...options, headers });
  const data = await res.json().catch(() => ({}));
  if (!res.ok) {
    throw new Error((data as { message?: string }).message || `请求失败（${res.status}）`);
  }
  return data as T;
}

export const fetchDockerOverview = () => dockerReq<DockerOverviewResponse>('/api/v1/docker/overview');

export const scaleDockerService = (
  service: string,
  payload: { desiredReplicas: number; autoFailover?: boolean; lbStrategy?: string },
) =>
  dockerReq<{
    ok: boolean;
    service: string;
    policy: DockerServicePolicy;
    createdContainers: string[];
    stoppedRetainedContainers: string[];
  }>(`/api/v1/docker/services/${encodeURIComponent(service)}/scale`, {
    method: 'POST',
    body: JSON.stringify(payload),
  });

export const startDockerContainer = (id: string) =>
  dockerReq<{ ok: boolean }>(`/api/v1/docker/containers/${encodeURIComponent(id)}/start`, { method: 'POST' });

export const stopDockerContainer = (id: string) =>
  dockerReq<{ ok: boolean }>(`/api/v1/docker/containers/${encodeURIComponent(id)}/stop`, { method: 'POST' });

export const restartDockerContainer = (id: string) =>
  dockerReq<{ ok: boolean }>(`/api/v1/docker/containers/${encodeURIComponent(id)}/restart`, { method: 'POST' });

export const replaceDockerContainer = (id: string, reason?: string) =>
  dockerReq<{ ok: boolean; replacementContainerId: string; retainedOldContainer: string }>(
    `/api/v1/docker/containers/${encodeURIComponent(id)}/replace`,
    {
      method: 'POST',
      body: JSON.stringify({ reason: reason || '运维手动替换' }),
    },
  );

export const deleteDockerContainer = (id: string) =>
  dockerReq<{ ok: boolean; deleted: string }>(`/api/v1/docker/containers/${encodeURIComponent(id)}`, {
    method: 'DELETE',
  });

export const reconcileDockerFailover = () =>
  dockerReq<{ ok: boolean; recoveredCount: number }>('/api/v1/docker/reconcile', { method: 'POST' });

export const fetchDockerContainerLogs = (id: string, tail = 150) =>
  dockerReq<DockerLogsResponse>(`/api/v1/docker/containers/${encodeURIComponent(id)}/logs?tail=${tail}`);
