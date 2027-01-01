"use client";

import { useCallback, useEffect, useState } from "react";
import { Activity, AlertTriangle, CheckCircle, Clock, RefreshCw, Server } from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";

interface AdminDashboardData {
  updatedAt: string;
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
  };
  alerts: Array<{ type: "error" | "warning" | "info"; msg: string; time: string }>;
  services: Array<{ name: string; status: "healthy" | "offline"; latencyMs: number }>;
}

export function AdminMonitoringBoard() {
  const [data, setData] = useState<AdminDashboardData | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const res = await fetch("/api/dashboard/admin", { cache: "no-store" });
      const json = await res.json();
      if (!res.ok) throw new Error(json?.message || "获取服务监控状态失败");
      setData(json as AdminDashboardData);
    } catch (e) {
      setError(e instanceof Error ? e.message : "获取服务监控状态失败");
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

  const services = data?.services ?? [];
  const healthyCount = services.filter((s) => s.status === "healthy").length;
  const avgLatency =
    services.length > 0
      ? Math.round(services.reduce((acc, s) => acc + s.latencyMs, 0) / services.length)
      : 0;
  const warnCount = (data?.alerts ?? []).filter((a) => a.type !== "info").length;

  return (
    <div className="mx-auto max-w-6xl space-y-5">
      <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h1 className="text-2xl font-bold">平台服务监控</h1>
          <p className="text-sm text-muted-foreground">
            实时探测网关、IAM、教务、实验、审计与弹性算力调度服务的在线状态与响应时延
          </p>
        </div>
        <div className="flex items-center gap-2">
          {data?.updatedAt && (
            <span className="text-xs text-muted-foreground">
              更新于 {new Date(data.updatedAt).toLocaleTimeString("zh-CN")}
            </span>
          )}
          <Button variant="outline" size="sm" onClick={() => void load()} disabled={loading} className="gap-1.5">
            <RefreshCw className={`size-3.5 ${loading ? "animate-spin" : ""}`} />
            刷新探测
          </Button>
        </div>
      </div>

      {error && (
        <div className="rounded-lg border border-destructive/40 bg-destructive/10 px-4 py-2 text-sm text-destructive">
          {error}
        </div>
      )}

      <div className="grid gap-4 sm:grid-cols-4">
        <Card>
          <CardContent className="flex items-center gap-3 p-4">
            <CheckCircle className="size-5 text-green-600" />
            <div>
              <p className="text-xl font-bold">
                {healthyCount}/{services.length}
              </p>
              <p className="text-xs text-muted-foreground">在线核心服务</p>
            </div>
          </CardContent>
        </Card>
        <Card>
          <CardContent className="flex items-center gap-3 p-4">
            <AlertTriangle className="size-5 text-yellow-600" />
            <div>
              <p className="text-xl font-bold">{warnCount}</p>
              <p className="text-xs text-muted-foreground">活跃告警</p>
            </div>
          </CardContent>
        </Card>
        <Card>
          <CardContent className="flex items-center gap-3 p-4">
            <Clock className="size-5 text-blue-600" />
            <div>
              <p className="text-xl font-bold">{avgLatency} ms</p>
              <p className="text-xs text-muted-foreground">平均探测延迟</p>
            </div>
          </CardContent>
        </Card>
        <Card>
          <CardContent className="flex items-center gap-3 p-4">
            <Activity className="size-5 text-purple-600" />
            <div>
              <p className="text-xl font-bold">
                {data?.metrics.runningJobs ?? 0} / {data?.metrics.queuedJobs ?? 0}
              </p>
              <p className="text-xs text-muted-foreground">运行中 / 排队作业</p>
            </div>
          </CardContent>
        </Card>
      </div>

      <Card>
        <CardHeader className="pb-3">
          <CardTitle className="flex items-center gap-2 text-base">
            <Server className="size-4 text-primary" />
            微服务实时健康矩阵
          </CardTitle>
        </CardHeader>
        <CardContent>
          {loading && services.length === 0 ? (
            <p className="py-6 text-center text-sm text-muted-foreground">正在执行实时健康探测…</p>
          ) : (
            <div className="space-y-2">
              {services.map((svc) => (
                <div key={svc.name} className="flex items-center gap-4 rounded-lg border p-3">
                  <div
                    className={`size-2.5 shrink-0 rounded-full ${
                      svc.status === "healthy" ? "bg-emerald-500" : "bg-red-500"
                    }`}
                  />
                  <div className="flex-1">
                    <p className="text-sm font-medium">{svc.name}</p>
                  </div>
                  <Badge variant={svc.status === "healthy" ? "default" : "destructive"} className="text-[10px]">
                    {svc.status === "healthy" ? "UP" : "OFFLINE"}
                  </Badge>
                  <div className="w-24 text-right">
                    <p className="font-mono text-sm font-medium">{svc.latencyMs} ms</p>
                    <p className="text-[11px] text-muted-foreground">实时 RTT</p>
                  </div>
                </div>
              ))}
            </div>
          )}
        </CardContent>
      </Card>
    </div>
  );
}
