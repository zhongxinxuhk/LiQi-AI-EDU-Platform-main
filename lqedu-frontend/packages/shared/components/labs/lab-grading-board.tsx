"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import {
  BarChart3,
  CheckCircle,
  Clock,
  Download,
  RefreshCw,
  Search,
  Sparkles,
  TrendingUp,
  Trophy,
} from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Input } from "@/components/ui/input";

interface SubmissionItem {
  id: string;
  templateId: string;
  userId: string;
  jobStatus: string | null;
  codeContent: string | null;
  reportSummary: string | null;
  status: string;
  score: number | null;
  maxScore: number;
  evaluator: string | null;
  feedback: string | null;
  submittedAt: string | null;
  evaluatedAt: string | null;
  createdAt: string;
}

interface TemplateBrief {
  id: string;
  code: string;
  title: string;
  courseCode: string | null;
}

interface LeaderboardItem {
  rank: number;
  userId: string;
  submissionId: string;
  score: number;
  maxScore: number;
  passRatio: number;
  evaluatedAt: string | null;
}

export function LabGradingBoard() {
  const [submissions, setSubmissions] = useState<SubmissionItem[]>([]);
  const [templates, setTemplates] = useState<TemplateBrief[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [search, setSearch] = useState("");
  const [statusFilter, setStatusFilter] = useState<"ALL" | "SUBMITTED" | "GRADED" | "IN_PROGRESS">("ALL");

  // Manual grading state
  const [gradingId, setGradingId] = useState<string | null>(null);
  const [scoreDraft, setScoreDraft] = useState<number>(85);
  const [feedbackDraft, setFeedbackDraft] = useState<string>("");
  const [busyId, setBusyId] = useState<string | null>(null);

  // Batch grading state
  const [selectedIds, setSelectedIds] = useState<string[]>([]);
  const [batchScore, setBatchScore] = useState<number>(90);
  const [batchFeedback, setBatchFeedback] = useState<string>("批量批改通过");
  const [batchBusy, setBatchBusy] = useState(false);

  // Leaderboard state
  const [leaderboardTplId, setLeaderboardTplId] = useState<string>("");
  const [leaderboard, setLeaderboard] = useState<LeaderboardItem[]>([]);
  const [leaderboardLoading, setLeaderboardLoading] = useState(false);

  const loadData = useCallback(async () => {
    await Promise.resolve();
    setLoading(true);
    setError(null);
    try {
      const [subRes, tplRes] = await Promise.all([
        fetch("/api/labs/submissions?limit=200", { cache: "no-store" }),
        fetch("/api/labs/templates", { cache: "no-store" }),
      ]);
      if (!subRes.ok) {
        const body = await subRes.json().catch(() => ({}));
        throw new Error(body?.message || "加载实验提交列表失败");
      }
      const subData = (await subRes.json()) as SubmissionItem[];
      setSubmissions(Array.isArray(subData) ? subData : []);
      if (tplRes.ok) {
        const tplData = (await tplRes.json()) as TemplateBrief[];
        const list = Array.isArray(tplData) ? tplData : [];
        setTemplates(list);
        setLeaderboardTplId((prev) => prev || list[0]?.id || "");
      }
    } catch (e) {
      setError(e instanceof Error ? e.message : "加载成绩数据失败");
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    const timer = setTimeout(() => {
      void loadData();
    }, 0);
    return () => clearTimeout(timer);
  }, [loadData]);

  useEffect(() => {
    if (!leaderboardTplId) return;
    let active = true;
    async function loadBoard() {
      await Promise.resolve();
      setLeaderboardLoading(true);
      try {
        const res = await fetch(`/api/labs/templates/${encodeURIComponent(leaderboardTplId)}/leaderboard?limit=10`, {
          cache: "no-store",
        });
        if (res.ok && active) {
          const data = (await res.json()) as LeaderboardItem[];
          setLeaderboard(Array.isArray(data) ? data : []);
        }
      } catch {
        if (active) setLeaderboard([]);
      } finally {
        if (active) setLeaderboardLoading(false);
      }
    }
    void loadBoard();
    return () => {
      active = false;
    };
  }, [leaderboardTplId]);

  const toggleSelect = (id: string) => {
    setSelectedIds((prev) => (prev.includes(id) ? prev.filter((item) => item !== id) : [...prev, id]));
  };

  const handleBatchGrade = async () => {
    if (selectedIds.length === 0) return;
    setBatchBusy(true);
    setError(null);
    setNotice(null);
    try {
      const res = await fetch("/api/labs/submissions/batch-grade", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          items: selectedIds.map((submissionId) => ({
            submissionId,
            score: Number(batchScore),
            feedback: batchFeedback.trim() || "批量批改完成",
          })),
        }),
      });
      const data = await res.json().catch(() => ({}));
      if (!res.ok) throw new Error(data?.message || "批量评分失败");
      setNotice(`批量评分完成：成功 ${data.gradedCount ?? selectedIds.length} 份`);
      setSelectedIds([]);
      await loadData();
    } catch (e) {
      setError(e instanceof Error ? e.message : "批量评分失败");
    } finally {
      setBatchBusy(false);
    }
  };

  const templateMap = useMemo(() => {
    const map = new Map<string, TemplateBrief>();
    for (const t of templates) map.set(t.id, t);
    return map;
  }, [templates]);

  const metrics = useMemo(() => {
    const graded = submissions.filter((s) => s.status === "GRADED" && s.score != null);
    const pending = submissions.filter((s) => s.status === "SUBMITTED");
    const avg =
      graded.length > 0
        ? (graded.reduce((acc, s) => acc + (s.score ?? 0), 0) / graded.length).toFixed(1)
        : "-";
    const bands = [
      { label: "0-59", min: 0, max: 59, count: 0, color: "bg-red-500" },
      { label: "60-69", min: 60, max: 69, count: 0, color: "bg-orange-500" },
      { label: "70-79", min: 70, max: 79, count: 0, color: "bg-yellow-500" },
      { label: "80-89", min: 80, max: 89, count: 0, color: "bg-green-500" },
      { label: "90-100", min: 90, max: 100, count: 0, color: "bg-blue-500" },
    ];
    for (const s of graded) {
      const pct = s.maxScore > 0 ? Math.round(((s.score ?? 0) / s.maxScore) * 100) : 0;
      const hit = bands.find((b) => pct >= b.min && pct <= b.max) ?? bands[bands.length - 1];
      hit.count += 1;
    }
    const maxBand = Math.max(1, ...bands.map((b) => b.count));
    return { gradedCount: graded.length, pendingCount: pending.length, avg, bands, maxBand };
  }, [submissions]);

  const filtered = useMemo(() => {
    const q = search.trim().toLowerCase();
    return submissions.filter((s) => {
      if (statusFilter !== "ALL" && s.status !== statusFilter) return false;
      if (!q) return true;
      const tpl = templateMap.get(s.templateId);
      return (
        s.id.toLowerCase().includes(q) ||
        s.userId.toLowerCase().includes(q) ||
        (tpl?.title || "").toLowerCase().includes(q) ||
        (tpl?.code || "").toLowerCase().includes(q)
      );
    });
  }, [submissions, statusFilter, search, templateMap]);

  const handleAutoEvaluate = async (s: SubmissionItem) => {
    setBusyId(s.id);
    setError(null);
    setNotice(null);
    try {
      const res = await fetch(`/api/labs/submissions/${encodeURIComponent(s.id)}/evaluate`, {
        method: "POST",
      });
      const data = await res.json().catch(() => ({}));
      if (!res.ok) throw new Error(data?.message || "自动评测失败");
      setNotice(`自动评测完成：得分 ${data.score}/${data.maxScore}`);
      await loadData();
    } catch (e) {
      setError(e instanceof Error ? e.message : "自动评测失败");
    } finally {
      setBusyId(null);
    }
  };

  const handleManualGrade = async (s: SubmissionItem) => {
    setBusyId(s.id);
    setError(null);
    setNotice(null);
    try {
      const res = await fetch(`/api/labs/submissions/${encodeURIComponent(s.id)}/grade`, {
        method: "PUT",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ score: Number(scoreDraft), feedback: feedbackDraft }),
      });
      const data = await res.json().catch(() => ({}));
      if (!res.ok) throw new Error(data?.message || "人工评分失败");
      setNotice(`已完成批改：${data.score}/${data.maxScore}`);
      setGradingId(null);
      await loadData();
    } catch (e) {
      setError(e instanceof Error ? e.message : "人工评分失败");
    } finally {
      setBusyId(null);
    }
  };

  const handleExportCsv = () => {
    const header = "submissionId,templateTitle,userId,status,score,maxScore,evaluator,feedback\n";
    const rows = filtered.map((s) => {
      const tpl = templateMap.get(s.templateId);
      const esc = (v: string | number | null | undefined) =>
        `"${String(v ?? "").replace(/"/g, '""')}"`;
      return [
        esc(s.id),
        esc(tpl?.title || s.templateId),
        esc(s.userId),
        esc(s.status),
        esc(s.score ?? ""),
        esc(s.maxScore),
        esc(s.evaluator ?? ""),
        esc(s.feedback ?? ""),
      ].join(",");
    });
    const blob = new Blob(["\uFEFF" + header + rows.join("\n")], { type: "text/csv;charset=utf-8;" });
    const url = URL.createObjectURL(blob);
    const a = document.createElement("a");
    a.href = url;
    a.download = `lqedu-lab-grades-${new Date().toISOString().slice(0, 10)}.csv`;
    a.click();
    URL.revokeObjectURL(url);
  };

  return (
    <div className="mx-auto max-w-6xl space-y-5">
      <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h1 className="text-2xl font-bold">成绩批改与评测统计</h1>
          <p className="text-sm text-muted-foreground">实时对接实验提交记录，支持一键自动评测、人工复核打分与 CSV 导出</p>
        </div>
        <div className="flex items-center gap-2">
          <Button variant="outline" size="sm" onClick={() => void loadData()} disabled={loading} className="gap-1.5">
            <RefreshCw className={`size-3.5 ${loading ? "animate-spin" : ""}`} />
            刷新
          </Button>
          <Button variant="outline" size="sm" onClick={handleExportCsv} disabled={filtered.length === 0} className="gap-1.5">
            <Download className="size-4" />
            导出成绩 CSV
          </Button>
        </div>
      </div>

      {notice && (
        <div className="rounded-lg border border-emerald-500/40 bg-emerald-500/10 px-4 py-2 text-sm text-emerald-700 dark:text-emerald-300">
          {notice}
        </div>
      )}
      {error && (
        <div className="rounded-lg border border-destructive/40 bg-destructive/10 px-4 py-2 text-sm text-destructive">
          {error}
        </div>
      )}

      <div className="grid gap-4 sm:grid-cols-3">
        <Card>
          <CardContent className="flex items-center gap-4 p-4">
            <div className="flex size-11 items-center justify-center rounded-xl bg-green-100 dark:bg-green-950">
              <CheckCircle className="size-5 text-green-600" />
            </div>
            <div>
              <p className="text-2xl font-bold">{metrics.gradedCount}</p>
              <p className="text-xs text-muted-foreground">已批改提交</p>
            </div>
          </CardContent>
        </Card>
        <Card>
          <CardContent className="flex items-center gap-4 p-4">
            <div className="flex size-11 items-center justify-center rounded-xl bg-orange-100 dark:bg-orange-950">
              <Clock className="size-5 text-orange-600" />
            </div>
            <div>
              <p className="text-2xl font-bold">{metrics.pendingCount}</p>
              <p className="text-xs text-muted-foreground">待批改提交</p>
            </div>
          </CardContent>
        </Card>
        <Card>
          <CardContent className="flex items-center gap-4 p-4">
            <div className="flex size-11 items-center justify-center rounded-xl bg-blue-100 dark:bg-blue-950">
              <TrendingUp className="size-5 text-blue-600" />
            </div>
            <div>
              <p className="text-2xl font-bold">{metrics.avg}</p>
              <p className="text-xs text-muted-foreground">已批改平均分</p>
            </div>
          </CardContent>
        </Card>
      </div>

      <div className="grid gap-4 lg:grid-cols-2">
        <Card>
          <CardHeader className="flex flex-row items-center justify-between pb-3">
            <CardTitle className="flex items-center gap-2 text-base">
              <BarChart3 className="size-4 text-primary" />
              得分率分布
            </CardTitle>
            <Badge variant="secondary" className="text-[11px]">共 {metrics.gradedCount} 份已评分</Badge>
          </CardHeader>
          <CardContent>
            <div className="flex h-28 items-end gap-3">
              {metrics.bands.map((bar) => (
                <div key={bar.label} className="flex flex-1 flex-col items-center gap-1">
                  <span className="text-xs font-medium">{bar.count}</span>
                  <div
                    className={`w-full rounded-t-md transition-all ${bar.color}`}
                    style={{ height: `${Math.max(4, Math.round((bar.count / metrics.maxBand) * 80))}px` }}
                  />
                  <span className="text-[10px] text-muted-foreground">{bar.label}%</span>
                </div>
              ))}
            </div>
          </CardContent>
        </Card>

        <Card>
          <CardHeader className="flex flex-row items-center justify-between gap-2 pb-3">
            <CardTitle className="flex items-center gap-2 text-base">
              <Trophy className="size-4 text-amber-500" />
              实训成绩排行榜 Top 10
            </CardTitle>
            {templates.length > 0 && (
              <select
                value={leaderboardTplId}
                onChange={(e) => setLeaderboardTplId(e.target.value)}
                className="h-8 max-w-[200px] rounded-md border bg-background px-2 text-xs"
              >
                {templates.map((t) => (
                  <option key={t.id} value={t.id}>
                    {t.title}
                  </option>
                ))}
              </select>
            )}
          </CardHeader>
          <CardContent>
            {leaderboardLoading ? (
              <p className="py-6 text-center text-xs text-muted-foreground">正在加载排行榜…</p>
            ) : leaderboard.length === 0 ? (
              <p className="py-6 text-center text-xs text-muted-foreground">该模板暂无已评分记录。</p>
            ) : (
              <div className="space-y-1.5">
                {leaderboard.slice(0, 5).map((entry) => (
                  <div key={entry.submissionId} className="flex items-center justify-between rounded-md border px-2.5 py-1.5 text-xs">
                    <div className="flex items-center gap-2">
                      <Badge variant={entry.rank <= 3 ? "default" : "outline"} className="h-5 w-5 justify-center p-0 text-[10px]">
                        {entry.rank}
                      </Badge>
                      <span className="font-mono">{entry.userId.slice(0, 8)}</span>
                    </div>
                    <span className="font-semibold">
                      {entry.score}/{entry.maxScore} ({Math.round(entry.passRatio * 100)}%)
                    </span>
                  </div>
                ))}
              </div>
            )}
          </CardContent>
        </Card>
      </div>

      <Card>
        <CardHeader className="flex flex-col gap-3 pb-3 sm:flex-row sm:items-center sm:justify-between">
          <CardTitle className="text-base">实验提交与批改列表</CardTitle>
          <div className="flex flex-wrap items-center gap-2">
            <div className="relative">
              <Search className="absolute left-3 top-1/2 size-3.5 -translate-y-1/2 text-muted-foreground" />
              <Input
                value={search}
                onChange={(e) => setSearch(e.target.value)}
                placeholder="搜索学生 ID / 实验标题…"
                className="h-8 w-52 pl-8 text-xs"
              />
            </div>
            {(["ALL", "SUBMITTED", "GRADED", "IN_PROGRESS"] as const).map((st) => (
              <Button
                key={st}
                size="sm"
                variant={statusFilter === st ? "default" : "outline"}
                className="h-8 text-xs"
                onClick={() => setStatusFilter(st)}
              >
                {st === "ALL" ? "全部" : st === "SUBMITTED" ? "待批改" : st === "GRADED" ? "已批改" : "进行中"}
              </Button>
            ))}
          </div>
        </CardHeader>
        <CardContent>
          {selectedIds.length > 0 && (
            <div className="mb-3 flex flex-wrap items-center gap-2 rounded-lg border border-primary/30 bg-primary/5 p-2.5">
              <Badge variant="default" className="text-xs">已选 {selectedIds.length} 份</Badge>
              <Input
                type="number"
                min={0}
                max={100}
                value={batchScore}
                onChange={(e) => setBatchScore(Number(e.target.value))}
                className="h-8 w-20 text-xs"
              />
              <Input
                value={batchFeedback}
                onChange={(e) => setBatchFeedback(e.target.value)}
                placeholder="统一评语…"
                className="h-8 min-w-[160px] flex-1 text-xs"
              />
              <Button size="sm" className="h-8 text-xs" disabled={batchBusy} onClick={() => void handleBatchGrade()}>
                {batchBusy ? "提交中…" : "批量提交成绩"}
              </Button>
              <Button size="sm" variant="ghost" className="h-8 text-xs" onClick={() => setSelectedIds([])}>
                清空选择
              </Button>
            </div>
          )}
          {loading ? (
            <p className="py-6 text-center text-sm text-muted-foreground">正在加载提交记录…</p>
          ) : filtered.length === 0 ? (
            <p className="py-6 text-center text-sm text-muted-foreground">暂无符合条件的实验提交记录。</p>
          ) : (
            <div className="space-y-3">
              {filtered.map((s) => {
                const tpl = templateMap.get(s.templateId);
                const isGrading = gradingId === s.id;
                return (
                  <div key={s.id} className="space-y-2 rounded-lg border p-3.5">
                    <div className="flex flex-wrap items-center justify-between gap-3">
                      <div className="space-y-0.5">
                        <div className="flex flex-wrap items-center gap-2">
                          <input
                            type="checkbox"
                            checked={selectedIds.includes(s.id)}
                            onChange={() => toggleSelect(s.id)}
                            aria-label={`选择提交 ${s.id}`}
                            className="size-3.5 accent-primary"
                          />
                          <span className="text-sm font-semibold">{tpl?.title || s.templateId}</span>
                          <Badge variant={s.status === "GRADED" ? "default" : "secondary"} className="text-[10px]">
                            {s.status}
                          </Badge>
                          {s.score != null && (
                            <Badge variant="outline" className="text-[10px]">
                              {s.score} / {s.maxScore} 分
                            </Badge>
                          )}
                        </div>
                        <p className="font-mono text-[11px] text-muted-foreground">
                          学生 {s.userId.slice(0, 8)} · 提交单 {s.id.slice(0, 8)}
                          {s.evaluator ? ` · 评分人 ${s.evaluator}` : ""}
                        </p>
                        {s.feedback && (
                          <p className="text-xs text-muted-foreground">评语：{s.feedback}</p>
                        )}
                      </div>
                      <div className="flex items-center gap-2">
                        <Button
                          size="sm"
                          variant="outline"
                          disabled={busyId === s.id || !s.codeContent}
                          onClick={() => void handleAutoEvaluate(s)}
                          className="gap-1 text-xs"
                        >
                          <Sparkles className="size-3.5" />
                          自动评测
                        </Button>
                        <Button
                          size="sm"
                          variant={isGrading ? "secondary" : "default"}
                          onClick={() => {
                            if (isGrading) {
                              setGradingId(null);
                            } else {
                              setGradingId(s.id);
                              setScoreDraft(s.score ?? s.maxScore);
                              setFeedbackDraft(s.feedback || "");
                            }
                          }}
                          className="text-xs"
                        >
                          {isGrading ? "取消" : "人工打分"}
                        </Button>
                      </div>
                    </div>

                    {s.codeContent && (
                      <pre className="max-h-32 overflow-auto rounded bg-muted/60 p-2 font-mono text-[11px]">
                        {s.codeContent}
                      </pre>
                    )}

                    {isGrading && (
                      <div className="flex flex-wrap items-center gap-2 border-t pt-2.5">
                        <Input
                          type="number"
                          min={0}
                          max={s.maxScore}
                          value={scoreDraft}
                          onChange={(e) => setScoreDraft(Number(e.target.value))}
                          className="h-8 w-24 text-xs"
                        />
                        <Input
                          value={feedbackDraft}
                          onChange={(e) => setFeedbackDraft(e.target.value)}
                          placeholder="输入教师评语…"
                          className="h-8 min-w-[200px] flex-1 text-xs"
                        />
                        <Button
                          size="sm"
                          className="h-8 text-xs"
                          disabled={busyId === s.id}
                          onClick={() => void handleManualGrade(s)}
                        >
                          确认提交成绩
                        </Button>
                      </div>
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
