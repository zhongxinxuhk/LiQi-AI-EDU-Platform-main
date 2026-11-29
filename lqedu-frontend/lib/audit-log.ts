export type AuditEventType = "LOGIN" | "OPERATION";

export type AuditLogItem = {
  id: string;
  eventType: AuditEventType;
  actorUserId: string | null;
  actorRole: string | null;
  actorName: string;
  action: string;
  target: string | null;
  method: string | null;
  path: string | null;
  statusCode: number | null;
  success: boolean;
  ipAddress: string | null;
  userAgent: string | null;
  detail: string | null;
  createdAt: string;
};

export type AuditLogPage = {
  items: AuditLogItem[];
  total: number;
  page: number;
  pageSize: number;
};
