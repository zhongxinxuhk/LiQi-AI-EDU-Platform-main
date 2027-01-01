"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { Activity, AlertTriangle, Clock, RefreshCw, Users, Wifi } from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";

interface SubmissionItem {
  id: string;
  templateId: string;
  userId: string;
  jobStatus: string | null;
  workspaceUrl: string | null;
  status: string;
  score: number | null;
  maxScore: number;
  createdAt: string;
  updatedAt: string;
}

interface TemplateBrief {
  id: string;
  title: string;
  courseCode: string | null;
}

interface ComputeOverview {
  schedulerOnline?: boolean;
  nodes?: Array<{ nodeId: string; stale?: boolean; gpuFree?: number; gpuTotal?: number }>;
  jobStats?: { queue_depth?: number; statuses?: Record<string, number> };
}

export function TeacherMonitorBoard() {
  const [submissions, setSubmissions] = useState<SubmissionItem[]>([]);
  const [templates, setTemplates] = useState<TemplateBrief[]>([]);
  const [compute, setCompute] = useState<ComputeOverview | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const [subRes, tplRes, compRes] = await Promise.all([
        fetch("/api/labs/submissions?limit=100", { cache: "no-store" }),
        fetch("/api/labs/templates", { cache: "no-store" }),
        fetch("/api/admin/compute/overview", { cache: "no-store" }),
      ]);
      if (subRes.ok) {
        const s = await subRes.json();
        setSubmissions(Array.isArray(s) ? s : []);
      }
      if (tplRes.ok) {
        const t = await tplRes.json();
        setTemplates(Array.isArray(t) ? t : []);
      }
      if (compRes.ok) {
        setCompute((await compRes.json()) as ComputeOverview);
      }
    } catch (e) {
      setError(e instanceof Error ? e.message : "加载实时监控失败");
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

  const templateMap = useMemo(() => {
    const map = new Map<string, TemplateBrief>();
    for (const t of templates) map.set(t.id, t);
    return map;
  }, [templates]);

  const stats = useMemo(() => {
    const uniqueUsers = new Set(submissions.map((s) => s.userId)).size;
    const activeRuns = submissions.filter((s) => s.status === "IN_PROGRESS" || s.jobStatus === "RUNNING").length;
    const pendingStart = compute?.jobStats?.queue_depth ?? submissions.filter((s) => s.jobStatus === "QUEUED" || s.jobStatus === "PLACED").length;
    const failedCount = submissions.filter((s) => s.jobStatus === "FAILED").length;
    const graded = submissions.filter((s) => s.status === "GRADED" && s.score != null);
    const completionRate = submissions.length > 0 ? Math.round(((graded.length + submissions.filter((s) => s.status === "SUBMITTED").length) / submissions.length) * 100) : 0;
    const avgScore = graded.length > 0 ? (graded.reduce((a, s) => a + (s.score ?? 0), 0) / graded.length).toFixed(1) : "-";
    return { uniqueUsers, activeRuns, pendingStart, failedCount, completionRate, avgScore };
  }, [submissions, compute]);

  const alerts = useMemo(() => {
    const list: Array<{ type: "error" | "warning" | "info"; msg: string; time: string }> = [];
    for (const s of submissions) {
      if (s.jobStatus === "FAILED") {
        list.push({
          type: "error",
          msg: `实验作业启动异常：学生 ${s.userId.slice(0, 8)} (${templateMap.get(s.templateId)?.title || s.templateId})`,
          time: new Date(s.updatedAt).toLocaleTimeString("zh-CN"),
        });
      }
    }
    for (const n of compute?.nodes ?? []) {
      if (n.stale) {
        list.push({ type: "warning", msg: `算力节点 ${n.nodeId} 心跳超时`, time: "实时" });
      }
    }
    if (list.length === 0) {
      list.push({
        type: "info",
        msg: `当前实验课堂运行平稳，共追踪 ${submissions.length} 条实验会话，调度队列深度 ${stats.pendingStart}`,
        time: "实时巡检",
      });
    }
    return list.slice(0, 8);
  }, [submissions, compute, templateMap, stats.pendingStart]);

  return (
    <div className="mx-auto max-w-6xl space-y-5">
      <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h1 className="text-2xl font-bold">实验课堂实时监控</h1>
          <p className="text-sm text-muted-foreground">实时追踪学生实验会话、调度排队状态与异常告警</p>
        </div>
        <Button variant="outline" size="sm" onClick={() => void load()} disabled={loading} className="gap-1.5">
          <RefreshCw className={`size-3.5 ${loading ? "animate-spin" : ""}`} />
          刷新实时状态
        </Button>
      </div>

      {error && (
        <div className="rounded-lg border border-destructive/40 bg-destructive/10 px-4 py-2 text-sm text-destructive">
          {error}
        </div>
      )}

      <div className="grid gap-4 sm:grid-cols-4">
        <Card><CardContent className="flex items-center gap-3 p-4"><div className="flex size-10 items-center justify-center rounded-xl bg-green-100 dark:bg-green-950"><Wifi className="size-5 text-green-600" /></div><div><p className="text-xl font-bold">{stats.uniqueUsers}</p><p className="text-xs text-muted-foreground">参与学生数</p></div></CardContent></Card>
        <Card><CardContent className="flex items-center gap-3 p-4"><div className="flex size-10 items-center justify-center rounded-xl bg-blue-100 dark:bg-blue-950"><Activity className="size-5 text-blue-600" /></div><div><p className="text-xl font-bold">{stats.activeRuns}</p><p className="text-xs text-muted-foreground">进行中实验</p></div></CardContent></Card>
        <Card><CardContent className="flex items-center gap-3 p-4"><div className="flex size-10 items-center justify-center rounded-xl bg-orange-100 dark:bg-orange-950"><Clock className="size-5 text-orange-600" /></div><div><p className="text-xl font-bold">{stats.pendingStart}</p><p className="text-xs text-muted-foreground">排队待启动</p></div></CardContent></Card>
        <Card><CardContent className="flex items-center gap-3 p-4"><div className="flex size-10 items-center justify-center rounded-xl bg-red-100 dark:bg-red-950"><AlertTriangle className="size-5 text-red-600" /></div><div><p className="text-xl font-bold">{stats.failedCount}</p><p className="text-xs text-muted-foreground">异常作业</p></div></CardContent></Card>
      </div>

      <div className="grid gap-5 lg:grid-cols-2">
        <Card>
          <CardHeader className="flex flex-row items-center justify-between pb-3">
            <CardTitle className="flex items-center gap-2 text-base">
              <Users className="size-4 text-primary" />
              最近学生实验会话
            </CardTitle>
            <Badge variant="secondary" className="text-[11px]">共 {submissions.length} 条</Badge>
          </CardHeader>
          <CardContent>
            {loading ? (
              <p className="py-4 text-center text-xs text-muted-foreground">加载中…</p>
            ) : submissions.length === 0 ? (
              <p className="py-4 text-center text-xs text-muted-foreground">暂无实验会话记录。</p>
            ) : (
              <div className="space-y-2">
                {submissions.slice(0, 8).map((s) => (
                  <div key={s.id} className="flex items-center gap-3 rounded-lg border p-2.5">
                    <div
                      className={`size-2 shrink-0 rounded-full ${
                        s.jobStatus === "FAILED"
                          ? "bg-red-500"
                          : s.status === "GRADED"
                            ? "bg-blue-500"
                            : "bg-emerald-500"
                      }`}
                    />
                    <div className="flex-1">
                      <p className="text-sm font-medium">
                        学生 <span className="font-mono text-xs">{s.userId.slice(0, 8)}</span>
                      </p>
                      <p className="text-xs text-muted-foreground">
                        {templateMap.get(s.templateId)?.title || s.templateId}
                      </p>
                    </div>
                    <Badge variant="outline" className="text-[10px]">
                      {s.jobStatus || s.status}
                    </Badge>
                  </div>
                ))}
              </div>
            )}
          </CardContent>
        </Card>

        <Card>
          <CardHeader className="pb-3">
            <CardTitle className="flex items-center gap-2 text-base">
              <AlertTriangle className="size-4 text-red-500" />
              课堂异常与算力巡检
            </CardTitle>
          </CardHeader>
          <CardContent>
            <div className="space-y-2">
              {alerts.map((a, i) => (
                <div key={i} className="flex items-start gap-3 rounded-lg border p-2.5">
                  <div
                    className={`mt-1 size-2 shrink-0 rounded-full ${
                      a.type === "error" ? "bg-red-500" : a.type === "warning" ? "bg-yellow-500" : "bg-blue-500"
                    }`}
                  />
                  <div className="flex-1">
                    <p className="text-sm">{a.msg}</p>
                    <p className="text-xs text-muted-foreground">{a.time}</p>
                  </div>
                </div>
              ))}
            </div>
          </CardContent>
        </Card>
      </div>

      <Card>
        <CardHeader className="pb-3">
          <CardTitle className="flex items-center gap-2 text-base">
            <Activity className="size-4 text-primary" />
            学情实时汇总
          </CardTitle>
        </CardHeader>
        <CardContent>
          <div className="grid gap-4 sm:grid-cols-3">
            <div className="rounded-xl border p-4 text-center">
              <p className="text-2xl font-bold text-green-600">{stats.completionRate}%</p>
              <p className="text-xs text-muted-foreground">实验提交完成率</p>
            </div>
            <div className="rounded-xl border p-4 text-center">
              <p className="text-2xl font-bold text-blue-600">{stats.avgScore}</p>
              <p className="text-xs text-muted-foreground">已批改平均分</p>
            </div>
            <div className="rounded-xl border p-4 text-center">
              <p className="text-2xl font-bold text-purple-600">{templates.length}</p>
              <p className="text-xs text-muted-foreground">开放实验项目数</p>
            </div>
          </div>
        </CardContent>
      </Card>
    </div>
  );
}
