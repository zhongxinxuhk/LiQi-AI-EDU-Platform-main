"use client";

import { useCallback, useEffect, useState } from "react";
import { useTranslations } from "@/lib/static-translations";
import { Activity, Server, AlertTriangle, CheckCircle, Clock, RefreshCw, Gauge } from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";

/**
 * 运维监控（真实数据）。
 *
 * <p>对应方案文档 §4.1 A 类「管理·实时监控」：后端
 * {@code GET /api/system/middleware/health} 已就绪（响应已脱敏，不返回
 * 主机 / 连接串 / 异常明细），本页只做接线。
 *
 * <p>与原写死版本的差异（接线即纠错）：原 mock 的 8 个服务、{@code uptime}
 * （可用性 99.99%）与 {@code requestsPerSec}（1,247）后端<b>均无数据源</b>，
 * 全部移除。改为只展示真实探测得到的<b>组件名 / 状态 / 探测延迟</b>；
 * CPU、内存、GPU、QPS 这类需要时序指标库的能力，显式标注「未接入 Prometheus」，
 * 不以假数字填充（见方案文档 §六.7）。
 */
type MiddlewareComponent = {
  name: string;
  status: string;
  latencyMs: number;
  error: string | null;
};

type MiddlewareHealth = {
  status: string;
  checkedAt: string | null;
  components: MiddlewareComponent[];
};

const UP = "UP";

/** 需要时序指标库（Prometheus）才能提供的资源指标——当前明确未接入。 */
const METRICS_NOT_INTEGRATED = ["CPU 使用率", "内存使用率", "GPU 利用率", "每秒请求数 (QPS)"];

function isUp(component: MiddlewareComponent) {
  return component.status === UP;
}

export function MonitoringContent() {
  const t = useTranslations("Admin.monitoring");

  const [health, setHealth] = useState<MiddlewareHealth | null>(null);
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
      const response = await fetch("/api/system/middleware/health", {
        cache: "no-store",
        credentials: "include",
      });
      const body: MiddlewareHealth | { message?: string } = await response.json();
      if (!response.ok) {
        throw new Error((body as { message?: string }).message ?? "获取中间件健康状态失败。");
      }
      const snapshot = body as MiddlewareHealth;
      setHealth({
        status: snapshot.status ?? "UNKNOWN",
        checkedAt: snapshot.checkedAt ?? null,
        components: Array.isArray(snapshot.components) ? snapshot.components : [],
      });
    } catch (err) {
      setError(err instanceof Error ? err.message : "获取中间件健康状态失败。");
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

  const components = health?.components ?? [];
  const upCount = components.filter(isUp).length;
  const downCount = components.length - upCount;
  const avgLatency = components.length > 0
    ? Math.round(components.reduce((sum, item) => sum + (item.latencyMs ?? 0), 0) / components.length)
    : null;

  const summary = [
    {
      icon: CheckCircle,
      label: t("healthyServices"),
      value: components.length > 0 ? `${upCount}/${components.length}` : "—",
      color: "text-green-600",
    },
    {
      icon: AlertTriangle,
      label: t("warnings"),
      value: components.length > 0 ? String(downCount) : "—",
      color: downCount > 0 ? "text-red-600" : "text-muted-foreground",
    },
    {
      icon: Clock,
      label: t("avgResponseTime"),
      value: avgLatency === null ? "—" : `${avgLatency}ms`,
      color: "text-blue-600",
    },
    {
      icon: Activity,
      label: t("requestsPerSec"),
      value: "未接入",
      color: "text-muted-foreground",
    },
  ];

  return (
    <div className="mx-auto max-w-6xl space-y-6">
      <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h1 className="text-2xl font-bold">{t("title")}</h1>
          <p className="text-sm text-muted-foreground">{t("subtitle")}</p>
        </div>
        <Button
          variant="outline"
          className="gap-2"
          onClick={() => void load(true)}
          disabled={refreshing}
        >
          <RefreshCw className={`size-4${refreshing ? " animate-spin" : ""}`} /> {t("refresh")}
        </Button>
      </div>

      {error && (
        <p className="rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-700">
          {error}
        </p>
      )}

      {/* 总体状态 */}
      <div className="grid gap-4 sm:grid-cols-4">
        {summary.map((stat) => {
          const Icon = stat.icon;
          return (
            <Card key={stat.label}>
              <CardContent className="flex items-center gap-3 p-4">
                <Icon className={`size-5 ${stat.color}`} />
                <div>
                  <p className="text-xl font-bold">{stat.value}</p>
                  <p className="text-xs text-muted-foreground">{stat.label}</p>
                </div>
              </CardContent>
            </Card>
          );
        })}
      </div>

      {/* 资源指标：需时序指标库，当前未接入 */}
      <Card>
        <CardHeader>
          <CardTitle className="flex items-center gap-2 text-base">
            <Gauge className="size-4 text-primary" />
            资源指标
            <Badge variant="secondary" className="text-[10px]">未接入 Prometheus</Badge>
          </CardTitle>
        </CardHeader>
        <CardContent className="space-y-2">
          <p className="text-xs text-muted-foreground">
            以下指标需要接入时序指标库（Prometheus / Grafana）后才有真实数据源，
            当前平台未接入，故不展示具体数值。计划见实施方案第 7 期。
          </p>
          <div className="grid gap-2 sm:grid-cols-2">
            {METRICS_NOT_INTEGRATED.map((metric) => (
              <div
                key={metric}
                className="flex items-center justify-between rounded-lg border border-dashed px-3 py-2"
              >
                <span className="text-sm text-muted-foreground">{metric}</span>
                <span className="text-xs font-medium text-muted-foreground">未接入</span>
              </div>
            ))}
          </div>
        </CardContent>
      </Card>

      {/* 服务状态列表 */}
      <Card>
        <CardHeader>
          <CardTitle className="flex items-center gap-2 text-base">
            <Server className="size-4 text-primary" />
            {t("serviceStatus")}
            {health?.checkedAt && (
              <span className="ml-auto text-xs font-normal text-muted-foreground">
                采集时间 {new Date(health.checkedAt).toLocaleString("zh-CN")}
              </span>
            )}
          </CardTitle>
        </CardHeader>
        <CardContent>
          {loading && !health ? (
            <p className="py-10 text-center text-sm text-muted-foreground">加载中...</p>
          ) : components.length === 0 ? (
            <div className="flex flex-col items-center justify-center rounded-xl border border-dashed py-16 text-muted-foreground">
              <AlertTriangle className="mb-3 size-10 opacity-40" />
              <p className="text-sm">暂无中间件健康数据，请确认后端服务与依赖是否可用。</p>
            </div>
          ) : (
            <div className="space-y-2">
              {components.map((component) => {
                const up = isUp(component);
                return (
                  <div
                    key={component.name}
                    className="flex items-center gap-4 rounded-lg border p-3"
                  >
                    <div
                      className={`size-3 shrink-0 rounded-full ${up ? "bg-green-500" : "bg-red-500"}`}
                    />
                    <div className="flex-1">
                      <p className="text-sm font-medium">{component.name}</p>
                      {!up && component.error && (
                        <p className="text-xs text-red-600">{component.error}</p>
                      )}
                    </div>
                    <Badge variant={up ? "default" : "destructive"} className="text-[10px]">
                      {up ? t("healthy") : t("warning")}
                    </Badge>
                    <div className="text-right">
                      <p className="text-sm font-medium">{component.latencyMs}ms</p>
                      <p className="text-xs text-muted-foreground">探测延迟</p>
                    </div>
                  </div>
                );
              })}
            </div>
          )}
        </CardContent>
      </Card>
    </div>
  );
}
