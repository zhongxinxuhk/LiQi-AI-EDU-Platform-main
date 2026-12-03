import { authHeaders } from './auth';

export class ApiRequestError extends Error {
  readonly status: number;

  constructor(message: string, status: number) {
    super(message);
    this.name = 'ApiRequestError';
    this.status = status;
  }
}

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
    throw new ApiRequestError(
      (data as { message?: string }).message || `请求失败（${res.status}）`,
      res.status,
    );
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
  app_id?: string;
  domain?: string;
  tier?: string;
  owner?: string;
  git_sha?: string;
  build_time?: string;
  api_prefix?: string;
  openapi_url?: string;
  health_url?: string;
  metrics_url?: string;
  event_topics?: string;
  manifest_json?: string;
  drift_state?: string;
  lifecycle?: string;
  registered_at?: string;
  instance_count?: number;
  instance_up?: number;
  instance_down?: number;
  last_seen_at?: string;
  health_state?: string;
  datasources?: ServiceDatasourceBinding[];
}

export interface ServiceInstance {
  id: string;
  service_id: string;
  instance_key: string;
  host?: string;
  port?: number;
  zone?: string;
  version?: string;
  state: 'UP' | 'DOWN' | 'DRAINING' | string;
  health_url?: string;
  started_at?: string;
  last_seen_at?: string;
  last_checked_at?: string;
  last_latency_ms?: number;
  last_note?: string;
  last_seen_source?: string;
  p95_latency_ms?: number;
  minute_probes?: number;
  minute_failures?: number;
}

export interface ServiceHealthMinute {
  instance_key: string;
  minute: string;
  probes: number;
  failures: number;
  p95_latency_ms?: number;
  latency_sum_ms?: number;
  latency_max_ms?: number;
}

export interface ServiceHealthResponse {
  service: ServiceRow;
  instances: ServiceInstance[];
  minutes: ServiceHealthMinute[];
}

export interface ServiceProbeResult {
  instanceKey: string;
  ok: boolean;
  statusCode: number;
  latencyMs: number;
  message: string;
  endpoint: string;
}

export interface ServiceDatasourceBinding {
  id: string;
  datasource_id: string;
  role: 'PRIMARY' | 'STANDBY' | string;
  schema_name: string;
  sync_state: string;
  sync_note?: string;
  registered_at?: string;
  datasource_name: string;
  engine: string;
  host?: string;
  port?: number;
  database_name?: string;
  datasource_state: string;
}

export interface ServiceDatasourceResponse {
  service_code: string;
  schema_name: string;
  assignments: ServiceDatasourceBinding[];
  available: DatasourceRow[];
}

export interface ServiceDatasourceInput {
  datasources: Array<{ datasourceId: string; role: 'PRIMARY' | 'STANDBY' }>;
}

export const getServiceDatasources = (code: string) =>
  request<ServiceDatasourceResponse>(`/api/v1/services/${code}/datasources`);
export const saveServiceDatasources = (code: string, body: ServiceDatasourceInput) =>
  request<ServiceDatasourceResponse>(`/api/v1/services/${code}/datasources`, {
    method: 'PUT',
    body: JSON.stringify(body),
  });

export interface ServiceDatasourceRuntime {
  configured?: boolean;
  activeRole?: string;
  switches?: number;
  switchedAt?: string;
  lastError?: string;
  primaryAvailable?: boolean;
  standbyAvailable?: boolean;
  primary?: ServiceDatasourceRuntimeTarget;
  standby?: ServiceDatasourceRuntimeTarget;
}

export interface ServiceDatasourceRuntimeTarget {
  id: string;
  role: string;
  engine: string;
  host: string;
  port: number;
  database: string;
}

export interface ServiceDatasourceSelfCheck {
  ok: boolean;
  activeRole?: string;
  userCount?: number;
  latencyMs?: number;
  message?: string;
  status?: ServiceDatasourceRuntime;
}

export const selfCheckServiceDatasources = (code: string) =>
  request<ServiceDatasourceSelfCheck>(`/api/v1/services/${code}/datasources/self-check`, {
    method: 'POST',
  });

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
export const getServiceHealth = (code: string, minutes = 60) =>
  request<ServiceHealthResponse>(`/api/v1/services/${code}/health?minutes=${minutes}`);
export const probeService = (code: string) =>
  request<{ ok: boolean; results: ServiceProbeResult[] }>(`/api/v1/services/${code}/probe`, {
    method: 'POST',
  });

export interface DatasourceRow {
  id: string;
  name: string;
  role: string;
  engine: string;
  state: string;
  locked?: number;
  locked_at?: string;
  locked_by?: string;
  lock_reason?: string;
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
export const enableDatasource = (id: string) =>
  request<DatasourceRow>(`/api/v1/datasources/${id}/enable`, { method: 'POST' });
export const disableDatasource = (id: string, body: { reason: string; confirm: boolean }) =>
  request<DatasourceRow>(`/api/v1/datasources/${id}/disable`, {
    method: 'POST',
    body: JSON.stringify(body),
  });
export const lockDatasource = (id: string, reason?: string) =>
  request<DatasourceRow>(`/api/v1/datasources/${id}/lock`, {
    method: 'POST',
    body: reason ? JSON.stringify({ reason }) : undefined,
  });
export const unlockDatasource = (id: string) =>
  request<DatasourceRow>(`/api/v1/datasources/${id}/unlock`, { method: 'POST' });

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
  queue_code?: string;
  title?: string;
  type: string;
  state: string;
  priority?: number;
  progress_current: number;
  progress_total: number;
  message?: string;
  payload_json?: string;
  error_detail?: string;
  attempts?: number;
  max_attempts?: number;
  timeout_seconds?: number;
  pause_requested?: number;
  cancel_requested?: number;
  lease_until?: string;
  scheduled_at?: string;
  created_by?: string;
  created_at: string;
  started_at?: string;
  finished_at?: string;
}

export type TaskAction =
  | 'start'
  | 'pause'
  | 'resume'
  | 'block'
  | 'unblock'
  | 'cancel'
  | 'retry';

export const listTasks = (limit = 30) => request<TaskRow[]>(`/api/v1/tasks?limit=${limit}`);
export const getTask = (id: string) => request<TaskRow>(`/api/v1/tasks/${id}`);
export const runTaskAction = (id: string, action: TaskAction) =>
  request<TaskRow>(`/api/v1/tasks/${id}/${action}`, { method: 'POST' });

export interface AuditRow {
  id: string;
  actor: string;
  action: string;
  target_type: string;
  target_id?: string;
  before_json?: string;
  after_json?: string;
  ip?: string;
  request_id?: string;
  created_at: string;
}

export const listAudit = (limit = 200) => request<AuditRow[]>(`/api/v1/audit?limit=${limit}`);
export const getAudit = (id: string) => request<AuditRow>(`/api/v1/audit/${id}`);

export interface IamChannelRow {
  id: string;
  name: string;
  organization?: string;
  type: string;
  scene: string;
  endpoint?: string;
  client_id?: string;
  enabled: number;
  state: string;
  sync_state?: string;
  sync_note?: string;
  synced_at?: string;
  last_note?: string;
  last_checked_at?: string;
  has_secret: boolean;
  created_at: string;
  updated_at: string;
}

export interface IamChannelInput {
  name: string;
  type: string;
  scene: string;
  organization?: string;
  endpoint?: string;
  clientId?: string;
  secret?: string;
  enabled: boolean;
}

export interface FeishuSyncResult {
  synced: boolean;
  app_count: number;
  message: string;
}

export const listIamChannels = () => request<IamChannelRow[]>('/api/v1/iam/channels');
export const createIamChannel = (body: IamChannelInput) =>
  request<IamChannelRow>('/api/v1/iam/channels', { method: 'POST', body: JSON.stringify(body) });
export const updateIamChannel = (id: string, body: IamChannelInput) =>
  request<IamChannelRow>(`/api/v1/iam/channels/${id}`, {
    method: 'PUT',
    body: JSON.stringify(body),
  });
export const deleteIamChannel = (id: string) =>
  request<void>(`/api/v1/iam/channels/${id}`, { method: 'DELETE' });
export const syncFeishuApps = () =>
  request<FeishuSyncResult>('/api/v1/iam/channels/feishu/sync', { method: 'POST' });

export interface IdpLoginChannelRow {
  id: string;
  code: string;
  name: string;
  protocol: string;
  authorization_url?: string;
  token_url?: string;
  userinfo_url?: string;
  qr_login_url?: string;
  scopes?: string;
  icon?: string;
  description?: string;
  sort_order: number;
  enabled: number;
  builtin: number;
  created_at: string;
  updated_at: string;
  version: number;
}

export interface IdpLoginChannelInput {
  code?: string;
  name: string;
  protocol: string;
  authorizationUrl?: string;
  tokenUrl?: string;
  userinfoUrl?: string;
  qrLoginUrl?: string;
  scopes?: string;
  icon?: string;
  description?: string;
  sortOrder?: number;
  enabled?: boolean;
}

export const listIdpLoginChannels = () =>
  request<IdpLoginChannelRow[]>('/api/v1/iam/login-channels');
export const createIdpLoginChannel = (body: IdpLoginChannelInput) =>
  request<IdpLoginChannelRow>('/api/v1/iam/login-channels', {
    method: 'POST',
    body: JSON.stringify(body),
  });
export const updateIdpLoginChannel = (id: string, body: IdpLoginChannelInput) =>
  request<IdpLoginChannelRow>(`/api/v1/iam/login-channels/${id}`, {
    method: 'PUT',
    body: JSON.stringify(body),
  });
export const deleteIdpLoginChannel = (id: string) =>
  request<void>(`/api/v1/iam/login-channels/${id}`, { method: 'DELETE' });

export interface OrganizationRow {
  id: string;
  code: string;
  name: string;
  short_name?: string;
  unified_social_credit_code?: string;
  status: string;
  domain_count: number;
  idp_count: number;
  enabled_idp_count: number;
  created_at: string;
  updated_at: string;
  version: number;
}

export interface OrganizationInput {
  code: string;
  name: string;
  shortName?: string;
  unifiedSocialCreditCode?: string;
  status?: string;
}

export interface OrganizationIdpRow {
  id: string;
  organization_id: string;
  name: string;
  type: string;
  mode: string;
  endpoint?: string;
  client_id?: string;
  config: Record<string, unknown>;
  priority: number;
  is_default: number;
  enabled: number;
  state: string;
  sync_state: string;
  sync_note?: string;
  synced_at?: string;
  last_note?: string;
  last_checked_at?: string;
  has_secret: boolean;
  created_at: string;
  updated_at: string;
  version: number;
}

export interface OrganizationIdpInput {
  name: string;
  type: string;
  mode?: string;
  endpoint?: string;
  clientId?: string;
  secret?: string;
  config?: Record<string, unknown>;
  priority?: number;
  isDefault?: boolean;
  enabled?: boolean;
}

export interface OrganizationSyncResult {
  synced: boolean;
  organization_count: number;
  domain_count: number;
  idp_count: number;
  message: string;
  synced_at?: string;
}

export const listOrganizations = () => request<OrganizationRow[]>('/api/v1/organizations');
export const createOrganization = (body: OrganizationInput) =>
  request<OrganizationRow>('/api/v1/organizations', {
    method: 'POST',
    body: JSON.stringify(body),
  });
export const syncOrganizations = () =>
  request<OrganizationSyncResult>('/api/v1/organizations/sync', { method: 'POST' });
export const listOrganizationIdps = (organizationId: string) =>
  request<OrganizationIdpRow[]>(`/api/v1/organizations/${organizationId}/idps`);
export const createOrganizationIdp = (organizationId: string, body: OrganizationIdpInput) =>
  request<OrganizationIdpRow>(`/api/v1/organizations/${organizationId}/idps`, {
    method: 'POST',
    body: JSON.stringify(body),
  });
export const updateOrganizationIdp = (
  organizationId: string,
  idpId: string,
  body: OrganizationIdpInput,
) =>
  request<OrganizationIdpRow>(`/api/v1/organizations/${organizationId}/idps/${idpId}`, {
    method: 'PUT',
    body: JSON.stringify(body),
  });
export const deleteOrganizationIdp = (organizationId: string, idpId: string) =>
  request<void>(`/api/v1/organizations/${organizationId}/idps/${idpId}`, {
    method: 'DELETE',
  });
export const setDefaultOrganizationIdp = (organizationId: string, idpId: string) =>
  request<OrganizationIdpRow>(
    `/api/v1/organizations/${organizationId}/idps/${idpId}/default`,
    { method: 'POST' },
  );

export interface NotifyChannelRow {
  id: string;
  name: string;
  type: string;
  scene: string;
  enabled: number;
  smtp_host?: string;
  smtp_port?: number;
  smtp_username?: string;
  from_address?: string;
  from_name?: string;
  ssl_enabled?: number;
  starttls_enabled?: number;
  daily_limit: number;
  sent_today: number;
  priority: number;
  state: string;
  last_note?: string;
  last_checked_at?: string;
  has_secret: boolean;
  service_ids: string[];
  service_names: string[];
  created_at: string;
  updated_at: string;
}

export interface NotifyChannelInput {
  name: string;
  type: string;
  scene: string;
  enabled: boolean;
  webhookUrl?: string;
  smtpHost?: string;
  smtpPort?: number;
  smtpUsername?: string;
  smtpPassword?: string;
  fromAddress?: string;
  fromName?: string;
  sslEnabled?: boolean;
  starttlsEnabled?: boolean;
  dailyLimit?: number;
  priority?: number;
  serviceIds: string[];
}

export interface NotifyPool {
  service_id: string;
  service_name: string;
  email_count: number;
  total_limit: number;
  remaining_quota: number;
  channels: {
    id: string;
    name: string;
    daily_limit: number;
    sent_today: number;
    remaining_quota: number;
    priority: number;
  }[];
}

export const listNotifyChannels = () => request<NotifyChannelRow[]>('/api/v1/notifications');
export const listNotifyPools = () => request<NotifyPool[]>('/api/v1/notifications/pools');
export const createNotifyChannel = (body: NotifyChannelInput) =>
  request<NotifyChannelRow>('/api/v1/notifications', {
    method: 'POST',
    body: JSON.stringify(body),
  });
export const updateNotifyChannel = (id: string, body: NotifyChannelInput) =>
  request<NotifyChannelRow>(`/api/v1/notifications/${id}`, {
    method: 'PUT',
    body: JSON.stringify(body),
  });
export const deleteNotifyChannel = (id: string) =>
  request<void>(`/api/v1/notifications/${id}`, { method: 'DELETE' });

export type AlertMetric =
  | 'INSTANCE_DOWN'
  | 'SERVICE_DOWN'
  | 'PROBE_FAILURE_RATE'
  | 'P95_LATENCY';

export interface AlertRuleRow {
  id: string;
  name: string;
  service_code?: string | null;
  service_name?: string | null;
  metric: AlertMetric;
  comparator: string;
  threshold: number;
  window_minutes: number;
  severity: string;
  enabled: number;
  silence_until?: string | null;
  silenced?: number;
  description?: string | null;
  created_at: string;
  updated_at: string;
}

export interface AlertRuleInput {
  name: string;
  serviceCode?: string;
  metric: AlertMetric;
  comparator: string;
  threshold: number;
  windowMinutes: number;
  severity: string;
  enabled: boolean;
  description?: string;
}

export interface AlertEventRow {
  id: string;
  rule_id: string;
  rule_name: string;
  service_code: string;
  service_name?: string;
  severity: string;
  status: string;
  summary: string;
  detail?: string;
  metric: AlertMetric;
  metric_value?: number | null;
  comparator: string;
  threshold: number;
  started_at: string;
  last_seen_at: string;
  acked_at?: string | null;
  acked_by?: string | null;
  silenced_until?: string | null;
  resolved_at?: string | null;
}

export interface SloRow {
  id: string;
  service_code: string;
  service_name?: string;
  name: string;
  metric: 'AVAILABILITY' | 'P95_LATENCY';
  target: number;
  threshold_ms?: number | null;
  window_days: number;
  effective_window_days: number;
  enabled: number;
  description?: string | null;
  total_samples: number;
  good_samples: number;
  value?: number | null;
  attainment_percent?: number | null;
  target_percent?: number | null;
  error_budget_remaining_percent?: number | null;
  status: 'HEALTHY' | 'AT_RISK' | 'BREACHED' | 'NO_DATA';
  window_start: string;
  window_end: string;
}

export interface SloInput {
  name: string;
  serviceCode: string;
  metric: 'AVAILABILITY' | 'P95_LATENCY';
  target: number;
  thresholdMs?: number;
  windowDays: number;
  enabled: boolean;
  description?: string;
}

export interface AlertSummary {
  firing: number;
  acked: number;
  critical: number;
  resolved_24h: number;
  rules: number;
  enabled_rules: number;
  slo: {
    total: number;
    healthy: number;
    at_risk: number;
    breached: number;
    no_data: number;
  };
}

export interface AlertEvaluateResult {
  evaluated: number;
  firing: number;
  created: number;
  resolved: number;
  evaluated_at: string;
}

export const listAlertRules = () => request<AlertRuleRow[]>('/api/v1/alerts/rules');
export const createAlertRule = (body: AlertRuleInput) =>
  request<AlertRuleRow>('/api/v1/alerts/rules', { method: 'POST', body: JSON.stringify(body) });
export const updateAlertRule = (id: string, body: AlertRuleInput) =>
  request<AlertRuleRow>(`/api/v1/alerts/rules/${id}`, {
    method: 'PUT',
    body: JSON.stringify(body),
  });
export const deleteAlertRule = (id: string) =>
  request<void>(`/api/v1/alerts/rules/${id}`, { method: 'DELETE' });
export const silenceAlertRule = (id: string, minutes: number) =>
  request<AlertRuleRow>(`/api/v1/alerts/rules/${id}/silence`, {
    method: 'POST',
    body: JSON.stringify({ minutes }),
  });

export const listAlertEvents = (params: {
  status?: string;
  severity?: string;
  service?: string;
  limit?: number;
} = {}) => {
  const query = new URLSearchParams();
  if (params.status) query.set('status', params.status);
  if (params.severity) query.set('severity', params.severity);
  if (params.service) query.set('service', params.service);
  if (params.limit) query.set('limit', String(params.limit));
  const suffix = query.toString();
  return request<AlertEventRow[]>(`/api/v1/alerts/events${suffix ? `?${suffix}` : ''}`);
};

export const ackAlertEvent = (id: string) =>
  request<AlertEventRow>(`/api/v1/alerts/events/${id}/ack`, { method: 'POST' });
export const silenceAlertEvent = (id: string, minutes: number) =>
  request<AlertEventRow>(`/api/v1/alerts/events/${id}/silence`, {
    method: 'POST',
    body: JSON.stringify({ minutes }),
  });
export const evaluateAlerts = () =>
  request<AlertEvaluateResult>('/api/v1/alerts/evaluate', { method: 'POST' });
export const getAlertSummary = () => request<AlertSummary>('/api/v1/alerts/summary');

export const listSlos = () => request<SloRow[]>('/api/v1/slos');
export const createSlo = (body: SloInput) =>
  request<SloRow>('/api/v1/slos', { method: 'POST', body: JSON.stringify(body) });
export const updateSlo = (id: string, body: SloInput) =>
  request<SloRow>(`/api/v1/slos/${id}`, { method: 'PUT', body: JSON.stringify(body) });
export const deleteSlo = (id: string) =>
  request<void>(`/api/v1/slos/${id}`, { method: 'DELETE' });
