"use client";

import { useCallback, useEffect, useState } from "react";
import Link from "next/link";
import { useTranslations } from "@/lib/static-translations";
import {
  BookOpen,
  Brain,
  Calendar,
  CheckCircle2,
  ChevronRight,
  ClipboardCheck,
  FileText,
  FlaskConical,
  PlayCircle,
  RefreshCw,
  Trophy,
} from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";

interface StudentDashboardData {
  updatedAt: string;
  userId: string;
  sources: { lab: boolean; academic: boolean };
  summary: {
    availableLabs: number;
    inProgressLabs: number;
    completedLabs: number;
    classCount: number;
    avgScore: number | null;
  };
  templates: Array<{
    id: string;
    code: string;
    title: string;
    courseCode: string;
    description: string;
    cpuCores: number;
    memoryMb: number;
    gpuCount: number;
  }>;
  submissions: Array<{
    id: string;
    templateId: string;
    templateTitle: string;
    courseCode: string;
    jobStatus: string | null;
    workspaceUrl: string | null;
    status: string;
    score: number | null;
    maxScore: number;
    createdAt: string;
  }>;
  classes: Array<{ id: string; name: string; code?: string; studentCount?: number }>;
}

export default function StudentDashboardClient() {
  const t = useTranslations("Student");
  const [data, setData] = useState<StudentDashboardData | null>(null);
  const [loading, setLoading] = useState(true);
  const [startingId, setStartingId] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const res = await fetch("/api/dashboard/student", { cache: "no-store" });
      if (res.ok) {
        setData((await res.json()) as StudentDashboardData);
      }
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

  const handleStartLab = async (templateId: string, title: string) => {
    setStartingId(templateId);
    setNotice(null);
    try {
      const res = await fetch(`/api/labs/templates/${encodeURIComponent(templateId)}/start`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({}),
      });
      const json = await res.json();
      if (!res.ok) {
        throw new Error(json?.message || "启动实验环境失败");
      }
      setNotice(`实验《${title}》已提交调度（提交单 ${String(json?.submission?.id ?? "").slice(0, 8)}）`);
      await load();
    } catch (e) {
      setNotice(e instanceof Error ? e.message : "启动实验失败");
    } finally {
      setStartingId(null);
    }
  };

  const quickApps = [
    { icon: BookOpen, labelKey: "dashboard.quick.courses", value: `${data?.summary.classCount ?? 0} 个班级`, href: "/student/courses" },
    { icon: FlaskConical, labelKey: "dashboard.quick.lab", value: `${data?.summary.availableLabs ?? 0} 个实验`, href: "/student/lab" },
    { icon: Brain, labelKey: "dashboard.quick.ai", value: "AI 助手", href: "/student/ai" },
    { icon: ClipboardCheck, labelKey: "dashboard.quick.exam", value: `${data?.summary.completedLabs ?? 0} 已评阅`, href: "/student/exam" },
    { icon: Trophy, labelKey: "dashboard.quick.competition", value: "竞赛中心", href: "/student/competition" },
    { icon: Calendar, labelKey: "dashboard.quick.schedule", value: "我的课表", href: "/student/schedule" },
  ] as const;

  return (
    <div className="console-page space-y-5">
      <section className="console-hero console-hero-grid">
        <div className="flex flex-col gap-5 xl:flex-row xl:items-center xl:justify-between">
          <div>
            <h1 className="text-2xl font-semibold tracking-tight">学习控制台</h1>
            <p className="mt-1 text-sm text-muted-foreground">
              实验、课程与成绩概览
            </p>
          </div>
          <div className="flex flex-col items-end gap-2">
            <div className="grid gap-2 sm:grid-cols-3">
              {[
                ["可选实验", data ? String(data.summary.availableLabs) : "--"],
                ["进行中", data ? String(data.summary.inProgressLabs) : "--"],
                ["平均分", data?.summary.avgScore != null ? `${data.summary.avgScore} 分` : "--"],
              ].map(([label, value]) => (
                <div key={label} className="rounded-xl border border-border/70 bg-background/50 px-4 py-3 text-center">
                  <p className="text-lg font-semibold">{value}</p>
                  <p className="text-[11px] text-muted-foreground">{label}</p>
                </div>
              ))}
            </div>
            <Button variant="outline" size="sm" onClick={() => void load()} disabled={loading} className="gap-1.5">
              <RefreshCw className={`size-3.5 ${loading ? "animate-spin" : ""}`} />
              刷新数据
            </Button>
          </div>
        </div>
      </section>

      {notice && (
        <div className="flex items-center gap-2 rounded-xl border border-emerald-500/40 bg-emerald-500/10 px-4 py-2.5 text-sm text-emerald-700 dark:text-emerald-300">
          <CheckCircle2 className="size-4 shrink-0" />
          <span>{notice}</span>
        </div>
      )}

      <section className="grid gap-4 sm:grid-cols-2 xl:grid-cols-6">
        {quickApps.map((app) => (
          <Link
            key={app.labelKey}
            href={app.href}
            className="console-module-card group text-left transition-transform hover:-translate-y-0.5"
          >
            <div className="flex items-start justify-between gap-3">
              <span className="console-icon-tile">
                <app.icon className="size-5" />
              </span>
              <ChevronRight className="size-4 text-muted-foreground transition-transform group-hover:translate-x-1" />
            </div>
            <p className="mt-4 text-sm font-semibold">{t(app.labelKey)}</p>
            <p className="mt-1 text-xs text-muted-foreground">{app.value}</p>
          </Link>
        ))}
      </section>

      <section className="grid gap-4 xl:grid-cols-[1.35fr_0.65fr]">
        <div className="console-panel">
          <PanelHeader icon={FlaskConical} title="可启动实验模板" action={t("dashboard.viewAll")} href="/student/lab" />
          <div className="mt-4 grid gap-3 md:grid-cols-2">
            {(data?.templates ?? []).length === 0 ? (
              <p className="col-span-2 py-8 text-center text-sm text-muted-foreground">
                {loading ? "正在加载实验模板…" : "暂无可用实验模板（请确认 lqedu-lab 服务已启动）"}
              </p>
            ) : (
              data!.templates.map((tpl) => (
                <div key={tpl.id} className="console-module-card flex flex-col justify-between gap-3">
                  <div>
                    <div className="flex items-center justify-between gap-2">
                      <Badge variant="outline">{tpl.courseCode}</Badge>
                      <span className="text-[11px] text-muted-foreground">
                        {tpl.cpuCores}C / {Math.round(tpl.memoryMb / 1024)}G{tpl.gpuCount > 0 ? ` / ${tpl.gpuCount} GPU` : ""}
                      </span>
                    </div>
                    <p className="mt-2 line-clamp-1 text-sm font-semibold">{tpl.title}</p>
                    <p className="mt-1 line-clamp-2 text-xs text-muted-foreground">{tpl.description}</p>
                  </div>
                  <div className="flex items-center justify-between pt-2">
                    <Link href="/student/lab" className="text-xs text-muted-foreground hover:text-primary">
                      前往实验室 →
                    </Link>
                    <Button
                      size="sm"
                      disabled={startingId === tpl.id}
                      onClick={() => void handleStartLab(tpl.id, tpl.title)}
                      className="gap-1.5"
                    >
                      <PlayCircle className="size-3.5" />
                      {startingId === tpl.id ? "启动中…" : "一键启动"}
                    </Button>
                  </div>
                </div>
              ))
            )}
          </div>
        </div>

        <div className="console-panel">
          <PanelHeader icon={FileText} title="我的实验提交与成绩" action="进入实验室" href="/student/lab" />
          <div className="mt-4 space-y-3">
            {(data?.submissions ?? []).length === 0 ? (
              <p className="py-8 text-center text-sm text-muted-foreground">
                {loading ? "正在加载提交记录…" : "暂无实验提交记录，可从左侧启动一个实验开始"}
              </p>
            ) : (
              data!.submissions.slice(0, 6).map((sub) => (
                <div key={sub.id} className="console-status-row flex items-center gap-3 p-3">
                  <div className="min-w-0 flex-1">
                    <p className="line-clamp-1 text-sm font-medium">{sub.templateTitle}</p>
                    <p className="mt-0.5 text-xs text-muted-foreground">
                      作业状态：{sub.jobStatus || "PENDING"} · {new Date(sub.createdAt).toLocaleString("zh-CN")}
                    </p>
                  </div>
                  <Badge variant={sub.status === "GRADED" ? "default" : "secondary"} className="text-[11px]">
                    {sub.score != null ? `${sub.score}/${sub.maxScore}` : sub.status}
                  </Badge>
                </div>
              ))
            )}
          </div>
        </div>
      </section>

      <section className="console-panel">
        <PanelHeader icon={BookOpen} title={t("dashboard.myCourses")} action={t("dashboard.viewAll")} href="/student/courses" />
        <div className="mt-4 grid gap-3 sm:grid-cols-2 xl:grid-cols-3">
          {(data?.classes ?? []).length === 0 ? (
            <p className="col-span-3 py-6 text-center text-sm text-muted-foreground">暂无关联教学班级</p>
          ) : (
            data!.classes.map((cls) => (
              <div key={cls.id} className="console-module-card">
                <p className="text-sm font-semibold">{cls.name}</p>
                <p className="mt-1 text-xs text-muted-foreground">
                  {cls.code || "教学班"} · {cls.studentCount ?? 0} 名成员
                </p>
              </div>
            ))
          )}
        </div>
      </section>
    </div>
  );
}

function PanelHeader({
  icon: Icon,
  title,
  action,
  href,
}: {
  icon: typeof BookOpen;
  title: string;
  action?: string;
  href?: string;
}) {
  return (
    <div className="flex items-center justify-between gap-3">
      <div className="flex items-center gap-3">
        <span className="console-icon-tile">
          <Icon className="size-4" />
        </span>
        <h2 className="text-base font-semibold">{title}</h2>
      </div>
      {action && href && (
        <Link href={href} className="flex items-center gap-1 text-xs text-muted-foreground hover:text-primary">
          {action}
          <ChevronRight className="size-3" />
        </Link>
      )}
    </div>
  );
}
