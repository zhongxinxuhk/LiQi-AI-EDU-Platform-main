"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { CheckCircle, RefreshCw, Search } from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Input } from "@/components/ui/input";

interface LiveAlert {
  type: "error" | "warning" | "info";
  msg: string;
  time: string;
}

export function AdminAlertsBoard() {
  const [alerts, setAlerts] = useState<LiveAlert[]>([]);
  const [acked, setAcked] = useState<Set<string>>(new Set());
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [search, setSearch] = useState("");
  const [level, setLevel] = useState<"all" | "error" | "warning" | "info">("all");

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const res = await fetch("/api/dashboard/admin", { cache: "no-store" });
      const json = await res.json();
      if (!res.ok) throw new Error(json?.message || "加载告警事件失败");
      setAlerts(Array.isArray(json.alerts) ? json.alerts : []);
    } catch (e) {
      setError(e instanceof Error ? e.message : "加载告警事件失败");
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

  const counts = useMemo(() => {
    const err = alerts.filter((a) => a.type === "error").length;
    const warn = alerts.filter((a) => a.type === "warning").length;
    const info = alerts.filter((a) => a.type === "info").length;
    return { err, warn, info, ack: acked.size };
  }, [alerts, acked]);

  const filtered = useMemo(() => {
    const q = search.trim().toLowerCase();
    return alerts.filter((a) => {
      if (level !== "all" && a.type !== level) return false;
      if (q && !a.msg.toLowerCase().includes(q)) return false;
      return true;
    });
  }, [alerts, level, search]);

  return (
    <div className="mx-auto max-w-6xl space-y-5">
      <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h1 className="text-2xl font-bold">平台告警中心</h1>
          <p className="text-sm text-muted-foreground">实时汇聚微服务探针与异构算力节点心跳告警事件</p>
        </div>
        <Button variant="outline" size="sm" onClick={() => void load()} disabled={loading} className="gap-1.5">
          <RefreshCw className={`size-3.5 ${loading ? "animate-spin" : ""}`} />
          重新巡检
        </Button>
      </div>

      {error && (
        <div className="rounded-lg border border-destructive/40 bg-destructive/10 px-4 py-2 text-sm text-destructive">
          {error}
        </div>
      )}

      <div className="grid gap-4 sm:grid-cols-4">
        <Card><CardContent className="p-4 text-center"><p className="text-2xl font-bold text-red-600">{counts.err}</p><p className="text-xs text-muted-foreground">严重告警</p></CardContent></Card>
        <Card><CardContent className="p-4 text-center"><p className="text-2xl font-bold text-yellow-600">{counts.warn}</p><p className="text-xs text-muted-foreground">服务警告</p></CardContent></Card>
        <Card><CardContent className="p-4 text-center"><p className="text-2xl font-bold text-blue-600">{counts.info}</p><p className="text-xs text-muted-foreground">运行通告</p></CardContent></Card>
        <Card><CardContent className="p-4 text-center"><p className="text-2xl font-bold text-green-600">{counts.ack}</p><p className="text-xs text-muted-foreground">本次已确认</p></CardContent></Card>
      </div>

      <Card>
        <CardHeader className="flex flex-col gap-3 pb-3 sm:flex-row sm:items-center sm:justify-between">
          <CardTitle className="text-base">实时告警列表</CardTitle>
          <div className="flex flex-wrap items-center gap-2">
            <div className="relative">
              <Search className="absolute left-3 top-1/2 size-3.5 -translate-y-1/2 text-muted-foreground" />
              <Input value={search} onChange={(e) => setSearch(e.target.value)} placeholder="搜索告警内容…" className="h-8 w-48 pl-8 text-xs" />
            </div>
            {(["all", "error", "warning", "info"] as const).map((lv) => (
              <Button key={lv} size="sm" variant={level === lv ? "default" : "outline"} className="h-8 text-xs" onClick={() => setLevel(lv)}>
                {lv === "all" ? "全部" : lv === "error" ? "严重" : lv === "warning" ? "警告" : "信息"}
              </Button>
            ))}
          </div>
        </CardHeader>
        <CardContent>
          {loading ? (
            <p className="py-6 text-center text-sm text-muted-foreground">正在拉取实时告警…</p>
          ) : filtered.length === 0 ? (
            <p className="py-6 text-center text-sm text-muted-foreground">当前筛选条件下无告警。</p>
          ) : (
            <div className="space-y-2">
              {filtered.map((a, idx) => {
                const key = `${a.type}:${a.msg}`;
                const isAcked = acked.has(key);
                return (
                  <div key={`${key}-${idx}`} className="flex items-center gap-4 rounded-lg border p-3">
                    <div
                      className={`size-2.5 shrink-0 rounded-full ${
                        a.type === "error" ? "bg-red-500" : a.type === "warning" ? "bg-yellow-500" : "bg-blue-500"
                      }`}
                    />
                    <div className="flex-1">
                      <p className="text-sm font-medium">{a.msg}</p>
                      <p className="text-xs text-muted-foreground">{a.time}</p>
                    </div>
                    <Badge variant={isAcked ? "secondary" : a.type === "error" ? "destructive" : "outline"} className="text-[10px]">
                      {isAcked ? "已确认" : a.type === "error" ? "严重" : a.type === "warning" ? "警告" : "信息"}
                    </Badge>
                    {!isAcked && a.type !== "info" && (
                      <Button
                        variant="ghost"
                        size="sm"
                        className="gap-1 text-xs"
                        onClick={() => setAcked((prev) => new Set(prev).add(key))}
                      >
                        <CheckCircle className="size-3.5" />
                        确认
                      </Button>
                    )}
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
