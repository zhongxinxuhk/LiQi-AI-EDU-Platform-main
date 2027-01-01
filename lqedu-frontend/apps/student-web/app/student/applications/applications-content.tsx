"use client";

import { useEffect, useMemo, useState } from "react";
import Link from "next/link";
import { FileText, Plus, Calendar, Tag, RefreshCw, Send, X, LifeBuoy } from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { cn } from "@/lib/utils";

type FilterKey = "all" | "pending" | "approved" | "rejected";

interface ApplicationItem {
  id: string;
  title: string;
  status: "pending" | "approved" | "rejected";
  time: string;
  category: string;
  detail: string;
  href?: string;
}

interface LabSubmissionDto {
  id: string;
  templateId: string;
  templateTitle: string;
  courseCode: string;
  status: string;
  jobStatus: string | null;
  score: number | null;
  maxScore: number;
  submittedAt: string | null;
  createdAt: string;
}

interface AuditLogDto {
  id?: string;
  eventType?: string;
  action?: string;
  summary?: string;
  detail?: string;
  createdAt?: string;
}

interface OpsTicketDto {
  id: string;
  ticket_no?: string;
  title?: string;
  description?: string;
  category?: string;
  priority?: string;
  status?: string;
  resolution_note?: string;
  assignee_name?: string;
  created_at?: string;
}

const STATUS_CONFIG: Record<
  "pending" | "approved" | "rejected",
  { label: string; variant: "default" | "secondary" | "destructive" | "outline"; dotClass: string }
> = {
  approved: { label: "已完成/通过", variant: "default", dotClass: "bg-green-500" },
  pending: { label: "处理/评阅中", variant: "secondary", dotClass: "bg-yellow-500" },
  rejected: { label: "异常/驳回", variant: "destructive", dotClass: "bg-red-500" },
};

function formatDate(iso?: string | null): string {
  if (!iso) return "-";
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return iso;
  return date.toLocaleString("zh-CN", {
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
    hour: "2-digit",
    minute: "2-digit",
  });
}

export function ApplicationsContent() {
  const [activeFilter, setActiveFilter] = useState<FilterKey>("all");
  const [items, setItems] = useState<ApplicationItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [showJoinForm, setShowJoinForm] = useState(false);
  const [showTicketForm, setShowTicketForm] = useState(false);
  const [joinCode, setJoinCode] = useState("");
  const [requestMessage, setRequestMessage] = useState("");
  const [ticketTitle, setTicketTitle] = useState("");
  const [ticketCategory, setTicketCategory] = useState("LAB_ENV");
  const [ticketDesc, setTicketDesc] = useState("");
  const [submitting, setSubmitting] = useState(false);
  const [notice, setNotice] = useState<string | null>(null);

  const [refreshTick, setRefreshTick] = useState(0);

  useEffect(() => {
    let active = true;
    (async () => {
      try {
        const [studentRes, auditRes, ticketsRes] = await Promise.all([
          fetch("/api/dashboard/student", { cache: "no-store" }),
          fetch("/api/auth/audit/logs?page=1&pageSize=15", { cache: "no-store" }),
          fetch("/api/ops/tickets/mine", { cache: "no-store" }),
        ]);

        const apps: ApplicationItem[] = [];

        if (ticketsRes.ok) {
          const tickets = (await ticketsRes.json()) as OpsTicketDto[];
          if (Array.isArray(tickets)) {
            for (const tk of tickets) {
              const st = (tk.status || "OPEN").toUpperCase();
              const status: "pending" | "approved" | "rejected" =
                st === "RESOLVED" || st === "CLOSED" ? "approved" : "pending";
              apps.push({
                id: `ticket-${tk.id}`,
                title: `[工单 ${tk.ticket_no || tk.id.slice(0, 8)}] ${tk.title || "平台支持工单"}`,
                status,
                time: formatDate(tk.created_at),
                category: `运营工单 · ${tk.category || "OTHER"}`,
                detail: tk.resolution_note
                  ? `处理结果：${tk.resolution_note}`
                  : `${tk.description || ""}（状态：${st}${tk.assignee_name ? ` · 受理人 ${tk.assignee_name}` : ""}）`,
              });
            }
          }
        }

        if (studentRes.ok) {
          const studentData = (await studentRes.json()) as { submissions?: LabSubmissionDto[] };
          for (const sub of studentData.submissions ?? []) {
            const isFailed =
              sub.jobStatus != null &&
              ["FAILED", "ERROR", "REJECTED"].includes(sub.jobStatus.toUpperCase());
            const status: "pending" | "approved" | "rejected" = isFailed
              ? "rejected"
              : sub.status === "GRADED"
                ? "approved"
                : "pending";
            apps.push({
              id: `lab-${sub.id}`,
              title: `实训工作空间与评测申请 · ${sub.templateTitle}`,
              status,
              time: formatDate(sub.submittedAt || sub.createdAt),
              category: `${sub.courseCode} 实训算力`,
              detail:
                sub.status === "GRADED"
                  ? `已评分：${sub.score ?? 0} / ${sub.maxScore} 分`
                  : `提交状态：${sub.status} · 调度状态：${sub.jobStatus || "RUNNING"}`,
              href: `/student/lab/${sub.templateId}`,
            });
          }
        }

        if (auditRes.ok) {
          const auditData = (await auditRes.json()) as { items?: AuditLogDto[] };
          for (const log of auditData.items ?? []) {
            const evt = (log.eventType || log.action || "").toUpperCase();
            if (!evt.includes("CLASS") && !evt.includes("JOIN") && !evt.includes("INVITE")) {
              continue;
            }
            const status: "pending" | "approved" | "rejected" = evt.includes("REJECT")
              ? "rejected"
              : evt.includes("APPROVE") || evt.includes("ACCEPT")
                ? "approved"
                : "pending";
            apps.push({
              id: `audit-${log.id || `${evt}-${log.createdAt}`}`,
              title: log.summary || `教务班级申请事件（${evt}）`,
              status,
              time: formatDate(log.createdAt),
              category: "教务班级申请",
              detail: log.detail || "已同步至教务服务",
              href: "/student/courses",
            });
          }
        }

        if (active) {
          setItems(apps);
          setError(null);
        }
      } catch (e) {
        if (active) setError(e instanceof Error ? e.message : "加载申请记录失败");
      } finally {
        if (active) setLoading(false);
      }
    })();
    return () => {
      active = false;
    };
  }, [refreshTick]);

  const handleRefresh = () => {
    setLoading(true);
    setError(null);
    setRefreshTick((t) => t + 1);
  };

  const handleJoinSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!joinCode.trim()) return;
    setSubmitting(true);
    setError(null);
    setNotice(null);
    try {
      const res = await fetch("/api/student/classes/join", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          joinCode: joinCode.trim(),
          requestMessage: requestMessage.trim() || undefined,
        }),
      });
      const body = (await res.json().catch(() => ({}))) as { message?: string; status?: string };
      if (!res.ok) {
        throw new Error(body.message || `提交入班申请失败 (${res.status})`);
      }
      setNotice(`已提交入班申请（邀请码 ${joinCode.trim()}），状态：${body.status || "已受理"}`);
      setJoinCode("");
      setRequestMessage("");
      setShowJoinForm(false);
      handleRefresh();
    } catch (err) {
      setError(err instanceof Error ? err.message : "提交申请失败");
    } finally {
      setSubmitting(false);
    }
  };

  const handleTicketSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!ticketTitle.trim()) return;
    setSubmitting(true);
    setError(null);
    setNotice(null);
    try {
      const res = await fetch("/api/ops/tickets", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          title: ticketTitle.trim(),
          category: ticketCategory,
          priority: "MEDIUM",
          description: ticketDesc.trim() || ticketTitle.trim(),
        }),
      });
      const body = (await res.json().catch(() => ({}))) as { message?: string; ticket_no?: string };
      if (!res.ok) {
        throw new Error(body.message || `提交支持工单失败 (${res.status})`);
      }
      setNotice(`支持工单已提交（单号 ${body.ticket_no || "已生成"}），运营团队将尽快跟进处理。`);
      setTicketTitle("");
      setTicketDesc("");
      setShowTicketForm(false);
      handleRefresh();
    } catch (err) {
      setError(err instanceof Error ? err.message : "提交工单失败");
    } finally {
      setSubmitting(false);
    }
  };

  const filters: { key: FilterKey; label: string }[] = [
    { key: "all", label: `全部 (${items.length})` },
    { key: "pending", label: "处理中" },
    { key: "approved", label: "已通过" },
    { key: "rejected", label: "异常/驳回" },
  ];

  const filteredApplications = useMemo(
    () =>
      items.filter((app) => {
        if (activeFilter === "all") return true;
        return app.status === activeFilter;
      }),
    [items, activeFilter]
  );

  return (
    <div className="mx-auto max-w-4xl space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h1 className="flex items-center gap-2 text-2xl font-bold">
          <FileText className="size-6 text-primary" />
          我的申请与实训提交
        </h1>
        <div className="flex items-center gap-2">
          <Button variant="outline" size="sm" onClick={handleRefresh} disabled={loading}>
            <RefreshCw className={cn("size-3.5", loading && "animate-spin")} />
          </Button>
          <Button
            variant="outline"
            size="sm"
            onClick={() => {
              setShowTicketForm((prev) => !prev);
              setShowJoinForm(false);
            }}
          >
            {showTicketForm ? <X className="size-4" /> : <LifeBuoy className="size-4" />}
            {showTicketForm ? "收起工单" : "提交支持工单"}
          </Button>
          <Button
            size="sm"
            onClick={() => {
              setShowJoinForm((prev) => !prev);
              setShowTicketForm(false);
            }}
          >
            {showJoinForm ? <X className="size-4" /> : <Plus className="size-4" />}
            {showJoinForm ? "收起表单" : "申请加入班级"}
          </Button>
        </div>
      </div>

      {notice && (
        <div className="rounded-lg border border-emerald-500/40 bg-emerald-500/10 px-4 py-3 text-sm text-emerald-700 dark:text-emerald-300">
          {notice}
        </div>
      )}

      {error && (
        <div className="rounded-lg border border-destructive/40 bg-destructive/5 px-4 py-3 text-sm text-destructive">
          {error}
        </div>
      )}

      {showTicketForm && (
        <Card>
          <CardHeader className="pb-3">
            <CardTitle className="text-base">向平台运营中心提交支持工单</CardTitle>
          </CardHeader>
          <CardContent>
            <form onSubmit={(e) => void handleTicketSubmit(e)} className="grid gap-3 sm:grid-cols-4">
              <Input
                value={ticketTitle}
                onChange={(e) => setTicketTitle(e.target.value)}
                placeholder="问题标题（如实验容器无法启动）"
                required
              />
              <select
                value={ticketCategory}
                onChange={(e) => setTicketCategory(e.target.value)}
                className="h-9 rounded-md border border-input bg-background px-3 text-sm"
              >
                <option value="LAB_ENV">实验环境</option>
                <option value="ACCOUNT">账号权限</option>
                <option value="COURSE">课程班级</option>
                <option value="QUOTA">算力配额</option>
                <option value="OTHER">其他问题</option>
              </select>
              <Input
                value={ticketDesc}
                onChange={(e) => setTicketDesc(e.target.value)}
                placeholder="详细说明（可选）"
              />
              <Button type="submit" disabled={submitting} className="gap-1.5">
                <Send className="size-3.5" />
                {submitting ? "提交中..." : "提交工单"}
              </Button>
            </form>
          </CardContent>
        </Card>
      )}

      {showJoinForm && (
        <Card>
          <CardHeader className="pb-3">
            <CardTitle className="text-base">发起加入教学班级申请</CardTitle>
          </CardHeader>
          <CardContent>
            <form onSubmit={(e) => void handleJoinSubmit(e)} className="grid gap-3 sm:grid-cols-3">
              <Input
                value={joinCode}
                onChange={(e) => setJoinCode(e.target.value)}
                placeholder="输入教师提供的班级邀请码"
                required
              />
              <Input
                value={requestMessage}
                onChange={(e) => setRequestMessage(e.target.value)}
                placeholder="申请附言（可选，如学号/专业说明）"
              />
              <Button type="submit" disabled={submitting} className="gap-1.5">
                <Send className="size-3.5" />
                {submitting ? "提交中..." : "提交入班申请"}
              </Button>
            </form>
          </CardContent>
        </Card>
      )}

      <div className="flex flex-wrap gap-2">
        {filters.map((f) => (
          <Button
            key={f.key}
            variant={activeFilter === f.key ? "default" : "outline"}
            size="sm"
            onClick={() => setActiveFilter(f.key)}
          >
            {f.label}
          </Button>
        ))}
      </div>

      {loading ? (
        <Card>
          <CardContent className="flex items-center justify-center py-16 text-sm text-muted-foreground">
            <RefreshCw className="mr-2 size-4 animate-spin" />
            正在同步申请与实训提交记录...
          </CardContent>
        </Card>
      ) : filteredApplications.length === 0 ? (
        <Card>
          <CardContent className="flex flex-col items-center justify-center py-16 text-muted-foreground">
            <FileText className="mb-3 size-10 opacity-40" />
            <p className="text-sm">暂无相关申请记录</p>
            <Link href="/student/lab" className="mt-3">
              <Button variant="outline" size="sm">
                前往实验中心启动实训
              </Button>
            </Link>
          </CardContent>
        </Card>
      ) : (
        <div className="space-y-3">
          {filteredApplications.map((app) => {
            const statusConf = STATUS_CONFIG[app.status];
            const cardBody = (
              <Card className="group cursor-pointer transition-shadow hover:shadow-md">
                <CardContent className="flex items-center gap-4 py-4">
                  <div className={cn("h-10 w-1 shrink-0 rounded-full", statusConf.dotClass)} />
                  <div className="min-w-0 flex-1">
                    <div className="flex items-center gap-2">
                      <h3 className="truncate text-sm font-medium">{app.title}</h3>
                      <Badge variant={statusConf.variant} className="shrink-0 text-[11px]">
                        {statusConf.label}
                      </Badge>
                    </div>
                    <p className="mt-1 text-xs text-muted-foreground">{app.detail}</p>
                    <div className="mt-1.5 flex items-center gap-4 text-xs text-muted-foreground">
                      <span className="flex items-center gap-1">
                        <Calendar className="size-3" />
                        {app.time}
                      </span>
                      <span className="flex items-center gap-1">
                        <Tag className="size-3" />
                        {app.category}
                      </span>
                    </div>
                  </div>
                </CardContent>
              </Card>
            );

            return app.href ? (
              <Link key={app.id} href={app.href} className="block">
                {cardBody}
              </Link>
            ) : (
              <div key={app.id}>{cardBody}</div>
            );
          })}
        </div>
      )}
    </div>
  );
}
