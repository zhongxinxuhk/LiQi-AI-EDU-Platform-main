"use client";

import { useCallback, useEffect, useState } from "react";
import { useTranslations } from "@/lib/static-translations";
import {
  Activity,
  AlertTriangle,
  BookOpen,
  ClipboardList,
  FlaskConical,
  Gauge,
  Info,
  RefreshCw,
  Server,
  Users,
} from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";

/**
 * 管理端数据看板（真实数据）。
 *
 * <p>对应方案文档 §4.1 A 类「管理·数据看板」：接线后端新增聚合接口
 * {@code GET /api/admin/dashboard/summary}，一次取回计数指标、中间件健康、
 * 最近审计事件与「未接入能力」清单。
 *
 * <p>与原写死版本的差异（接线即纠错）：原 mock 的 {@code METRICS.delta}
 * （+12.4%）与 {@code Sparkline.bars} 是<b>编造的趋势数据</b>，
 * 后端无历史时序可算，已整体移除；{@code RESOURCES}（CPU/内存/GPU/存储）
 * 与 {@code ALERTS}（告警中心）后端均无数据源，改为由后端
 * {@code notIntegrated} 字段驱动渲染「未接入」，不再以假数字填充。
 */
type MiddlewareComponent = {
  name: string;
  status: string;
  latencyMs: number;
};

type MiddlewareSummary = {
  status: string;
  checkedAt: string | null;
  total: number;
  up: number;
  down: number;
  components: MiddlewareComponent[];
};

type RecentAuditEvent = {
  action: string;
  actor: string | null;
  target: string | null;
  success: boolean;
  at: string | null;
};

type AdminSummary = {
  userCount: number;
  courseCount: number;
  experimentTemplateCount: number;
  assignmentCount: number;
  auditEventsLast24h: number;
  generatedAt: string | null;
  middleware: MiddlewareSummary | null;
  recentAuditEvents: RecentAuditEvent[];
  notIntegrated: string[];
};

const UP = "UP";

function formatNumber(value: number) {
  return value.toLocaleString("zh-CN");
}

function formatTime(value: string | null) {
  return value ? new Date(value).toLocaleString("zh-CN") : "—";
}

export function AdminDashboardContent() {
  const t = useTranslations("Admin.dashboard");

  const [summary, setSummary] = useState<AdminSummary | null>(null);
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [error, setError] = useState("");

  const load = useCallback(async (silent = false) => {
    if (silent) {
      setRefreshing(true);
    } else {
      setLoading(true);
    }
    setError("");
    try {
      const response = await fetch("/api/admin/dashboard/summary", {
        cache: "no-store",
        credentials: "include",
      });
      const body: AdminSummary | { message?: string } = await response.json();
      if (!response.ok) {
        throw new Error((body as { message?: string }).message ?? "获取看板数据失败。");
      }
      const data = body as AdminSummary;
      setSummary({
        userCount: data.userCount ?? 0,
        courseCount: data.courseCount ?? 0,
        experimentTemplateCount: data.experimentTemplateCount ?? 0,
        assignmentCount: data.assignmentCount ?? 0,
        auditEventsLast24h: data.auditEventsLast24h ?? 0,
        generatedAt: data.generatedAt ?? null,
        middleware: data.middleware ?? null,
        recentAuditEvents: Array.isArray(data.recentAuditEvents) ? data.recentAuditEvents : [],
        notIntegrated: Array.isArray(data.notIntegrated) ? data.notIntegrated : [],
      });
    } catch (err) {
      setError(err instanceof Error ? err.message : "获取看板数据失败。");
    } finally {
      setLoading(false);
      setRefreshing(false);
    }
  }, []);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      void load();
    }, 0);
    return () => window.clearTimeout(timer);
  }, [load]);

  const metrics = [
    { icon: Users, label: t("totalUsers"), value: summary ? formatNumber(summary.userCount) : "—", tone: "text-sky-600" },
    { icon: BookOpen, label: t("totalCourses"), value: summary ? formatNumber(summary.courseCount) : "—", tone: "text-emerald-600" },
    { icon: FlaskConical, label: t("totalExperimentTemplates"), value: summary ? formatNumber(summary.experimentTemplateCount) : "—", tone: "text-violet-600" },
    { icon: ClipboardList, label: "作业总数", value: summary ? formatNumber(summary.assignmentCount) : "—", tone: "text-amber-600" },
    { icon: Activity, label: t("auditEventsLast24h"), value: summary ? formatNumber(summary.auditEventsLast24h) : "—", tone: "text-rose-600" },
  ];

  const components = summary?.middleware?.components ?? [];
  const downComponents = components.filter((component) => component.status !== UP);
  const middleware = summary?.middleware ?? null;

  const heroStats: [string, string][] = [
    [t("middleware"), middleware ? `${middleware.up}/${middleware.total}` : "—"],
    [t("auditEventsLast24h"), summary ? formatNumber(summary.auditEventsLast24h) : "—"],
    [t("checkedAt"), middleware?.checkedAt ? new Date(middleware.checkedAt).toLocaleTimeString("zh-CN") : "—"],
  ];

  return (
    <div className="console-page space-y-5">
      <section className="console-hero console-hero-grid">
        <div className="flex flex-col gap-4 lg:flex-row lg:items-center lg:justify-between">
          <div className="max-w-3xl">
            <Badge variant="secondary" className="mb-3">Platform Command Center</Badge>
            <h1 className="text-2xl font-semibold tracking-tight text-foreground">平台运营控制台</h1>
            <p className="mt-2 max-w-2xl text-sm leading-6 text-muted-foreground">
              汇总用户、课程、实验模板、作业与安全审计的真实计数，并复用中间件健康探测结果。
              无数据源的指标一律显式标注「未接入」，不以假数据填充。
            </p>
          </div>
          <div className="flex flex-col items-stretch gap-2">
            <Button
              variant="outline"
              size="sm"
              className="gap-2"
              onClick={() => void load(true)}
              disabled={refreshing || loading}
            >
              <RefreshCw className={`size-4${refreshing ? " animate-spin" : ""}`} /> 刷新
            </Button>
            <div className="grid min-w-[280px] grid-cols-3 gap-2">
              {heroStats.map(([label, value]) => (
                <div
                  key={label}
                  className="rounded-xl border border-border/70 bg-background/50 px-3 py-2 text-center"
                >
                  <p className="truncate text-sm font-semibold">{value}</p>
                  <p className="truncate text-[11px] text-muted-foreground">{label}</p>
                </div>
              ))}
            </div>
          </div>
        </div>
      </section>

      {error && (
        <p className="rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-700">
          {error}
        </p>
      )}

      {loading && !summary ? (
        <p className="py-16 text-center text-sm text-muted-foreground">加载中...</p>
      ) : (
        <>
          <section className="grid gap-4 sm:grid-cols-2 xl:grid-cols-5">
            {metrics.map((metric) => {
              const Icon = metric.icon;
              return (
                <div key={metric.label} className="console-metric">
                  <span className={`console-icon-tile ${metric.tone}`}>
                    <Icon className="size-5" />
                  </span>
                  <p className="mt-4 text-2xl font-semibold tracking-tight">{metric.value}</p>
                  <p className="mt-1 text-xs text-muted-foreground">{metric.label}</p>
                </div>
              );
            })}
          </section>

          <section className="grid gap-4 xl:grid-cols-[1.15fr_0.85fr]">
            <div className="console-panel">
              <PanelHeader
                icon={Server}
                title={t("serviceStatus")}
                desc={middleware?.checkedAt ? `${t("checkedAt")} ${formatTime(middleware.checkedAt)}` : t("allServices")}
              />
              <div className="mt-4 space-y-2">
                {components.length === 0 ? (
                  <p className="py-8 text-center text-sm text-muted-foreground">暂无中间件健康数据。</p>
                ) : (
                  components.map((component) => {
                    const up = component.status === UP;
                    return (
                      <div
                        key={component.name}
                        className="console-status-row flex items-center gap-3 p-3"
                      >
                        <span className={`size-2.5 shrink-0 rounded-full ${up ? "bg-emerald-500" : "bg-red-500"}`} />
                        <div className="min-w-0 flex-1">
                          <p className="truncate text-sm font-medium">{component.name}</p>
                        </div>
                        <Badge variant={up ? "default" : "destructive"} className="text-[10px]">
                          {up ? "UP" : "DOWN"}
                        </Badge>
                        <span className="text-xs text-muted-foreground">{component.latencyMs}ms</span>
                      </div>
                    );
                  })
                )}
              </div>
            </div>

            <div className="console-panel">
              <PanelHeader
                icon={AlertTriangle}
                title={t("systemAlerts")}
                desc={`${t("last24h")} · 源自中间件健康探测`}
              />
              <div className="mt-4 space-y-3">
                {downComponents.length === 0 ? (
                  <p className="py-8 text-center text-sm text-muted-foreground">{t("noAlerts")}</p>
                ) : (
                  downComponents.map((component) => (
                    <div
                      key={component.name}
                      className="console-status-row flex items-start gap-3 p-3"
                    >
                      <span className="mt-1.5 size-2.5 shrink-0 rounded-full bg-red-500" />
                      <div className="min-w-0 flex-1">
                        <p className="text-sm font-medium">{component.name} 不可用</p>
                        <p className="mt-0.5 text-xs text-muted-foreground">
                          探测延迟 {component.latencyMs}ms
                        </p>
                      </div>
                    </div>
                  ))
                )}
                <p className="rounded-lg border border-dashed px-3 py-2 text-xs text-muted-foreground">
                  告警聚合中心未接入，此处仅展示中间件探测异常。
                </p>
              </div>
            </div>
          </section>

          <section className="grid gap-4 xl:grid-cols-[0.9fr_1.1fr]">
            <div className="console-panel">
              <PanelHeader icon={Activity} title={t("recentOperations")} desc="最近平台变更（审计日志）" />
              <div className="mt-4 space-y-3">
                {summary && summary.recentAuditEvents.length > 0 ? (
                  summary.recentAuditEvents.map((event, index) => (
                    <div
                      key={`${event.action}-${event.at ?? index}`}
                      className="console-status-row flex items-start gap-3 p-3"
                    >
                      <div className="flex size-9 shrink-0 items-center justify-center rounded-xl bg-primary/10 text-xs font-semibold text-primary">
                        {(event.actor ?? "系").slice(0, 1)}
                      </div>
                      <div className="min-w-0 flex-1">
                        <p className="text-sm">
                          <span className="font-medium">{event.actor ?? "系统"}</span> {event.action}
                          {event.target ? ` · ${event.target}` : ""}
                        </p>
                        <p className="mt-0.5 text-xs text-muted-foreground">{formatTime(event.at)}</p>
                      </div>
                      {!event.success && (
                        <Badge variant="destructive" className="text-[10px]">失败</Badge>
                      )}
                    </div>
                  ))
                ) : (
                  <p className="py-8 text-center text-sm text-muted-foreground">暂无审计记录。</p>
                )}
              </div>
            </div>

            <div className="console-panel">
              <PanelHeader
                icon={Gauge}
                title={t("resources")}
                desc={t("resourcesHint")}
              />
              <div className="mt-4 space-y-2">
                {summary && summary.notIntegrated.length > 0 ? (
                  summary.notIntegrated.map((item) => (
                    <div
                      key={item}
                      className="console-status-row flex items-center gap-3 p-3"
                    >
                      <Info className="size-4 shrink-0 text-muted-foreground" />
                      <p className="min-w-0 flex-1 text-sm text-muted-foreground">{item}</p>
                      <Badge variant="secondary" className="shrink-0 text-[10px]">
                        {t("notIntegrated")}
                      </Badge>
                    </div>
                  ))
                ) : (
                  <p className="py-8 text-center text-sm text-muted-foreground">暂无未接入项。</p>
                )}
              </div>
            </div>
          </section>
        </>
      )}
    </div>
  );
}

function PanelHeader({
  icon: Icon,
  title,
  desc,
}: {
  icon: typeof Activity;
  title: string;
  desc: string;
}) {
  return (
    <div className="flex items-center justify-between gap-3">
      <div className="flex items-center gap-3">
        <span className="console-icon-tile">
          <Icon className="size-4" />
        </span>
        <div>
          <h2 className="text-base font-semibold">{title}</h2>
          <p className="text-xs text-muted-foreground">{desc}</p>
        </div>
      </div>
    </div>
  );
}
