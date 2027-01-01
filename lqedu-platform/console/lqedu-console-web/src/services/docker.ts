import { apiUrl } from '@/config/env';
import { authHeaders } from './auth';

export interface DockerServiceGroup {
  service: string;
  tier: string;
  totalReplicas: number;
  runningReplicas: number;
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
  serviceCount?: number;
  loadBalancedServiceCount?: number;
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
  const res = await fetch(apiUrl(url), {
    ...options,
    headers: {
      Accept: 'application/json',
      ...authHeaders(),
      ...((options.headers as Record<string, string>) || {}),
    },
  });
  const data = await res.json().catch(() => ({}));
  if (!res.ok) {
    throw new Error((data as { message?: string }).message || `请求失败（${res.status}）`);
  }
  return data as T;
}

export const fetchDockerOverview = () => dockerReq<DockerOverviewResponse>('/api/v1/docker/overview');
export const startDockerContainer = (id: string) =>
  dockerReq<{ ok: boolean }>(`/api/v1/docker/containers/${encodeURIComponent(id)}/start`, { method: 'POST' });
export const stopDockerContainer = (id: string) =>
  dockerReq<{ ok: boolean }>(`/api/v1/docker/containers/${encodeURIComponent(id)}/stop`, { method: 'POST' });
export const restartDockerContainer = (id: string) =>
  dockerReq<{ ok: boolean }>(`/api/v1/docker/containers/${encodeURIComponent(id)}/restart`, { method: 'POST' });
export const fetchDockerContainerLogs = (id: string, tail = 150) =>
  dockerReq<DockerLogsResponse>(`/api/v1/docker/containers/${encodeURIComponent(id)}/logs?tail=${tail}`);
