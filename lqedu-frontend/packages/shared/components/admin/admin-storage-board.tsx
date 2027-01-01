"use client";

import { useCallback, useEffect, useState } from "react";
import { Database, HardDrive, RefreshCw } from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";

interface StorageSummary {
  updatedAt: string;
  consoleOnline: boolean;
  consoleStorage: { service?: string; version?: string; storage?: string; tables?: number };
  middlewareOnline: boolean;
  middlewareHealth: Record<string, unknown>;
  templateCount: number;
  submissionCount: number;
}

export function AdminStorageBoard() {
  const [data, setData] = useState<StorageSummary | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const res = await fetch("/api/admin/resources/storage", { cache: "no-store" });
      const json = await res.json();
      if (!res.ok) throw new Error(json?.message || "加载存储状态失败");
      setData(json as StorageSummary);
    } catch (e) {
      setError(e instanceof Error ? e.message : "加载存储状态失败");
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

  const mwItems = Object.entries(data?.middlewareHealth ?? {}).map(([key, val]) => ({
    key,
    detail: typeof val === "object" && val !== null ? JSON.stringify(val) : String(val),
  }));

  return (
    <div className="mx-auto max-w-6xl space-y-5">
      <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h1 className="text-2xl font-bold">存储与中间件健康视图</h1>
          <p className="text-sm text-muted-foreground">实时汇聚底座 SQLite/数据库、对象存储与中间件健康探针数据</p>
        </div>
        <Button variant="outline" size="sm" onClick={() => void load()} disabled={loading} className="gap-1.5">
          <RefreshCw className={`size-3.5 ${loading ? "animate-spin" : ""}`} />
          刷新状态
        </Button>
      </div>

      {error && (
        <div className="rounded-lg border border-destructive/40 bg-destructive/10 px-4 py-2 text-sm text-destructive">
          {error}
        </div>
      )}

      <div className="grid gap-4 sm:grid-cols-4">
        <Card>
          <CardContent className="p-4 text-center">
            <p className="text-xl font-bold">{data?.consoleOnline ? "在线" : "离线"}</p>
            <p className="text-xs text-muted-foreground">
              底座内核 ({data?.consoleStorage?.storage || "SQLite"})
            </p>
          </CardContent>
        </Card>
        <Card>
          <CardContent className="p-4 text-center">
            <p className="text-xl font-bold">{data?.consoleStorage?.tables ?? 0}</p>
            <p className="text-xs text-muted-foreground">底座系统表数量</p>
          </CardContent>
        </Card>
        <Card>
          <CardContent className="p-4 text-center">
            <p className="text-xl font-bold">{data?.templateCount ?? 0}</p>
            <p className="text-xs text-muted-foreground">实验模板资源数</p>
          </CardContent>
        </Card>
        <Card>
          <CardContent className="p-4 text-center">
            <p className="text-xl font-bold">{data?.submissionCount ?? 0}</p>
            <p className="text-xs text-muted-foreground">实验提交记录数</p>
          </CardContent>
        </Card>
      </div>

      <Card>
        <CardHeader className="pb-3">
          <CardTitle className="flex items-center gap-2 text-base">
            <HardDrive className="size-4 text-primary" />
            基础设施与中间件存储健康探针
          </CardTitle>
        </CardHeader>
        <CardContent>
          {loading ? (
            <p className="py-6 text-center text-sm text-muted-foreground">正在探测存储与中间件状态…</p>
          ) : mwItems.length === 0 ? (
            <div className="flex items-center gap-3 rounded-lg border p-4 text-xs text-muted-foreground">
              <Database className="size-4" />
              <span>中间件探针接口暂无返回（请在基座控制台 8088 注册 MinIO / Redis / RabbitMQ / 数据库数据源后实时展示）。</span>
            </div>
          ) : (
            <div className="space-y-2.5">
              {mwItems.map((item) => (
                <div key={item.key} className="flex flex-wrap items-center justify-between gap-3 rounded-lg border p-3.5">
                  <div className="flex items-center gap-2.5">
                    <Database className="size-4 text-primary" />
                    <span className="font-mono text-sm font-medium">{item.key}</span>
                  </div>
                  <div className="max-w-xl truncate font-mono text-xs text-muted-foreground">{item.detail}</div>
                  <Badge variant="outline" className="text-[10px]">LIVE</Badge>
                </div>
              ))}
            </div>
          )}
        </CardContent>
      </Card>
    </div>
  );
}
