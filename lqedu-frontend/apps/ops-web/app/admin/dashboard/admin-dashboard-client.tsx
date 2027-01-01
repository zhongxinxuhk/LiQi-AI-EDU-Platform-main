"use client";

import { useCallback, useEffect, useState } from "react";
import { useTranslations } from "@/lib/static-translations";
import Link from "next/link";
import {
  Activity,
  AlertTriangle,
  BookOpen,
  Building2,
  ClipboardCheck,
  Cpu,
  Database,
  FlaskConical,
  Gauge,
  HardDrive,
  LifeBuoy,
  Megaphone,
  RefreshCw,
  Server,
  Users,
} from "lucide-react";
import { Button } from "@/components/ui/button";

interface AdminDashboardData {
  updatedAt: string;
  opsOverview?: {
    activeTenants: number;
    totalTenants: number;
    pendingReviews: number;
    featuredContents: number;
    openTickets: number;
    publishedAnnouncements: number;
    pendingTodoTotal: number;
  };
  metrics: {
    totalUsers: number;
    totalClasses: number;
    totalExperiments: number;
    totalSubmissions: number;
    runningJobs: number;
    queuedJobs: number;
    registeredServices: number;
  };
  resources: {
    nodeCount: number;
    healthyNodes: number;
    totalGpuKappa: number;
    freeGpuKappa: number;
    gpuUsedPct: number;
    totalFreeCpuCores: number;
    totalFreeMemoryGb: number;
  };
  alerts: Array<{ type: "error" | "warning" | "info"; msg: string; time: string }>;
  operations: Array<{ user: string; action: string; time: string }>;
  services: Array<{ name: string; status: "healthy" | "offline"; latencyMs: number }>;
}

export default function AdminDashboardClient() {
  const t = useTranslations("Admin.dashboard");
  const [data, setData] = useState<AdminDashboardData | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const res = await fetch("/api/dashboard/admin", { cache: "no-store" });
      const json = await res.json();
      if (!res.ok) {
        throw new Error(json?.message || `加载失败（HTTP ${res.status}）`);
      }
      setData(json as AdminDashboardData);
    } catch (e) {
      setError(e instanceof Error ? e.message : "加载平台运营总览失败");
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    const timer = setTimeout(() => {
      void load();
    }, 0);
    return () => clearTimeout(timer);
  }, [load]);

  const updatedLabel = data?.updatedAt
    ? new Date(data.updatedAt).toLocaleString("zh-CN")
    : loading
      ? "正在获取实时数据…"
      : "未获取";

  const metrics = [
    {
      icon: Users,
      label: t("totalUsers"),
      value: data ? data.metrics.totalUsers.toLocaleString() : "--",
      delta: data ? `已登记服务 ${data.metrics.registeredServices}` : "实时聚合",
      tone: "blue" as const,
    },
    {
      icon: BookOpen,
      label: t("totalCourses"),
      value: data ? String(data.metrics.totalClasses) : "--",
      delta: "在册教学班级",
      tone: "green" as const,
    },
    {
      icon: FlaskConical,
      label: t("totalExperiments"),
      value: data ? String(data.metrics.totalExperiments) : "--",
      delta: data ? `提交记录 ${data.metrics.totalSubmissions}` : "实验模板",
      tone: "blue" as const,
    },
    {
      icon: Activity,
      label: "算力作业",
      value: data ? String(data.metrics.runningJobs) : "--",
      delta: data ? `排队 ${data.metrics.queuedJobs}` : "调度器实时",
      tone: data && data.metrics.queuedJobs > 10 ? ("amber" as const) : ("blue" as const),
    },
  ];

  const resources = [
    {
      icon: Server,
      label: "在线算力节点",
      value: data ? `${data.resources.healthyNodes} / ${data.resources.nodeCount}` : "--",
      progress:
        data && data.resources.nodeCount > 0
          ? Math.round((data.resources.healthyNodes / data.resources.nodeCount) * 100)
          : 0,
      tone: "blue" as const,
    },
    {
      icon: Gauge,
      label: "GPU κ 算力当量占用",
      value: data
        ? `${data.resources.gpuUsedPct}% (空闲 ${data.resources.freeGpuKappa.toFixed(2)} / ${data.resources.totalGpuKappa.toFixed(2)} κ)`
        : "--",
      progress: data?.resources.gpuUsedPct ?? 0,
      tone: (data?.resources.gpuUsedPct ?? 0) >= 80 ? ("amber" as const) : ("green" as const),
    },
    {
      icon: Cpu,
      label: "可用 CPU 核心",
      value: data ? `${data.resources.totalFreeCpuCores} 核` : "--",
      progress: Math.min(100, (data?.resources.totalFreeCpuCores ?? 0) * 2),
      tone: "blue" as const,
    },
    {
      icon: HardDrive,
      label: "可用内存池",
      value: data ? `${data.resources.totalFreeMemoryGb} GiB` : "--",
      progress: Math.min(100, data?.resources.totalFreeMemoryGb ?? 0),
      tone: "purple" as const,
    },
  ];

  return (
    <div className="console-page space-y-5">
      <section className="lq-page-head flex flex-wrap items-start justify-between gap-3">
        <div>
          <h1 className="lq-page-title">平台运营总览</h1>
          <p className="lq-page-desc">更新于 {updatedLabel}</p>
        </div>
        <Button variant="outline" size="sm" onClick={() => void load()} disabled={loading} className="gap-1.5">
          <RefreshCw className={`size-3.5 ${loading ? "animate-spin" : ""}`} />
          刷新实时数据
        </Button>
      </section>

      {error && (
        <div className="rounded-xl border border-amber-500/40 bg-amber-500/10 px-4 py-3 text-sm text-amber-700 dark:text-amber-300">
          {error}
        </div>
      )}

      <section className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
        {metrics.map((metric) => (
          <MetricCard key={metric.label} {...metric} />
        ))}
      </section>

      <section className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
        {[
          {
            href: "/admin/tenants",
            icon: Building2,
            label: "机构租户运营",
            value: data?.opsOverview ? `${data.opsOverview.activeTenants} / ${data.opsOverview.totalTenants}` : "--",
            delta: "活跃 / 总机构档案",
            tone: "blue" as const,
          },
          {
            href: "/admin/content-review",
            icon: ClipboardCheck,
            label: "待审课程/实验",
            value: data?.opsOverview ? String(data.opsOverview.pendingReviews) : "--",
            delta: data?.opsOverview ? `精选上架 ${data.opsOverview.featuredContents}` : "内容审核队列",
            tone: (data?.opsOverview?.pendingReviews ?? 0) > 0 ? ("amber" as const) : ("green" as const),
          },
          {
            href: "/admin/tickets",
            icon: LifeBuoy,
            label: "待处理工单",
            value: data?.opsOverview ? String(data.opsOverview.openTickets) : "--",
            delta: "客服与运维流转",
            tone: (data?.opsOverview?.openTickets ?? 0) > 0 ? ("amber" as const) : ("green" as const),
          },
          {
            href: "/admin/announcements",
            icon: Megaphone,
            label: "在线公告通知",
            value: data?.opsOverview ? String(data.opsOverview.publishedAnnouncements) : "--",
            delta: "已触达师生工作台",
            tone: "blue" as const,
          },
        ].map((card) => (
          <Link key={card.href} href={card.href} className="block transition-transform hover:-translate-y-0.5">
            <MetricCard icon={card.icon} label={card.label} value={card.value} delta={card.delta} tone={card.tone} />
          </Link>
        ))}
      </section>

      <section className="grid gap-4 xl:grid-cols-[1.15fr_0.85fr]">
        <div className="console-panel">
          <PanelHeader icon={Database} title="算力态势" desc="节点与资源水位" />
          <div className="mt-4 grid gap-3 sm:grid-cols-2">
            {resources.map((resource) => (
              <div key={resource.label} className="lq-meter p-4">
                <div className="lq-meter-head">
                  <div className="flex items-center gap-2">
                    <span className="console-icon-tile">
                      <resource.icon className="size-4" />
                    </span>
                    <span className="text-sm font-medium">{resource.label}</span>
                  </div>
                  <span className="lq-meter-value text-xs">{resource.value}</span>
                </div>
                <div className="lq-meter-track mt-3">
                  <div
                    className="lq-meter-fill"
                    data-tone={resource.tone === "amber" ? "warn" : undefined}
                    style={{ width: `${Math.max(0, Math.min(100, resource.progress))}%` }}
                  />
                </div>
              </div>
            ))}
          </div>
        </div>

        <div className="console-panel">
          <PanelHeader icon={AlertTriangle} title={t("systemAlerts")} desc="实时状态" />
          <div className="mt-1">
            {(data?.alerts ?? []).length === 0 ? (
              <p className="py-6 text-center text-sm text-muted-foreground">
                {loading ? "正在巡检告警…" : "当前无异常告警"}
              </p>
            ) : (
              data!.alerts.map((alert, idx) => (
                <div key={`${alert.msg}-${idx}`} className="lq-row items-start">
                  <span
                    className="lq-status-dot mt-1.5"
                    style={{
                      background:
                        alert.type === "error"
                          ? "var(--lq-danger-dot)"
                          : alert.type === "warning"
                            ? "var(--lq-warning-dot)"
                            : "var(--lq-info-dot)",
                    }}
                  />
                  <div className="min-w-0 flex-1">
                    <p className="lq-row-title">{alert.msg}</p>
                    <p className="lq-row-meta">{alert.time}</p>
                  </div>
                </div>
              ))
            )}
          </div>
        </div>
      </section>

      <section className="grid gap-4 xl:grid-cols-[0.9fr_1.1fr]">
        <div className="console-panel">
          <PanelHeader icon={Activity} title={t("recentOperations")} desc="审计日志" />
          <div className="mt-1">
            {(data?.operations ?? []).length === 0 ? (
              <p className="py-6 text-center text-sm text-muted-foreground">
                {loading ? "正在加载审计记录…" : "暂无最近操作审计记录"}
              </p>
            ) : (
              data!.operations.map((op, idx) => (
                <div key={`${op.user}-${op.time}-${idx}`} className="lq-row items-start">
                  <div className="flex size-8 shrink-0 items-center justify-center rounded-full bg-surface-hover text-xs font-semibold text-text-secondary">
                    {(op.user || "S").slice(0, 1).toUpperCase()}
                  </div>
                  <div className="min-w-0 flex-1">
                    <p className="text-sm">
                      <span className="font-medium">{op.user}</span> {op.action}
                    </p>
                    <p className="lq-row-meta">{op.time}</p>
                  </div>
                </div>
              ))
            )}
          </div>
        </div>

        <div className="console-panel">
          <PanelHeader icon={Server} title={t("serviceStatus")} desc="探活状态" />
          <table className="lq-table mt-3">
            <thead>
              <tr>
                <th>服务</th>
                <th>状态</th>
                <th className="lq-num">探测耗时</th>
              </tr>
            </thead>
            <tbody>
              {(data?.services ?? []).map((service) => (
                <tr key={service.name}>
                  <td className="font-medium text-text-primary">{service.name}</td>
                  <td>
                    <span className="lq-status" data-tone={service.status === "healthy" ? "ok" : "warn"}>
                      <span className="lq-status-dot" />
                      {service.status === "healthy" ? "正常" : "离线/降级"}
                    </span>
                  </td>
                  <td className="lq-num">{service.latencyMs} ms</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </section>
    </div>
  );
}

function MetricCard({
  icon: Icon,
  label,
  value,
  delta,
  tone,
}: {
  icon: typeof Users;
  label: string;
  value: string;
  delta: string;
  tone: "blue" | "green" | "purple" | "amber";
}) {
  return (
    <div className="lq-kpi">
      <div className="flex items-center justify-between gap-3">
        <span className="text-sm text-text-tertiary">{label}</span>
        <span className="console-icon-tile">
          <Icon className="size-4" />
        </span>
      </div>
      <div className="lq-kpi-row">
        <span className="lq-kpi-value">{value}</span>
        <span className="lq-kpi-delta" data-tone={tone === "amber" ? "warn" : "up"}>
          {delta}
        </span>
      </div>
    </div>
  );
}

function PanelHeader({ icon: Icon, title, desc }: { icon: typeof Activity; title: string; desc: string }) {
  return (
    <div className="flex items-center justify-between gap-3">
      <div className="flex items-center gap-3">
        <span className="console-icon-tile">
          <Icon className="size-4" />
        </span>
        <div>
          <h2 className="lq-section-title">{title}</h2>
          <p className="mt-0.5 text-xs text-muted-foreground">{desc}</p>
        </div>
      </div>
    </div>
  );
}
