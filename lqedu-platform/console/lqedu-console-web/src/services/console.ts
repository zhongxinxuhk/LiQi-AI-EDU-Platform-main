import { apiUrl } from '@/config/env';
import { authHeaders } from './auth';

export interface PingResponse {
  service: string;
  version: string;
  storage: string;
  tables: number;
  schema: string;
}

export interface HealthComponent {
  status: string;
  details?: Record<string, unknown>;
}

export interface HealthResponse {
  status: string;
  components?: Record<string, HealthComponent>;
}

async function getJson<T>(url: string): Promise<T> {
  const res = await fetch(apiUrl(url), { headers: { Accept: 'application/json', ...authHeaders() } });
  // 健康检查在 DOWN 时返回 503，但正文仍是可用 JSON，这里照常解析
  return (await res.json()) as T;
}

export const fetchPing = () => getJson<PingResponse>('/api/v1/ping');
export const fetchHealth = () => getJson<HealthResponse>('/actuator/health');
