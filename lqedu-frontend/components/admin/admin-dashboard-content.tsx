"use client";

import { useCallback, useEffect, useState } from "react";
import { getTranslations } from "@/lib/static-translations";
import {
  Activity,
  AlertTriangle,
  BookOpen,
  ClipboardList,
  Cpu,
  Database,
  FlaskConical,
  Gauge,
  HardDrive,
  RefreshCw,
  Server,
  Users,
} from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";

/**
 * 管理端数据看板（真实数据）。
 *
 * <p>对应方案文档 §4.1 A 类「管理·数据看板」：接线后端聚合接口
 * {@code GET /api/admin/dashboard/summary}，一次取回计数指标、中间件健康、
 * 最近审计事件与「未接入能力」清单。
 *
 * <p><b>版式与原版（34d75af）逐块保持一致</b>（技术约定 §六.7：只实现功能、不改原 UI）：
 * 同样的 hero 三格概览、同样的 4 张指标卡（{@code xl:grid-cols-4}）、
 * 同样的「资源态势 / 系统告警」两栏、同样的「最近操作 / 服务状态」两栏与
 * {@code sm:grid-cols-2} 栅格。相对原版只新增落地必需的状态分支
 * （加载中 / 失败提示 / 空态）与刷新按钮（原版无此控件）。
 *
 * <p>原 mock 的编造数据已全部移除，无数据源者按「保留外观 + 数据位标注未接入」处理：
 * <ul>
 *   <li>hero 在线 / 告警 / GPU 三格：无数据源（在线会话、告警中心、GPU 调度均未接入）；</li>
 *   <li>{@code RESOURCES} 的 72% / 68% / 85% / 2.4TB 与进度条：无数据源；</li>
 *   <li>{@code METRICS.delta}（+12.4%）与 {@code Sparkline} 柱高：后端无历史时序可算，属编造趋势，整体移除；</li>
 *   <li>{@code SERVICES} 的可用性 99.99%：需时序库，无数据源（中间件仅提供 UP/DOWN 与探测耗时）。</li>
 * </ul>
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

/**
 * 「资源态势」四行：版式取自原版 {@code RESOURCES}（图标 / 标签 / 配色一一对应），
 * 原版的 72% / 68% / 85% / 2.4TB 为编造值，现无数据源，数据位统一标注「未接入」。
 */
const RESOURCE_ROWS = [
  { icon: Cpu, labelKey: "cpuUsage", tone: "blue" },
  { icon: HardDrive, labelKey: "memoryUsage", tone: "green" },
  { icon: Server, labelKey: "gpuUsage", tone: "amber" },
  { icon: Database, labelKey: "storageUsage", tone: "purple" },
] as const;

/**
 * 「服务状态」行的图标映射。
 *
 * <p>原版是 8 个写死服务，现改为后端中间件健康探测的真实组件
 * （{@code MiddlewareHealthService} 固定返回 postgresql / redis / rabbitmq），
 * 图标沿用原版已有的一组，不引入新视觉元素。
 */
const COMPONENT_ICONS: Record<string, typeof Server> = {
  postgresql: Database,
  redis: Gauge,
  rabbitmq: Activity,
};

function componentIcon(name: string) {
  return COMPONENT_ICONS[name.toLowerCase()] ?? Server;
}

function formatNumber(value: number) {
  return value.toLocaleString("zh-CN");
}

function formatTime(value: string | null) {
  return value ? new Date(value).toLocaleString("zh-CN") : "—";
}

export function AdminDashboardContent() {
  const t = getTranslations("Admin.dashboard");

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
        throw new Error((body as { message?: string }).message ?? t("loadFailed"));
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
      setError(err instanceof Error ? err.message : t("loadFailed"));
    } finally {
      setLoading(false);
      setRefreshing(false);
    }
  }, [t]);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      void load();
    }, 0);
    return () => window.clearTimeout(timer);
  }, [load]);

  /**
   * 原版四张指标卡依次是 总用户数 / 总课程数 / 总实验数 / 在线用户，
   * 其中前三项现由真实计数填充（第三项后端口径为「实验模板数」，标签随之校正），
   * 第四项「在线用户」无数据源、改为同样真实的「作业总数」，保持 4 张卡的版式不变。
   */
  const metrics = [
    {
      icon: Users,
      label: t("totalUsers"),
      value: summary ? formatNumber(summary.userCount) : "—",
      tone: "sky",
    },
    {
      icon: BookOpen,
      label: t("totalCourses"),
      value: summary ? formatNumber(summary.courseCount) : "—",
      tone: "green",
    },
    {
      icon: FlaskConical,
      label: t("totalExperimentTemplates"),
      value: summary ? formatNumber(summary.experimentTemplateCount) : "—",
      tone: "purple",
    },
    {
      icon: ClipboardList,
      label: t("totalAssignments"),
      value: summary ? formatNumber(summary.assignmentCount) : "—",
      tone: "amber",
    },
  ] as const;

  /**
   * hero 右侧三格：原版为编造的「在线 389 / 告警 3 / GPU 85%」。
   * 三项均无数据源（在线会话数 / 告警中心 / GPU 调度均未接入），
   * 保留三个格位与标签，数值位标注「未接入」。
   */
  const heroStats: readonly (readonly [string, string])[] = [
    [t("heroOnline"), t("notIntegrated")],
    [t("heroAlerts"), t("notIntegrated")],
    ["GPU", t("notIntegrated")],
  ];

  const components = summary?.middleware?.components ?? [];
  const downComponents = components.filter((component) => component.status !== UP);

  return (
    <div className="console-page space-y-5">
      <section className="console-hero console-hero-grid">
        <div className="flex flex-col gap-4 lg:flex-row lg:items-center lg:justify-between">
          <div className="max-w-3xl">
            <Badge variant="secondary" className="mb-3">Platform Command Center</Badge>
            <h1 className="text-2xl font-semibold tracking-tight text-foreground">{t("title")}</h1>
            <p className="mt-2 max-w-2xl text-sm leading-6 text-muted-foreground">
              {t("subtitle")}
            </p>
          </div>
          <div className="flex flex-col items-end gap-2">
            {/* 原版 hero 无按钮；刷新为落地必需的功能控件（重取真实接口） */}
            <Button
              variant="outline"
              size="sm"
              className="gap-2"
              onClick={() => void load(true)}
              disabled={refreshing || loading}
            >
              <RefreshCw className={`size-4${refreshing ? " animate-spin" : ""}`} /> {t("refresh")}
            </Button>
            <div className="grid min-w-[280px] grid-cols-3 gap-2">
              {heroStats.map(([label, value]) => (
                <div
                  key={label}
                  className="rounded-xl border border-border/70 bg-background/50 px-3 py-2 text-center"
                >
                  <p className="text-sm font-semibold">{value}</p>
                  <p className="text-[11px] text-muted-foreground">{label}</p>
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
        <p className="py-16 text-center text-sm text-muted-foreground">{t("loading")}</p>
      ) : (
        <>
          <section className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
            {metrics.map((metric) => (
              <MetricCard key={metric.label} {...metric} />
            ))}
          </section>

          <section className="grid gap-4 xl:grid-cols-[1.15fr_0.85fr]">
            <div className="console-panel">
              <PanelHeader icon={Gauge} title={t("resourcesTitle")} desc={t("resourcesDesc")} />
              <div className="mt-4 grid gap-3 sm:grid-cols-2">
                {RESOURCE_ROWS.map((row) => (
                  <div key={row.labelKey} className="console-status-row p-4">
                    <div className="flex items-center justify-between gap-3">
                      <div className="flex items-center gap-2">
                        <span className={`console-icon-tile ${toneText(row.tone)}`}>
                          <row.icon className="size-4" />
                        </span>
                        <span className="text-sm font-medium">{t(row.labelKey)}</span>
                      </div>
                      {/* 原版此处为 72% / 68% / 85% / 2.4TB，均为编造值；无监控数据源 */}
                      <span className="text-sm font-semibold">
                        {t("notIntegrated")}
                      </span>
                    </div>
                    <div className="mt-4 h-2 overflow-hidden rounded-full bg-muted">
                      <div className={`h-full rounded-full ${toneBg(row.tone)}`} style={{ width: "0%" }} />
                    </div>
                  </div>
                ))}
              </div>
            </div>

            <div className="console-panel">
              <PanelHeader icon={AlertTriangle} title={t("systemAlerts")} desc={t("last24h")} />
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
                        <p className="text-sm font-medium">{t("componentUnavailable", { name: component.name })}</p>
                        <p className="mt-0.5 text-xs text-muted-foreground">
                          {t("probeLatency", { ms: component.latencyMs })}
                        </p>
                      </div>
                    </div>
                  ))
                )}
              </div>
            </div>
          </section>

          <section className="grid gap-4 xl:grid-cols-[0.9fr_1.1fr]">
            <div className="console-panel">
              <PanelHeader
                icon={Activity}
                title={t("recentOperations")}
                desc={t("recentChangesDesc", { label: t("auditEventsLast24h"), count: summary ? formatNumber(summary.auditEventsLast24h) : "—" })}
              />
              <div className="mt-4 space-y-3">
                {summary && summary.recentAuditEvents.length > 0 ? (
                  summary.recentAuditEvents.map((event, index) => (
                    <div
                      key={`${event.action}-${event.at ?? index}`}
                      className="console-status-row flex items-start gap-3 p-3"
                    >
                      <div className="flex size-9 shrink-0 items-center justify-center rounded-xl bg-primary/10 text-xs font-semibold text-primary">
                        {(event.actor ?? t("actorCharFallback")).slice(0, 1)}
                      </div>
                      <div className="min-w-0 flex-1">
                        <p className="text-sm">
                          <span className="font-medium">{event.actor ?? t("actorFallback")}</span> {event.action}
                          {event.target ? ` · ${event.target}` : ""}
                        </p>
                        <p className="mt-0.5 text-xs text-muted-foreground">{formatTime(event.at)}</p>
                      </div>
                      {/* 原版无此标记；审计结果来自真实字段，失败事件显式提示 */}
                      {!event.success && (
                        <Badge variant="destructive" className="text-[10px]">{t("failed")}</Badge>
                      )}
                    </div>
                  ))
                ) : (
                  <p className="py-8 text-center text-sm text-muted-foreground">{t("noAuditRecords")}</p>
                )}
              </div>
            </div>

            <div className="console-panel">
              <PanelHeader icon={Server} title={t("serviceStatus")} desc={t("allServices")} />
              <div className="mt-4 grid gap-3 sm:grid-cols-2">
                {components.length === 0 ? (
                  <p className="py-8 text-center text-sm text-muted-foreground">
                    {t("noMiddlewareData")}
                  </p>
                ) : (
                  components.map((component) => {
                    const up = component.status === UP;
                    const Icon = componentIcon(component.name);
                    return (
                      <div
                        key={component.name}
                        className="console-status-row flex items-center gap-3 p-3"
                      >
                        <span
                          className={`console-icon-tile ${up ? "text-emerald-600" : "text-amber-600"}`}
                        >
                          <Icon className="size-4" />
                        </span>
                        <div className="min-w-0 flex-1">
                          <p className="truncate text-sm font-medium">{component.name}</p>
                          {/* 原版此处为可用性百分比；需时序库，无数据源，数据位标「未接入」 */}
                          <p className="text-xs text-muted-foreground">
                            {t("availabilityLabel")} {t("notIntegrated")}
                          </p>
                        </div>
                        <span
                          className={`size-2.5 rounded-full ${up ? "bg-emerald-500" : "bg-amber-500"}`}
                        />
                      </div>
                    );
                  })
                )}
              </div>
            </div>
          </section>

          {/* 后端 notIntegrated 一等字段：显式声明本页无数据源的聚合能力（方案文档 §六.7） */}
          {summary && summary.notIntegrated.length > 0 && (
            <p className="rounded-lg border border-dashed px-3 py-2 text-xs leading-5 text-muted-foreground">
              {summary.notIntegrated.join("；")}
            </p>
          )}
        </>
      )}
    </div>
  );
}

function MetricCard({
  icon: Icon,
  label,
  value,
  tone,
}: {
  icon: typeof Users;
  label: string;
  value: string;
  tone: "blue" | "green" | "purple" | "amber" | "sky";
}) {
  return (
    <div className="console-metric">
      {/* 原版此处右侧还有编造的趋势徽标（+12.4%）与 Sparkline 柱状图，
          后端无历史时序可算，已整体移除（方案文档 §七.1：无硬编码业务数据） */}
      <div className="flex items-start justify-between gap-3">
        <span className={`console-icon-tile ${toneText(tone)}`}>
          <Icon className="size-5" />
        </span>
      </div>
      <div className="mt-4">
        <p className="text-2xl font-semibold tracking-tight">{value}</p>
        <p className="mt-1 text-xs text-muted-foreground">{label}</p>
      </div>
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

function toneText(tone: string) {
  return tone === "blue" || tone === "sky"
    ? "text-sky-600"
    : tone === "green"
      ? "text-emerald-600"
      : tone === "amber"
        ? "text-amber-600"
        : "text-violet-600";
}

function toneBg(tone: string) {
  return tone === "blue" || tone === "sky"
    ? "bg-sky-500"
    : tone === "green"
      ? "bg-emerald-500"
      : tone === "amber"
        ? "bg-amber-500"
        : "bg-violet-500";
}
