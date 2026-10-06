"use client";

import { useCallback, useEffect, useState } from "react";
import { getTranslations } from "@/lib/static-translations";
import { Activity, Server, AlertTriangle, CheckCircle, Clock, RefreshCw } from "lucide-react";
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
 * <p><b>版式与原版（34d75af）逐块保持一致</b>：同样的标题栏与刷新按钮、
 * 同样的 4 张总体状态卡、同样的服务状态行（信号点 + 名称 + 状态徽标 + 两列数值）。
 * 相对原版只保留数据落地必需的状态分支（加载中 / 失败提示 / 空态）。
 *
 * <p>原 mock 的 {@code uptime}（可用性 99.99%）与 {@code requestsPerSec}（1,247）后端
 * <b>均无数据源</b>，按「保留外观 + 数据位标注未接入」处理：位置与标签照原样保留，
 * 数值位显示「未接入」，不以假数字填充（见方案文档 §六.7）。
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

function isUp(component: MiddlewareComponent) {
  return component.status === UP;
}

export function MonitoringContent() {
  const t = getTranslations("Admin.monitoring");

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
        throw new Error((body as { message?: string }).message ?? t("loadFailed"));
      }
      const snapshot = body as MiddlewareHealth;
      setHealth({
        status: snapshot.status ?? "UNKNOWN",
        checkedAt: snapshot.checkedAt ?? null,
        components: Array.isArray(snapshot.components) ? snapshot.components : [],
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
      // 原版此处是编造的 1,247；QPS 需时序指标库，当前无数据源
      value: t("notIntegrated"),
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
        {/* 原版此按钮无 onClick（死控件），按「只实现功能」接到真实重取 */}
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

      {/* 服务状态列表 */}
      <Card>
        <CardHeader>
          <CardTitle className="flex items-center gap-2 text-base">
            <Server className="size-4 text-primary" />
            {t("serviceStatus")}
          </CardTitle>
        </CardHeader>
        <CardContent>
          {loading && !health ? (
            <p className="py-10 text-center text-sm text-muted-foreground">{t("loading")}</p>
          ) : components.length === 0 ? (
            <div className="flex flex-col items-center justify-center rounded-xl border border-dashed py-16 text-muted-foreground">
              <AlertTriangle className="mb-3 size-10 opacity-40" />
              <p className="text-sm">{t("empty")}</p>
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
                      className={`size-3 shrink-0 rounded-full ${up ? "bg-green-500" : "bg-yellow-500"}`}
                    />
                    <div className="flex-1">
                      <p className="text-sm font-medium">{component.name}</p>
                      {!up && component.error && (
                        <p className="text-xs text-red-600">{component.error}</p>
                      )}
                    </div>
                    <Badge variant={up ? "default" : "secondary"} className="text-[10px]">
                      {up ? t("healthy") : t("warning")}
                    </Badge>
                    <div className="text-right">
                      {/* 原版此处是可用性百分比；平台无可用性数据源（需时序库），数据位标「未接入」 */}
                      <p className="text-sm font-medium">{t("notIntegrated")}</p>
                      <p className="text-xs text-muted-foreground">{t("uptime")}</p>
                    </div>
                    <div className="text-right">
                      <p className="text-sm font-medium">{component.latencyMs}ms</p>
                      <p className="text-xs text-muted-foreground">{t("responseTime")}</p>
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
