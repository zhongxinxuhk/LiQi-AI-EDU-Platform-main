"use client";

import { useCallback, useEffect, useState } from "react";
import { useTranslations } from "@/lib/static-translations";
import Link from "next/link";
import {
  AlertTriangle,
  BookOpen,
  CheckCircle2,
  ChevronRight,
  ClipboardList,
  FlaskConical,
  RefreshCw,
  TrendingUp,
  Users,
} from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";

interface TeacherDashboardData {
  updatedAt: string;
  sources: { academic: boolean; lab: boolean };
  stats: {
    activeClasses: number;
    activeExperiments: number;
    totalTemplates: number;
    totalStudents: number;
    pendingGradingCount: number;
    gradedCount: number;
    avgCompletion: number;
    passRate: number;
  };
  gradingTasks: Array<{
    submissionId: string;
    templateId: string;
    course: string;
    task: string;
    studentId: string;
    submittedAt: string;
    status: string;
  }>;
  alerts: Array<{ studentId: string; reason: string; severity: "high" | "medium" }>;
  courses: Array<{ id: string; title: string; code: string; students: number; status: string }>;
  templates: Array<{
    id: string;
    code: string;
    title: string;
    courseCode: string;
    cpuCores: number;
    memoryMb: number;
    gpuCount: number;
    enabled: boolean;
  }>;
}

export default function TeacherDashboardClient() {
  const t = useTranslations("Teacher.dashboard");
  const [data, setData] = useState<TeacherDashboardData | null>(null);
  const [loading, setLoading] = useState(true);
  const [evaluatingId, setEvaluatingId] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const res = await fetch("/api/dashboard/teacher", { cache: "no-store" });
      if (res.ok) {
        setData((await res.json()) as TeacherDashboardData);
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

  const handleAutoEvaluate = async (submissionId: string) => {
    setEvaluatingId(submissionId);
    setNotice(null);
    try {
      const res = await fetch(`/api/labs/submissions/${encodeURIComponent(submissionId)}/evaluate`, {
        method: "POST",
      });
      const json = await res.json();
      if (!res.ok) {
        throw new Error(json?.message || "自动评测失败");
      }
      setNotice(`自动评测完成：得分 ${json.score} / ${json.maxScore}`);
      await load();
    } catch (e) {
      setNotice(e instanceof Error ? e.message : "自动评测失败");
    } finally {
      setEvaluatingId(null);
    }
  };

  const stats = [
    {
      icon: BookOpen,
      label: t("activeCourses"),
      value: data ? String(data.stats.activeClasses) : "--",
      sub: "真实在册班级",
      tone: "text-sky-600",
    },
    {
      icon: FlaskConical,
      label: t("activeExperiments"),
      value: data ? String(data.stats.activeExperiments) : "--",
      sub: data ? `总模板 ${data.stats.totalTemplates}` : "实验模板",
      tone: "text-emerald-600",
    },
    {
      icon: Users,
      label: t("totalStudents"),
      value: data ? String(data.stats.totalStudents) : "--",
      sub: "班级成员汇总",
      tone: "text-violet-600",
    },
    {
      icon: TrendingUp,
      label: t("avgCompletion"),
      value: data ? `${data.stats.avgCompletion}%` : "--",
      sub: data ? `评测通过率 ${data.stats.passRate}%` : "实时统计",
      tone: "text-amber-600",
    },
  ];

  return (
    <div className="console-page space-y-5">
      <section className="console-hero console-hero-grid">
        <div className="flex flex-col gap-4 lg:flex-row lg:items-center lg:justify-between">
          <div>
            <h1 className="text-2xl font-semibold tracking-tight">教学工作台</h1>
            <p className="mt-1 text-sm text-muted-foreground">
              课程、实验与批改概览
            </p>
          </div>
          <div className="flex flex-col items-end gap-2">
            <div className="grid min-w-[300px] grid-cols-3 gap-2">
              {[
                ["待批改", data ? String(data.stats.pendingGradingCount) : "--"],
                ["已评阅", data ? String(data.stats.gradedCount) : "--"],
                ["学情预警", data ? String(data.alerts.length) : "--"],
              ].map(([label, value]) => (
                <div key={label} className="rounded-xl border border-border/70 bg-background/50 px-3 py-2 text-center">
                  <p className="text-sm font-semibold">{value}</p>
                  <p className="text-[11px] text-muted-foreground">{label}</p>
                </div>
              ))}
            </div>
            <Button variant="outline" size="sm" onClick={() => void load()} disabled={loading} className="gap-1.5">
              <RefreshCw className={`size-3.5 ${loading ? "animate-spin" : ""}`} />
              刷新工作台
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

      <section className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
        {stats.map((stat) => (
          <div key={stat.label} className="console-metric">
            <div className="flex items-start justify-between gap-3">
              <span className={`console-icon-tile ${stat.tone}`}>
                <stat.icon className="size-5" />
              </span>
              <Badge variant="outline">{stat.sub}</Badge>
            </div>
            <div className="mt-4">
              <p className="text-2xl font-semibold tracking-tight">{stat.value}</p>
              <p className="mt-1 text-xs text-muted-foreground">{stat.label}</p>
            </div>
          </div>
        ))}
      </section>

      <section className="grid gap-4 xl:grid-cols-2">
        <div className="console-panel">
          <PanelHeader icon={ClipboardList} title={t("pendingGrading")} href="/teacher/grading" viewAll={t("viewAll")} />
          <div className="mt-4 space-y-3">
            {(data?.gradingTasks ?? []).length === 0 ? (
              <p className="py-8 text-center text-sm text-muted-foreground">
                {loading ? "正在加载待评测提交…" : "当前暂无待批改的实验提交"}
              </p>
            ) : (
              data!.gradingTasks.map((item) => (
                <div key={item.submissionId} className="console-status-row flex items-center gap-3 p-3">
                  <span className="console-icon-tile text-amber-600">
                    <ClipboardList className="size-4" />
                  </span>
                  <div className="min-w-0 flex-1">
                    <p className="truncate text-sm font-medium">{item.task}</p>
                    <p className="text-xs text-muted-foreground">
                      {item.course} · 学生 {item.studentId.slice(0, 8)}
                    </p>
                  </div>
                  <Button
                    size="sm"
                    variant="secondary"
                    disabled={evaluatingId === item.submissionId}
                    onClick={() => void handleAutoEvaluate(item.submissionId)}
                  >
                    {evaluatingId === item.submissionId ? "评测中…" : "一键自动评测"}
                  </Button>
                </div>
              ))
            )}
          </div>
        </div>

        <div className="console-panel">
          <PanelHeader icon={AlertTriangle} title={t("studentAlerts")} href="/teacher/monitor" viewAll={t("viewAll")} />
          <div className="mt-4 space-y-3">
            {(data?.alerts ?? []).length === 0 ? (
              <p className="py-8 text-center text-sm text-muted-foreground">
                {loading ? "正在计算学情预警…" : "暂无低于及格线的实验成绩预警"}
              </p>
            ) : (
              data!.alerts.map((alert, idx) => (
                <div key={`${alert.studentId}-${idx}`} className="console-status-row flex items-center gap-3 p-3">
                  <span
                    className={`size-2.5 shrink-0 rounded-full ${
                      alert.severity === "high" ? "bg-red-500" : "bg-amber-500"
                    }`}
                  />
                  <div className="min-w-0 flex-1">
                    <p className="text-sm font-medium">学生 {alert.studentId.slice(0, 8)}</p>
                    <p className="text-xs text-muted-foreground">{alert.reason}</p>
                  </div>
                </div>
              ))
            )}
          </div>
        </div>
      </section>

      <section className="grid gap-4 xl:grid-cols-2">
        <div className="console-panel">
          <PanelHeader icon={BookOpen} title={t("recentCourses")} href="/teacher/courses" viewAll={t("viewAll")} />
          <div className="mt-4 grid gap-3 md:grid-cols-2">
            {(data?.courses ?? []).length === 0 ? (
              <p className="col-span-2 py-8 text-center text-sm text-muted-foreground">暂无在册教学班级</p>
            ) : (
              data!.courses.map((course) => (
                <div key={course.id} className="console-module-card">
                  <div className="flex items-start justify-between gap-3">
                    <div className="min-w-0">
                      <p className="truncate text-sm font-semibold">{course.title}</p>
                      <p className="mt-1 text-xs text-muted-foreground">
                        {course.code || "班级"} · {course.students} 人
                      </p>
                    </div>
                    <Badge variant="default" className="text-[10px]">
                      {course.status}
                    </Badge>
                  </div>
                </div>
              ))
            )}
          </div>
        </div>

        <div className="console-panel">
          <PanelHeader icon={FlaskConical} title="已发布实验模板" href="/teacher/experiments" viewAll={t("viewAll")} />
          <div className="mt-4 space-y-2.5">
            {(data?.templates ?? []).length === 0 ? (
              <p className="py-8 text-center text-sm text-muted-foreground">暂无实验模板（可确认 lqedu-lab 已启动）</p>
            ) : (
              data!.templates.map((tpl) => (
                <div key={tpl.id} className="console-status-row flex items-center justify-between gap-3 p-3">
                  <div className="min-w-0">
                    <p className="truncate text-sm font-medium">{tpl.title}</p>
                    <p className="text-xs text-muted-foreground">
                      {tpl.courseCode} · {tpl.cpuCores}C / {Math.round(tpl.memoryMb / 1024)}G
                      {tpl.gpuCount > 0 ? ` / ${tpl.gpuCount} GPU` : ""}
                    </p>
                  </div>
                  <Badge variant={tpl.enabled ? "default" : "secondary"}>{tpl.enabled ? "已发布" : "停用"}</Badge>
                </div>
              ))
            )}
          </div>
        </div>
      </section>
    </div>
  );
}

function PanelHeader({
  icon: Icon,
  title,
  href,
  viewAll,
}: {
  icon: typeof BookOpen;
  title: string;
  href?: string;
  viewAll?: string;
}) {
  const content = (
    <Button variant="ghost" size="sm" className="gap-1">
      {viewAll}
      {href && <ChevronRight className="size-3" />}
    </Button>
  );
  return (
    <div className="flex items-center justify-between gap-3">
      <div className="flex items-center gap-3">
        <span className="console-icon-tile">
          <Icon className="size-4" />
        </span>
        <h2 className="text-base font-semibold">{title}</h2>
      </div>
      {viewAll && (href ? <Link href={href}>{content}</Link> : content)}
    </div>
  );
}
