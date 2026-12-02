import { authHeaders } from './auth';

async function request<T>(url: string, options: RequestInit = {}): Promise<T> {
  const headers: Record<string, string> = {
    Accept: 'application/json',
    ...authHeaders(),
    ...((options.headers as Record<string, string>) || {}),
  };
  if (options.body) {
    headers['Content-Type'] = 'application/json';
  }
  const res = await fetch(url, { ...options, headers });
  if (res.status === 204) {
    return undefined as T;
  }
  const data = await res.json().catch(() => ({}));
  if (!res.ok) {
    throw new Error((data as { message?: string }).message || `请求失败（${res.status}）`);
  }
  return data as T;
}

export interface ServiceRow {
  id: string;
  code: string;
  name: string;
  endpoint: string;
  protocol: string;
  port: number;
  health_path: string;
  description?: string;
  enabled: number;
  state: string;
  app_version?: string;
  host?: string;
  configured: boolean;
  last_checked_at?: string;
  last_note?: string;
}

export interface ServiceTestResult {
  ok: boolean;
  statusCode: number;
  version?: string;
  latencyMs: number;
  message: string;
  endpoint: string;
}

export const listServices = () => request<ServiceRow[]>('/api/v1/services');
export const updateServiceHost = (code: string, host: string) =>
  request<ServiceRow>(`/api/v1/services/${code}`, {
    method: 'PUT',
    body: JSON.stringify({ host }),
  });
export const testServiceHost = (code: string, host: string) =>
  request<ServiceTestResult>(`/api/v1/services/${code}/test`, {
    method: 'POST',
    body: JSON.stringify({ host }),
  });

export interface DatasourceRow {
  id: string;
  name: string;
  role: string;
  engine: string;
  state: string;
  host?: string;
  port?: number;
  database_name?: string;
  username?: string;
  has_password?: boolean;
  default_schema?: string;
  pool_min: number;
  pool_max: number;
  last_tested_at?: string;
  last_test_ok?: number;
  last_test_note?: string;
}

export interface DatasourceInput {
  name: string;
  role: string;
  engine: string;
  host?: string;
  port?: number;
  databaseName?: string;
  username?: string;
  password?: string;
  poolMin?: number;
  poolMax?: number;
  state: string;
}

export interface DatasourceTestInput {
  id?: string;
  engine: string;
  host?: string;
  port?: number;
  databaseName?: string;
  username?: string;
  password?: string;
}

export interface DatasourceTestResult {
  ok: boolean;
  message: string;
  version?: string;
  latencyMs: number;
}

export const listDatasources = () => request<DatasourceRow[]>('/api/v1/datasources');
export const testDatasourceConnection = (body: DatasourceTestInput) =>
  request<DatasourceTestResult>('/api/v1/datasources/test', {
    method: 'POST',
    body: JSON.stringify(body),
  });
export const createDatasource = (body: DatasourceInput) =>
  request<DatasourceRow>('/api/v1/datasources', { method: 'POST', body: JSON.stringify(body) });
export const updateDatasource = (id: string, body: DatasourceInput) =>
  request<DatasourceRow>(`/api/v1/datasources/${id}`, { method: 'PUT', body: JSON.stringify(body) });
export const deleteDatasource = (id: string) =>
  request<void>(`/api/v1/datasources/${id}`, { method: 'DELETE' });
export const testDatasource = (id: string) =>
  request<{ id: string; state: string }>(`/api/v1/datasources/${id}/test`, { method: 'POST' });

export interface MiddlewareRow {
  id: string;
  name: string;
  kind: string;
  endpoint: string;
  username?: string;
  params_json?: string;
  enabled: number;
  state: string;
  has_secret?: boolean;
  last_checked_at?: string;
  last_note?: string;
}

export interface MiddlewareInput {
  name: string;
  kind: string;
  endpoint: string;
  username?: string;
  secret?: string;
  paramsJson?: string;
  bucket?: string;
  region?: string;
  redisDb?: number;
  rabbitVhost?: string;
  project?: string;
  domain?: string;
  pveCluster?: string;
  enabled: boolean;
}

export const listMiddleware = () => request<MiddlewareRow[]>('/api/v1/middleware');
export const createMiddleware = (body: MiddlewareInput) =>
  request<MiddlewareRow>('/api/v1/middleware', { method: 'POST', body: JSON.stringify(body) });
export const updateMiddleware = (id: string, body: MiddlewareInput) =>
  request<MiddlewareRow>(`/api/v1/middleware/${id}`, { method: 'PUT', body: JSON.stringify(body) });
export const deleteMiddleware = (id: string) =>
  request<void>(`/api/v1/middleware/${id}`, { method: 'DELETE' });
export const probeMiddleware = (id: string) =>
  request<{ ok: boolean; note: string }>(`/api/v1/middleware/${id}/probe`, { method: 'POST' });

export interface TaskRow {
  id: string;
  title?: string;
  type: string;
  state: string;
  progress_current: number;
  progress_total: number;
  message?: string;
  payload_json?: string;
  error_detail?: string;
  created_at: string;
  started_at?: string;
  finished_at?: string;
}

export const listTasks = (limit = 30) => request<TaskRow[]>(`/api/v1/tasks?limit=${limit}`);
export const getTask = (id: string) => request<TaskRow>(`/api/v1/tasks/${id}`);