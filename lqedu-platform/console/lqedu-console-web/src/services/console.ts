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

export interface MiddlewareComponent {
  name: string;
  status: string;
  latencyMs: number;
  detail?: string;
  error?: string;
}

export interface MiddlewareHealth {
  status: string;
  checkedAt: string;
  components: MiddlewareComponent[];
}

export interface DatasourceRow {
  id: string;
  name: string;
  role: string;
  engine: string;
  state: string;
  locked: number;
  default_schema?: string;
  pool_min: number;
  pool_max: number;
  last_tested_at?: string;
  last_test_ok?: number;
  updated_at: string;
}

async function getJson<T>(url: string): Promise<T> {
  const res = await fetch(url, { headers: { Accept: 'application/json', ...authHeaders() } });
  // 健康检查在 DOWN 时返回 503，但正文仍是可用 JSON，这里照常解析
  return (await res.json()) as T;
}

export const fetchPing = () => getJson<PingResponse>('/api/v1/ping');
export const fetchHealth = () => getJson<HealthResponse>('/actuator/health');
export const fetchMiddlewareHealth = () => getJson<MiddlewareHealth>('/api/system/middleware/health');
export const fetchDatasources = () => getJson<DatasourceRow[]>('/api/v1/datasources');