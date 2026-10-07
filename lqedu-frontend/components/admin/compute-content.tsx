"use client";

import { useCallback, useEffect, useState } from "react";
import { getTranslations } from "@/lib/static-translations";
import { Activity, AlertCircle, Cpu, Loader2, RefreshCw, Server, Settings, Zap } from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { NotIntegratedNote } from "@/components/student/preference-feedback";

/**
 * 算力调度（真实数据，第 7 期子束 1）。
 *
 * <p>对应方案文档 §4.3 C 类「管理·算力调度」：新增 {@code sys_compute_node} /
 * {@code sys_quota} 预留表与只读总览接口 {@code GET /api/admin/resources/compute}。
 * K8s 数据源未接入前，本页把「未接入」声明原样呈现，空表即空态，
 * 绝不以演示节点（原版 4 台 NVIDIA）填充 —— 管理员不能依据虚构的 GPU
 * 离线 / 利用率做决策（P0-4）。
 *
 * <p><b>版式与原版逐块保持一致</b>：同样的标题栏与刷新按钮（原版即死控件，
 * 保留置灰 + title）、同样的 4 张统计卡（总 GPU 数 / 在线节点 / 平均利用率 /
 * 运行任务）、同样的节点行（信号点 + 名称 + 状态徽标 + GPU / 显存进度条 +
 * 任务数 + 设置钮置灰）。相对原版只保留接线必需的状态分支
 * （加载中 / 失败重试 / 空态）。
 *
 * <p>未知值一律显示「—」而非 0：空表时统计卡不显示 0/0（会被误读为
 * 「集群没有 GPU」），节点用量为 null 时不渲染进度条（0% 会被误读为
 * 「空闲」）。
 */
type ComputeNode = {
  id: string;
  nodeName: string;
  displayName: string | null;
  status: string;
  gpuCount: number;
  gpuUsagePercent: number | null;
  memUsagePercent: number | null;
  runningTasks: number;
  updatedAt: string;
};

type ComputeSummary = {
  totalNodes: number;
  onlineNodes: number;
  totalGpus: number;
  runningTasks: number;
  avgGpuUsagePercent: number | null;
};

type ComputeOverview = {
  nodes: ComputeNode[];
  summary: ComputeSummary;
  notIntegrated: string[];
};

export function ComputeContent() {
  const t = getTranslations("Admin.compute");

  const [nodes, setNodes] = useState<ComputeNode[]>([]);
  const [summary, setSummary] = useState<ComputeSummary | null>(null);
  const [notIntegrated, setNotIntegrated] = useState<string[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");

  const load = useCallback(async () => {
    setLoading(true);
    setError("");
    try {
      const response = await fetch("/api/admin/resources/compute", {
        cache: "no-store",
        credentials: "include",
      });
      const body: ComputeOverview & { message?: string } = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? t("loadFailed"));
      }
      setNodes(Array.isArray(body.nodes) ? body.nodes : []);
      setSummary(body.summary ?? null);
      setNotIntegrated(Array.isArray(body.notIntegrated) ? body.notIntegrated : []);
    } catch (err) {
      setError(err instanceof Error ? err.message : t("loadFailed"));
      setNodes([]);
      setSummary(null);
      setNotIntegrated([]);
    } finally {
      setLoading(false);
    }
  }, [t]);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      void load();
    }, 0);
    return () => window.clearTimeout(timer);
  }, [load]);

  // 空表 = K8s 未接入：计数汇总整体显示「—」而不是 0（0 会被误读为真实零资源）。
  const s = summary !== null && summary.totalNodes > 0 ? summary : null;
  const stats = [
    { icon: Cpu, label: t("totalGpus"), value: s ? String(s.totalGpus) : "—", color: "text-blue-600" },
    { icon: Server, label: t("onlineNodes"), value: s ? `${s.onlineNodes}/${s.totalNodes}` : "—", color: "text-green-600" },
    {
      icon: Activity,
      label: t("avgUtilization"),
      value: s && s.avgGpuUsagePercent !== null ? `${s.avgGpuUsagePercent}%` : "—",
      color: "text-orange-600",
    },
    { icon: Zap, label: t("runningTasks"), value: s ? String(s.runningTasks) : "—", color: "text-purple-600" },
  ];

  return (
    <div className="mx-auto max-w-6xl space-y-6">
      <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h1 className="text-2xl font-bold">{t("title")}</h1>
          <p className="text-sm text-muted-foreground">{t("subtitle")}</p>
        </div>
        {/* 原版即死控件；K8s 未接入前「刷新集群状态」无真实数据源，保留置灰 */}
        <Button variant="outline" className="gap-2" disabled title={t("refreshDisabledTitle")}>
          <RefreshCw className="size-4" /> {t("refresh")}
        </Button>
      </div>

      {/* 资源概览：空表 / 失败时显示「—」 */}
      <div className="grid gap-4 sm:grid-cols-4">
        {stats.map((stat) => {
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

      {/* GPU 节点列表（加载 / 错误不伪装空态 / 空态 / 真实行） */}
      <Card>
        <CardHeader>
          <CardTitle className="text-base">{t("gpuNodes")}</CardTitle>
        </CardHeader>
        <CardContent>
          {loading ? (
            <div className="flex items-center justify-center gap-2 py-10 text-sm text-muted-foreground">
              <Loader2 className="size-4 animate-spin" />
              {t("loading")}
            </div>
          ) : error ? (
            <div className="flex flex-col items-center gap-3 py-8">
              <div className="flex items-center gap-2 text-sm text-destructive">
                <AlertCircle className="size-4" />
                {error}
              </div>
              <Button variant="outline" size="sm" onClick={() => void load()}>
                {t("retry")}
              </Button>
            </div>
          ) : nodes.length === 0 ? (
            <div className="flex flex-col items-center justify-center rounded-xl border border-dashed py-16 text-muted-foreground">
              <Cpu className="mb-3 size-10 opacity-40" />
              <p className="px-6 text-center text-sm">{t("empty")}</p>
            </div>
          ) : (
            <div className="space-y-3">
              {nodes.map((node) => {
                const online = node.status === "ONLINE";
                const offline = node.status === "OFFLINE";
                return (
                  <div key={node.id} className="flex items-center gap-4 rounded-lg border p-4">
                    <div className={`size-3 shrink-0 rounded-full ${online ? "bg-green-500" : offline ? "bg-red-500" : "bg-muted-foreground"}`} />
                    <div className="flex-1">
                      <div className="flex items-center gap-2">
                        <span className="text-sm font-medium">{node.nodeName}</span>
                        {node.displayName && (
                          <span className="text-xs text-muted-foreground">{node.displayName}</span>
                        )}
                        <Badge variant={online ? "default" : offline ? "destructive" : "outline"} className="text-[10px]">
                          {online ? t("online") : offline ? t("offline") : node.status}
                        </Badge>
                      </div>
                      {online && (
                        <div className="mt-2 flex gap-4">
                          <div className="flex-1">
                            <div className="flex items-center justify-between text-xs">
                              <span>GPU</span>
                              <span>{node.gpuUsagePercent === null ? "—" : `${node.gpuUsagePercent}%`}</span>
                            </div>
                            {node.gpuUsagePercent !== null && (
                              <div className="mt-1 h-2 w-full overflow-hidden rounded-full bg-muted">
                                <div
                                  className={`h-full rounded-full ${node.gpuUsagePercent > 80 ? "bg-red-500" : "bg-blue-500"}`}
                                  style={{ width: `${node.gpuUsagePercent}%` }}
                                />
                              </div>
                            )}
                          </div>
                          <div className="flex-1">
                            <div className="flex items-center justify-between text-xs">
                              <span>{t("memory")}</span>
                              <span>{node.memUsagePercent === null ? "—" : `${node.memUsagePercent}%`}</span>
                            </div>
                            {node.memUsagePercent !== null && (
                              <div className="mt-1 h-2 w-full overflow-hidden rounded-full bg-muted">
                                <div
                                  className={`h-full rounded-full ${node.memUsagePercent > 80 ? "bg-red-500" : "bg-green-500"}`}
                                  style={{ width: `${node.memUsagePercent}%` }}
                                />
                              </div>
                            )}
                          </div>
                          <div className="text-center">
                            <p className="text-lg font-bold">{node.runningTasks}</p>
                            <p className="text-xs text-muted-foreground">{t("tasks")}</p>
                          </div>
                        </div>
                      )}
                    </div>
                    {/* 原版即死控件；节点调度属「未接入」能力，保留置灰 */}
                    <Button variant="ghost" size="icon" className="size-8" disabled title={t("settingsDisabledTitle")}>
                      <Settings className="size-4" />
                    </Button>
                  </div>
                );
              })}
            </div>
          )}
        </CardContent>
      </Card>

      <NotIntegratedNote
        items={notIntegrated}
        badgeLabel={t("notIntegrated")}
        title={t("notIntegratedTitle")}
      />
    </div>
  );
}