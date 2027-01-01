"use client";

import { useCallback, useEffect, useState } from "react";
import { useTranslations } from "@/lib/static-translations";
import { Link } from "@/lib/navigation";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { LAB_EXPERIMENTS, type LabType } from "@/lib/student-labs";
import {
  ArrowRight,
  CheckCircle2,
  Clock,
  Code,
  Cpu,
  Database,
  ExternalLink,
  Play,
  RefreshCw,
  Search,
  Send,
  Sparkles,
} from "lucide-react";

interface LiveTemplate {
  id: string;
  code: string;
  title: string;
  courseCode: string;
  version: string;
  description: string;
  imageId: string;
  cpuCores: number;
  memoryMb: number;
  gpuCount: number;
  ttlMinutes: number;
  starterCode: string;
  enabled: boolean;
}

interface LiveSubmission {
  id: string;
  templateId: string;
  jobId: string | null;
  jobStatus: string | null;
  workspaceUrl: string | null;
  codeContent: string | null;
  status: string;
  score: number | null;
  maxScore: number;
  feedback: string | null;
  createdAt: string;
}

const FILTERS: { key: string; value: LabType | "all" }[] = [
  { key: "lab.filter.all", value: "all" },
  { key: "lab.filter.coding", value: "coding" },
  { key: "lab.filter.training", value: "training" },
  { key: "lab.filter.data", value: "data" },
];

const TYPE_ICON: Record<LabType, React.ElementType> = {
  coding: Code,
  training: Cpu,
  data: Database,
};

export default function LabContent() {
  const t = useTranslations("Student");
  const [search, setSearch] = useState("");
  const [filter, setFilter] = useState<LabType | "all">("all");
  const [templates, setTemplates] = useState<LiveTemplate[]>([]);
  const [submissions, setSubmissions] = useState<LiveSubmission[]>([]);
  const [liveMode, setLiveMode] = useState(false);
  const [loading, setLoading] = useState(true);
  const [busyId, setBusyId] = useState<string | null>(null);
  const [activeSubmission, setActiveSubmission] = useState<LiveSubmission | null>(null);
  const [codeDraft, setCodeDraft] = useState("");
  const [reportDraft, setReportDraft] = useState("");
  const [notice, setNotice] = useState<string | null>(null);

  const loadLive = useCallback(async () => {
    setLoading(true);
    try {
      const [tplRes, subRes] = await Promise.all([
        fetch("/api/labs/templates?enabledOnly=true", { cache: "no-store" }),
        fetch("/api/labs/submissions?limit=30", { cache: "no-store" }),
      ]);
      if (tplRes.ok) {
        const tplList = (await tplRes.json()) as LiveTemplate[];
        setTemplates(Array.isArray(tplList) ? tplList : []);
        setLiveMode(true);
      } else {
        setLiveMode(false);
      }
      if (subRes.ok) {
        const subList = (await subRes.json()) as LiveSubmission[];
        setSubmissions(Array.isArray(subList) ? subList : []);
      }
    } catch {
      setLiveMode(false);
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    const timer = setTimeout(() => {
      void loadLive();
    }, 0);
    return () => clearTimeout(timer);
  }, [loadLive]);

  const handleStart = async (tpl: LiveTemplate) => {
    setBusyId(tpl.id);
    setNotice(null);
    try {
      const res = await fetch(`/api/labs/templates/${encodeURIComponent(tpl.id)}/start`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({}),
      });
      const json = await res.json();
      if (!res.ok) throw new Error(json?.message || "启动失败");
      const sub = json.submission as LiveSubmission;
      setActiveSubmission(sub);
      setCodeDraft(tpl.starterCode || "");
      setReportDraft("已完成实验核心步骤并验证输出。");
      setNotice(`实验《${tpl.title}》已异步入队调度（Job 状态：${sub.jobStatus ?? "QUEUED"}）`);
      await loadLive();
    } catch (e) {
      setNotice(e instanceof Error ? e.message : "启动实验失败");
    } finally {
      setBusyId(null);
    }
  };

  const handleSyncWorkspace = async (submissionId: string) => {
    setBusyId(submissionId);
    setNotice(null);
    try {
      const res = await fetch(`/api/labs/submissions/${encodeURIComponent(submissionId)}?syncJob=true`, {
        cache: "no-store",
      });
      const json = await res.json();
      if (!res.ok) throw new Error(json?.message || "同步工作区状态失败");
      const updated = json as LiveSubmission;
      setActiveSubmission(updated);
      setNotice(
        updated.workspaceUrl
          ? `工作区已就绪（状态：${updated.jobStatus ?? "RUNNING"}），可直接打开。`
          : `已同步调度状态：${updated.jobStatus ?? updated.status}`
      );
      await loadLive();
    } catch (e) {
      setNotice(e instanceof Error ? e.message : "同步工作区状态失败");
    } finally {
      setBusyId(null);
    }
  };

  const handleSubmitAndEvaluate = async () => {
    if (!activeSubmission) return;
    setBusyId(activeSubmission.id);
    setNotice(null);
    try {
      const subRes = await fetch(`/api/labs/submissions/${encodeURIComponent(activeSubmission.id)}/submit`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ codeContent: codeDraft, reportSummary: reportDraft }),
      });
      const subJson = await subRes.json();
      if (!subRes.ok) throw new Error(subJson?.message || "提交代码失败");

      const evalRes = await fetch(`/api/labs/submissions/${encodeURIComponent(activeSubmission.id)}/evaluate`, {
        method: "POST",
      });
      const evalJson = await evalRes.json();
      if (!evalRes.ok) throw new Error(evalJson?.message || "自动评测失败");

      setActiveSubmission(evalJson.submission as LiveSubmission);
      setNotice(`提交并自动评测完成：得分 ${evalJson.score} / ${evalJson.maxScore}`);
      await loadLive();
    } catch (e) {
      setNotice(e instanceof Error ? e.message : "提交评测失败");
    } finally {
      setBusyId(null);
    }
  };

  const filteredLive = templates.filter((tpl) => {
    const q = search.trim().toLowerCase();
    const matchQ = !q || tpl.title.toLowerCase().includes(q) || tpl.courseCode.toLowerCase().includes(q);
    if (!matchQ) return false;
    if (filter === "all") return true;
    if (filter === "training") return tpl.gpuCount > 0;
    if (filter === "coding") return tpl.gpuCount === 0;
    return true;
  });

  const filteredFallback = LAB_EXPERIMENTS.filter((exp) => {
    const matchSearch = exp.name.toLowerCase().includes(search.toLowerCase());
    const matchFilter = filter === "all" || exp.type === filter;
    return matchSearch && matchFilter;
  });

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <h1 className="text-2xl font-semibold tracking-tight">{t("lab.title")}</h1>
          {!liveMode && (
            <p className="mt-1 text-xs text-muted-foreground">离线目录模式</p>
          )}
        </div>
        <Button variant="outline" size="sm" onClick={() => void loadLive()} disabled={loading} className="gap-1.5">
          <RefreshCw className={`size-3.5 ${loading ? "animate-spin" : ""}`} />
          同步实验目录
        </Button>
      </div>

      {notice && (
        <div className="flex items-center gap-2 rounded-xl border border-emerald-500/40 bg-emerald-500/10 px-4 py-2.5 text-sm text-emerald-700 dark:text-emerald-300">
          <CheckCircle2 className="size-4 shrink-0" />
          <span>{notice}</span>
        </div>
      )}

      {activeSubmission && (
        <Card className="border-primary/40">
          <CardHeader className="flex flex-row items-center justify-between gap-3 pb-3">
            <div>
              <CardTitle className="flex items-center gap-2 text-base">
                <Sparkles className="size-4 text-primary" />
                当前实验提交与自动评测面板
              </CardTitle>
              <p className="mt-1 text-xs text-muted-foreground">
                提交单 {activeSubmission.id} · 状态 {activeSubmission.status}
                {activeSubmission.score != null ? ` · 得分 ${activeSubmission.score}/${activeSubmission.maxScore}` : ""}
              </p>
            </div>
            <div className="flex items-center gap-2">
              <Button
                variant="outline"
                size="sm"
                disabled={busyId === activeSubmission.id}
                onClick={() => void handleSyncWorkspace(activeSubmission.id)}
                className="gap-1.5"
              >
                <RefreshCw className={`size-3.5 ${busyId === activeSubmission.id ? "animate-spin" : ""}`} />
                同步工作区
              </Button>
              {activeSubmission.workspaceUrl && (
                <a
                  href={activeSubmission.workspaceUrl}
                  target="_blank"
                  rel="noreferrer"
                  className="inline-flex h-8 items-center gap-1 rounded-md bg-primary px-3 text-xs font-medium text-primary-foreground hover:opacity-90"
                >
                  <ExternalLink className="size-3.5" />
                  打开工作区
                </a>
              )}
              <Button variant="ghost" size="sm" onClick={() => setActiveSubmission(null)}>
                收起
              </Button>
            </div>
          </CardHeader>
          <CardContent className="space-y-3">
            <textarea
              value={codeDraft}
              onChange={(e) => setCodeDraft(e.target.value)}
              rows={6}
              placeholder="输入实验代码（提交后将自动匹配模板评测用例关键词并计分）"
              className="w-full rounded-lg border bg-background p-3 font-mono text-xs"
            />
            <div className="flex flex-col gap-2 sm:flex-row">
              <Input
                value={reportDraft}
                onChange={(e) => setReportDraft(e.target.value)}
                placeholder="实验小结说明"
                className="flex-1"
              />
              <Button
                onClick={() => void handleSubmitAndEvaluate()}
                disabled={busyId === activeSubmission.id}
                className="gap-1.5"
              >
                <Send className="size-3.5" />
                {busyId === activeSubmission.id ? "提交评测中…" : "提交代码并自动评测"}
              </Button>
            </div>
          </CardContent>
        </Card>
      )}

      <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
        <div className="relative w-full max-w-sm">
          <Search className="absolute left-2.5 top-1/2 size-4 -translate-y-1/2 text-muted-foreground" />
          <Input
            placeholder={t("lab.searchPlaceholder")}
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            className="pl-8"
          />
        </div>
        <div className="flex gap-2">
          {FILTERS.map((f) => (
            <Button
              key={f.value}
              variant={filter === f.value ? "default" : "outline"}
              size="sm"
              onClick={() => setFilter(f.value)}
            >
              {t(f.key)}
            </Button>
          ))}
        </div>
      </div>

      {liveMode ? (
        <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-3">
          {filteredLive.map((tpl) => {
            const latestSub = submissions.find((s) => s.templateId === tpl.id);
            return (
              <Card key={tpl.id} className="card-hover-glow flex flex-col justify-between transition-all hover:-translate-y-0.5 hover:shadow-md">
                <CardHeader className="pb-2">
                  <div className="flex items-start justify-between gap-2">
                    <Badge variant="outline">{tpl.courseCode}</Badge>
                    <Badge variant={latestSub?.score != null ? "default" : "secondary"}>
                      {latestSub?.score != null
                        ? `${latestSub.score}/${latestSub.maxScore} 分`
                        : latestSub
                          ? latestSub.status
                          : "可启动"}
                    </Badge>
                  </div>
                  <CardTitle className="mt-2 text-base">{tpl.title}</CardTitle>
                </CardHeader>
                <CardContent className="space-y-4">
                  <p className="line-clamp-2 text-xs text-muted-foreground">{tpl.description}</p>
                  <div className="flex flex-wrap items-center gap-2 text-xs text-muted-foreground">
                    <span className="inline-flex items-center gap-1">
                      <Cpu className="size-3.5" />
                      {tpl.cpuCores}C / {Math.round(tpl.memoryMb / 1024)}G{tpl.gpuCount > 0 ? ` / ${tpl.gpuCount} GPU` : ""}
                    </span>
                    <span className="inline-flex items-center gap-1">
                      <Clock className="size-3.5" />
                      {tpl.ttlMinutes} 分钟
                    </span>
                  </div>
                  <div className="flex items-center gap-2">
                    <Button
                      size="sm"
                      className="flex-1 gap-1.5"
                      disabled={busyId === tpl.id}
                      onClick={() => void handleStart(tpl)}
                    >
                      <Play className="size-3.5" />
                      {busyId === tpl.id ? "启动中…" : "启动实验"}
                    </Button>
                    {latestSub && (
                      <Button
                        size="sm"
                        variant="outline"
                        onClick={() => {
                          setActiveSubmission(latestSub);
                          setCodeDraft(latestSub.codeContent || tpl.starterCode || "");
                        }}
                      >
                        提交/评测
                      </Button>
                    )}
                  </div>
                </CardContent>
              </Card>
            );
          })}
        </div>
      ) : (
        <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-3">
          {filteredFallback.map((exp) => {
            const TypeIcon = TYPE_ICON[exp.type];
            return (
              <Card key={exp.id} className="card-hover-glow group transition-all hover:-translate-y-0.5 hover:shadow-md">
                <CardHeader className="flex flex-row items-start justify-between gap-2 pb-2">
                  <div className="flex items-center gap-2.5">
                    <div className="flex size-9 shrink-0 items-center justify-center rounded-lg bg-primary/10">
                      <TypeIcon className="size-4.5 text-primary" />
                    </div>
                    <CardTitle className="text-sm font-medium leading-snug">{exp.name}</CardTitle>
                  </div>
                  <Badge variant="secondary">{exp.course}</Badge>
                </CardHeader>
                <CardContent className="space-y-3">
                  <p className="line-clamp-2 text-xs text-muted-foreground">{exp.summary}</p>
                  <div className="flex items-center justify-between text-xs text-muted-foreground">
                    <span>{exp.environment}</span>
                    <Link href={`/student/lab/${exp.id}`} className="inline-flex items-center gap-1 text-primary hover:underline">
                      进入详情
                      <ArrowRight className="size-3" />
                    </Link>
                  </div>
                </CardContent>
              </Card>
            );
          })}
        </div>
      )}
    </div>
  );
}
