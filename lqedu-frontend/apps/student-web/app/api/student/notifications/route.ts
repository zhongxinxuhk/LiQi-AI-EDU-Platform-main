import { NextResponse } from "next/server";
import { backendAdminFetch } from "@/lib/backend-api";
import { getSession } from "@/lib/session";

async function safeJson<T>(path: string, fallback: T): Promise<{ ok: boolean; data: T }> {
  try {
    const res = await backendAdminFetch(path, { signal: AbortSignal.timeout(2500) });
    if (!res.ok) return { ok: false, data: fallback };
    return { ok: true, data: (await res.json()) as T };
  } catch {
    return { ok: false, data: fallback };
  }
}

export interface StudentNotificationDetailRow {
  label: string;
  value: string;
}

export interface StudentNotificationItem {
  id: string;
  category: "course" | "security" | "exception" | "service";
  categoryLabel: string;
  title: string;
  summary: string;
  sender: string;
  createdAt: string;
  actionLabel?: string;
  actionHref?: string;
  details: StudentNotificationDetailRow[];
}

interface LabTemplateDto {
  id: string;
  code: string;
  title: string;
  courseCode: string;
  ttlMinutes: number;
}

interface LabSubmissionDto {
  id: string;
  templateId: string;
  jobId: string | null;
  jobStatus: string | null;
  workspaceUrl: string | null;
  status: string;
  score: number | null;
  maxScore: number;
  feedback: string | null;
  submittedAt: string | null;
  evaluatedAt: string | null;
  createdAt: string;
}

interface AuditLogItem {
  id?: string;
  eventType?: string;
  action?: string;
  actorDisplayName?: string;
  actorUsername?: string;
  ipAddress?: string;
  clientIp?: string;
  summary?: string;
  detail?: string;
  createdAt?: string;
}

interface AuditPageResponse {
  items?: AuditLogItem[];
}

interface OpsAnnouncementDto {
  id: string;
  title: string;
  content: string;
  category?: string;
  priority?: string;
  pinned?: boolean;
  publish_at?: string;
  created_by?: string;
}

export async function GET() {
  const session = await getSession();
  if (!session) {
    return NextResponse.json({ message: "未登录。" }, { status: 401 });
  }

  const [templatesRes, submissionsRes, auditRes, opsAnnRes] = await Promise.all([
    safeJson<LabTemplateDto[]>("/api/labs/templates?enabledOnly=true", []),
    safeJson<LabSubmissionDto[]>(
      `/api/labs/submissions?userId=${encodeURIComponent(session.userId)}&limit=30`,
      []
    ),
    safeJson<AuditPageResponse>(
      `/api/admin/audit/logs?actorUserId=${encodeURIComponent(session.userId)}&page=1&pageSize=20`,
      { items: [] }
    ),
    safeJson<OpsAnnouncementDto[]>("/api/ops/public/announcements", []),
  ]);

  const templates = Array.isArray(templatesRes.data) ? templatesRes.data : [];
  const submissions = Array.isArray(submissionsRes.data) ? submissionsRes.data : [];
  const auditLogs = auditRes.data.items ?? [];
  const opsAnnouncements = Array.isArray(opsAnnRes.data) ? opsAnnRes.data : [];
  const templateMap = new Map(templates.map((t) => [t.id, t]));

  const items: StudentNotificationItem[] = [];

  for (const sub of submissions) {
    const tpl = templateMap.get(sub.templateId);
    const titleBase = tpl?.title || `实训 ${sub.templateId.slice(0, 8)}`;
    const courseCode = tpl?.courseCode || "AI-LAB";

    if (sub.status === "GRADED") {
      items.push({
        id: `lab-graded-${sub.id}`,
        category: "course",
        categoryLabel: "课程与评测",
        title: `实训「${titleBase}」已出分：${sub.score ?? 0} / ${sub.maxScore} 分`,
        summary: sub.feedback || "教师或自动评测已完成本次实训评分，请点击查看详细反馈。",
        sender: `${courseCode} 课程评测组`,
        createdAt: sub.evaluatedAt || sub.submittedAt || sub.createdAt,
        actionLabel: "查看实训详情",
        actionHref: `/student/lab/${sub.templateId}`,
        details: [
          { label: "实训名称", value: titleBase },
          { label: "所属课程", value: courseCode },
          { label: "最终成绩", value: `${sub.score ?? 0} / ${sub.maxScore} 分` },
          { label: "评测反馈", value: sub.feedback || "已完成评分" },
          { label: "提交记录 ID", value: sub.id },
        ],
      });
    } else if (sub.jobStatus && ["FAILED", "ERROR", "TIMEOUT", "OOM_KILLED"].includes(sub.jobStatus.toUpperCase())) {
      items.push({
        id: `lab-err-${sub.id}`,
        category: "exception",
        categoryLabel: "环境异常",
        title: `实训环境「${titleBase}」运行异常（${sub.jobStatus}）`,
        summary: "容器或算力作业未能正常就绪，建议重新启动实验工作空间或联系课程教师。",
        sender: "实训调度与节点监控",
        createdAt: sub.submittedAt || sub.createdAt,
        actionLabel: "重新进入实验",
        actionHref: `/student/lab/${sub.templateId}`,
        details: [
          { label: "实训名称", value: titleBase },
          { label: "作业 ID", value: sub.jobId || "-" },
          { label: "调度状态", value: sub.jobStatus },
          { label: "提交状态", value: sub.status },
        ],
      });
    } else {
      items.push({
        id: `lab-status-${sub.id}`,
        category: "course",
        categoryLabel: "课程与评测",
        title:
          sub.status === "SUBMITTED"
            ? `已提交实训「${titleBase}」，等待评阅`
            : `实训工作空间「${titleBase}」进行中`,
        summary:
          sub.status === "SUBMITTED"
            ? "作品已记录提交时间，自动评测或任课教师将在评阅后通知成绩。"
            : "您的在线实验环境已初始化，可直接进入工作空间继续编写与提交。",
        sender: `${courseCode} 实训中心`,
        createdAt: sub.submittedAt || sub.createdAt,
        actionLabel: sub.status === "IN_PROGRESS" ? "进入工作空间" : "查看提交记录",
        actionHref: sub.status === "IN_PROGRESS" ? `/student/lab/${sub.templateId}/workspace` : `/student/lab/${sub.templateId}`,
        details: [
          { label: "实训名称", value: titleBase },
          { label: "所属课程", value: courseCode },
          { label: "当前状态", value: sub.status },
          { label: "工作空间状态", value: sub.jobStatus || "已创建" },
        ],
      });
    }
  }

  for (const log of auditLogs) {
    const evt = log.eventType || log.action || "SECURITY_EVENT";
    const id = `audit-${log.id || `${evt}-${log.createdAt || "0"}`}`;
    items.push({
      id,
      category: "security",
      categoryLabel: "账号与安全",
      title: log.summary || `账号安全审计事件：${evt}`,
      summary: log.detail || "系统审计服务已记录您的账号操作轨迹，如非本人操作请及时修改密码。",
      sender: "IAM 身份与审计中心",
      createdAt: log.createdAt || new Date().toISOString(),
      actionLabel: "前往账号安全设置",
      actionHref: "/student/settings",
      details: [
        { label: "事件类型", value: evt },
        { label: "操作账号", value: log.actorDisplayName || log.actorUsername || session.userId },
        { label: "来源 IP", value: log.ipAddress || log.clientIp || "内部网络" },
        { label: "事件详情", value: log.detail || log.summary || "-" },
      ],
    });
  }

  for (const ann of opsAnnouncements) {
    items.push({
      id: `ops-ann-${ann.id}`,
      category: "service",
      categoryLabel: "平台通知",
      title: `${ann.pinned ? "[置顶] " : ""}${ann.title}`,
      summary: ann.content,
      sender: ann.created_by ? `平台运营 (${ann.created_by})` : "平台运营中心",
      createdAt: ann.publish_at || new Date().toISOString(),
      details: [
        { label: "公告分类", value: ann.category || "SYSTEM" },
        { label: "优先级", value: ann.priority || "NORMAL" },
        { label: "发布方", value: ann.created_by || "平台运营中心" },
        { label: "公告内容", value: ann.content },
      ],
    });
  }

  items.sort((a, b) => new Date(b.createdAt).getTime() - new Date(a.createdAt).getTime());

  return NextResponse.json({
    updatedAt: new Date().toISOString(),
    userId: session.userId,
    sources: {
      lab: templatesRes.ok && submissionsRes.ok,
      audit: auditRes.ok,
      ops: opsAnnRes.ok,
    },
    items,
  });
}
