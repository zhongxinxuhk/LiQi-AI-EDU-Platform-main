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

// ==================== 数据源物理节点（ACR-3 / ACR-5） ====================

export interface DatasourceNodeRow {
  id: string;
  datasource_id: string;
  role: 'PRIMARY' | 'STANDBY';
  host: string;
  port: number;
  database_name: string;
  username: string;
  has_password?: number;
  extra_params?: string;
  weight: number;
  enabled: number;
  state: string;
  lag_seconds?: number | null;
  last_seen_at?: string | null;
  created_at: string;
  updated_at: string;
}

export interface DatasourceNodeInput {
  role: 'PRIMARY' | 'STANDBY';
  host: string;
  port: number;
  databaseName: string;
  username: string;
  password?: string;
  weight?: number;
  enabled?: boolean;
  extraParams?: string;
}

export const listDatasourceNodes = (datasourceId: string) =>
  request<DatasourceNodeRow[]>(`/api/v1/datasources/${datasourceId}/nodes`);
export const createDatasourceNode = (datasourceId: string, body: DatasourceNodeInput) =>
  request<DatasourceNodeRow>(`/api/v1/datasources/${datasourceId}/nodes`, {
    method: 'POST',
    body: JSON.stringify(body),
  });
export const updateDatasourceNode = (
  datasourceId: string,
  nodeId: string,
  body: Partial<DatasourceNodeInput>,
) =>
  request<DatasourceNodeRow>(`/api/v1/datasources/${datasourceId}/nodes/${nodeId}`, {
    method: 'PUT',
    body: JSON.stringify(body),
  });
export const enableDatasourceNode = (datasourceId: string, nodeId: string) =>
  request<DatasourceNodeRow>(`/api/v1/datasources/${datasourceId}/nodes/${nodeId}/enable`, {
    method: 'POST',
  });
export const disableDatasourceNode = (datasourceId: string, nodeId: string) =>
  request<DatasourceNodeRow>(`/api/v1/datasources/${datasourceId}/nodes/${nodeId}/disable`, {
    method: 'POST',
  });
export const deleteDatasourceNode = (datasourceId: string, nodeId: string) =>
  request<void>(`/api/v1/datasources/${datasourceId}/nodes/${nodeId}`, { method: 'DELETE' });

// ==================== 主备复制与延迟（ACR-7 / UI-06） ====================

export interface ReplicationRow {
  id: string;
  datasource_id: string;
  mode: string;
  config_json: string;
  script_text?: string;
  state: 'UNKNOWN' | 'HEALTHY' | 'LAGGING' | 'BROKEN' | string;
  lag_seconds?: number | null;
  checked_at?: string | null;
  updated_at: string;
}

export interface ReplicationDetail {
  datasource: DatasourceRow;
  replication: ReplicationRow | null;
  nodes: DatasourceNodeRow[];
}

export const getDatasourceReplication = (datasourceId: string) =>
  request<ReplicationDetail>(`/api/v1/datasources/${datasourceId}/replication`);
export const generateReplicationScript = (
  datasourceId: string,
  body?: {
    mode?: string;
    replicationUser?: string;
    slotName?: string;
    primaryHost?: string;
    primaryPort?: number;
    standbyHost?: string;
    standbyPort?: number;
  },
) =>
  request<ReplicationRow>(`/api/v1/datasources/${datasourceId}/replication/script`, {
    method: 'POST',
    body: JSON.stringify(body ?? {}),
  });
export const reportReplicationLag = (
  datasourceId: string,
  body: { lagSeconds?: number; broken?: boolean; nodeId?: string },
) =>
  request<ReplicationRow>(`/api/v1/datasources/${datasourceId}/replication/lag`, {
    method: 'POST',
    body: JSON.stringify(body),
  });

// ==================== 数据源变更工单（ACR-8 / UI-07） ====================

export interface DatasourceChangeRow {
  id: string;
  datasource_id: string;
  datasource_name?: string;
  datasource_engine?: string;
  kind: 'SWITCH_ENGINE' | 'ADD_STANDBY' | 'PROMOTE' | 'MIGRATE' | 'PARAM' | string;
  from_snapshot?: string;
  to_snapshot?: string;
  plan_json?: string;
  state: 'PENDING' | 'APPROVED' | 'REJECTED' | 'RUNNING' | 'DONE' | 'FAILED' | 'ROLLED_BACK' | string;
  requested_by: string;
  approved_by?: string | null;
  reason: string;
  cooldown_until?: string | null;
  created_at: string;
  approved_at?: string | null;
  executed_at?: string | null;
  finished_at?: string | null;
}

export const listDatasourceChanges = (datasourceId?: string) =>
  request<DatasourceChangeRow[]>(
    `/api/v1/datasource-changes${datasourceId ? `?datasourceId=${encodeURIComponent(datasourceId)}` : ''}`,
  );
export const createDatasourceChange = (body: {
  datasourceId: string;
  kind: string;
  reason: string;
  targetSpec?: Record<string, unknown>;
  plan?: Record<string, unknown>;
}) =>
  request<DatasourceChangeRow>('/api/v1/datasource-changes', {
    method: 'POST',
    body: JSON.stringify(body),
  });
export const approveDatasourceChange = (id: string, note?: string) =>
  request<DatasourceChangeRow>(`/api/v1/datasource-changes/${id}/approve`, {
    method: 'POST',
    body: JSON.stringify({ note }),
  });
export const rejectDatasourceChange = (id: string, note?: string) =>
  request<DatasourceChangeRow>(`/api/v1/datasource-changes/${id}/reject`, {
    method: 'POST',
    body: JSON.stringify({ note }),
  });
export const executeDatasourceChange = (id: string, force = false) =>
  request<DatasourceChangeRow>(`/api/v1/datasource-changes/${id}/execute`, {
    method: 'POST',
    body: JSON.stringify({ force }),
  });
export const rollbackDatasourceChange = (id: string) =>
  request<DatasourceChangeRow>(`/api/v1/datasource-changes/${id}/rollback`, { method: 'POST' });

// ==================== 自动迁移任务（ACR-9 / ACR-10 / UI-08） ====================

export interface TaskCheckpointRow {
  task_id: string;
  seq: number;
  cursor_json: string;
  created_at: string;
}

export interface MigrationTaskRow extends TaskRow {
  checkpoint_count?: number;
  latest_checkpoint?: TaskCheckpointRow | null;
}

export const listMigrations = () => request<MigrationTaskRow[]>('/api/v1/migrations');
export const listMigrationCheckpoints = (taskId: string) =>
  request<TaskCheckpointRow[]>(`/api/v1/migrations/${taskId}/checkpoints`);
export const createMigration = (body: {
  sourceDatasourceId: string;
  targetDatasourceId: string;
  serviceCode?: string;
  schemaName?: string;
  tables?: string[];
  batchSize?: number;
  simulateChecksumMismatch?: boolean;
}) =>
  request<MigrationTaskRow>('/api/v1/migrations', {
    method: 'POST',
    body: JSON.stringify(body),
  });

// ==================== LogSink 与 ClickHouse Spill（ACR-11） ====================

export interface LogSinkStatus {
  mode: 'LOCAL' | 'CLICKHOUSE';
  clickhouseConfigured: boolean;
  clickhouseDatasource?: {
    id: string;
    name: string;
    host: string;
    port: number;
    database_name: string;
  } | null;
  localEventCount: number;
  spillFileCount: number;
  spillEventCount: number;
  spillDir: string;
}

export interface LogEventRow {
  id: string;
  ts: string;
  level: string;
  service: string;
  instance?: string;
  trace_id?: string;
  action?: string;
  message: string;
}

export const getLogSinkStatus = () => request<LogSinkStatus>('/api/v1/logsink/status');
export const listLogSinkEvents = (limit = 50) =>
  request<LogEventRow[]>(`/api/v1/logsink/events?limit=${limit}`);
export const ingestLogSinkEvent = (body: {
  level?: string;
  service?: string;
  action?: string;
  message: string;
}) =>
  request<{ sink: string; id: string; spilled: boolean; spillFile?: string; reason?: string }>(
    '/api/v1/logsink/ingest',
    { method: 'POST', body: JSON.stringify(body) },
  );
export const replayLogSinkSpill = (fallbackToLocal = false) =>
  request<{ replayedEvents: number; filesCleared: number; target: string; errors: string[] }>(
    `/api/v1/logsink/replay?fallbackToLocal=${fallbackToLocal}`,
    { method: 'POST' },
  );

// ==================== 对象存储实验模板与预签名（ACR-13） ====================

export interface StorageObjectRow {
  key: string;
  size: number;
  lastModified?: string | null;
  etag?: string | null;
}

export interface StorageObjectListResponse {
  infraId: string;
  bucket: string;
  region: string;
  prefix: string;
  objects: StorageObjectRow[];
}

export const listStorageObjects = (infraId: string, prefix = 'templates/') =>
  request<StorageObjectListResponse>(
    `/api/v1/storage/${infraId}/objects?prefix=${encodeURIComponent(prefix)}`,
  );

export async function uploadStorageObject(
  infraId: string,
  file: File,
  params: { labId?: string; version?: string; prefix?: string } = {},
) {
  const formData = new FormData();
  formData.append('file', file);
  if (params.labId) formData.append('labId', params.labId);
  if (params.version) formData.append('version', params.version);
  if (params.prefix) formData.append('prefix', params.prefix);
  const res = await fetch(`/api/v1/storage/${infraId}/objects/upload`, {
    method: 'POST',
    headers: { Accept: 'application/json', ...authHeaders() },
    body: formData,
  });
  const data = await res.json().catch(() => ({}));
  if (!res.ok) {
    throw new ApiRequestError(
      (data as { message?: string }).message || `上传失败（${res.status}）`,
      res.status,
    );
  }
  return data as { bucket: string; key: string; size: number };
}

export const presignStorageObject = (infraId: string, key: string, expiryMinutes = 15) =>
  request<{ bucket: string; key: string; expiryMinutes: number; url: string }>(
    `/api/v1/storage/${infraId}/objects/presign`,
    { method: 'POST', body: JSON.stringify({ key, expiryMinutes }) },
  );

export const deleteStorageObject = (infraId: string, key: string) =>
  request<void>(`/api/v1/storage/${infraId}/objects?key=${encodeURIComponent(key)}`, {
    method: 'DELETE',
  });

// ==================== 任务队列配置（UI-15） ====================

export interface TaskQueueRow {
  code: string;
  concurrency: number;
  enabled: number;
  paused: number;
  updated_at: string;
  queued_count: number;
  running_count: number;
  paused_count: number;
  blocked_count: number;
}

export const listTaskQueues = () => request<TaskQueueRow[]>('/api/v1/task-queues');
export const updateTaskQueue = (
  code: string,
  body: { concurrency?: number; enabled?: boolean; paused?: boolean },
) =>
  request<TaskQueueRow>(`/api/v1/task-queues/${code}`, {
    method: 'PUT',
    body: JSON.stringify(body),
  });

// ==================== 算力池与加速卡型号 κ 标定（UI-11 / UI-12） ====================

export interface ComputePoolRow {
  id: string;
  code: string;
  name: string;
  pool_type: 'TEACHING' | 'RESEARCH' | 'SHARED';
  infra_id?: string | null;
  infra_name?: string | null;
  infra_kind?: string | null;
  reserved_ratio: number;
  borrow_threshold: number;
  max_borrow_minutes: number;
  preempt_enabled: number;
  enabled: number;
  description?: string | null;
  updated_at: string;
}

export interface ComputePoolInput {
  code: string;
  name: string;
  poolType: 'TEACHING' | 'RESEARCH' | 'SHARED';
  infraId?: string;
  reservedRatio?: number;
  borrowThreshold?: number;
  maxBorrowMinutes?: number;
  preemptEnabled?: boolean;
  enabled?: boolean;
  description?: string;
}

export interface GpuModelRow {
  id: string;
  model_code: string;
  name: string;
  vendor: string;
  fp16_tflops: number;
  vram_gb: number;
  bandwidth_gbps: number;
  alpha: number;
  beta: number;
  gamma: number;
  is_baseline: number;
  kappa: number;
  enabled: number;
  updated_at: string;
}

export interface GpuModelInput {
  modelCode: string;
  name: string;
  vendor?: string;
  fp16Tflops: number;
  vramGb: number;
  bandwidthGbps: number;
  alpha?: number;
  beta?: number;
  gamma?: number;
  isBaseline?: boolean;
  enabled?: boolean;
}

export const listComputePools = () => request<ComputePoolRow[]>('/api/v1/compute/pools');
export const createComputePool = (body: ComputePoolInput) =>
  request<ComputePoolRow>('/api/v1/compute/pools', { method: 'POST', body: JSON.stringify(body) });
export const updateComputePool = (id: string, body: Partial<ComputePoolInput>) =>
  request<ComputePoolRow>(`/api/v1/compute/pools/${id}`, {
    method: 'PUT',
    body: JSON.stringify(body),
  });
export const deleteComputePool = (id: string) =>
  request<void>(`/api/v1/compute/pools/${id}`, { method: 'DELETE' });

export const listGpuModels = () => request<GpuModelRow[]>('/api/v1/compute/gpu-models');
export const createGpuModel = (body: GpuModelInput) =>
  request<GpuModelRow>('/api/v1/compute/gpu-models', {
    method: 'POST',
    body: JSON.stringify(body),
  });
export const updateGpuModel = (id: string, body: Partial<GpuModelInput>) =>
  request<GpuModelRow>(`/api/v1/compute/gpu-models/${id}`, {
    method: 'PUT',
    body: JSON.stringify(body),
  });
export const deleteGpuModel = (id: string) =>
  request<void>(`/api/v1/compute/gpu-models/${id}`, { method: 'DELETE' });
export const recalibrateGpuModels = () =>
  request<GpuModelRow[]>('/api/v1/compute/gpu-models/recalibrate', { method: 'POST' });

// ==================== 系统底座运维：账号/密钥/备份（UI-18） ====================

export interface SystemAdminRow {
  id: string;
  username: string;
  enabled: number;
  locked_until?: string | null;
  failed_count: number;
  roles: string[];
  created_at: string;
  updated_at: string;
}

export interface SecretStatusResponse {
  algorithm: string;
  keyVersion: number;
  lastRotatedAt?: string | null;
  protectedCount: number;
  breakdown: Record<string, number>;
}

export interface BackupRecordRow {
  id: string;
  file_name: string;
  file_path: string;
  size_bytes: number;
  sha256?: string | null;
  integrity_check: string;
  state: string;
  note?: string | null;
  created_by: string;
  created_at: string;
}

export const listSystemAdmins = () => request<SystemAdminRow[]>('/api/v1/system/admins');
export const createSystemAdmin = (body: {
  username: string;
  password: string;
  roles: string[];
  enabled?: boolean;
}) =>
  request<SystemAdminRow>('/api/v1/system/admins', { method: 'POST', body: JSON.stringify(body) });
export const updateSystemAdmin = (id: string, body: { roles?: string[]; enabled?: boolean }) =>
  request<SystemAdminRow>(`/api/v1/system/admins/${id}`, {
    method: 'PUT',
    body: JSON.stringify(body),
  });
export const resetSystemAdminPassword = (id: string, newPassword: string) =>
  request<{ ok: boolean }>(`/api/v1/system/admins/${id}/reset-password`, {
    method: 'POST',
    body: JSON.stringify({ newPassword }),
  });
export const unlockSystemAdmin = (id: string) =>
  request<SystemAdminRow>(`/api/v1/system/admins/${id}/unlock`, { method: 'POST' });

export const getSecretStatus = () => request<SecretStatusResponse>('/api/v1/system/secrets/status');
export const rotateSecretKey = () =>
  request<{ previousVersion: number; currentVersion: number; reencryptedCount: number }>(
    '/api/v1/system/secrets/rotate',
    { method: 'POST' },
  );

export const listBackups = () => request<BackupRecordRow[]>('/api/v1/system/backups');
export const createBackup = (note?: string) =>
  request<BackupRecordRow>('/api/v1/system/backups', {
    method: 'POST',
    body: JSON.stringify({ note }),
  });
export const checkBackupIntegrity = () =>
  request<{ ok: boolean; result: string; checkedAt: string }>(
    '/api/v1/system/backups/integrity-check',
    { method: 'POST' },
  );
