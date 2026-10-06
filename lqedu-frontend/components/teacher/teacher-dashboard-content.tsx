"use client";

import { useCallback, useEffect, useState } from "react";
import Link from "next/link";
import { getTranslations } from "@/lib/static-translations";
import {
  AlertTriangle,
  BarChart3,
  BookOpen,
  ChevronRight,
  ClipboardList,
  Info,
  RefreshCw,
  TrendingUp,
  Users,
} from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";

/**
 * 教师教学工作台（真实数据）。
 *
 * <p>对应方案文档 §4.1 A 类「教师·教学工作台」：接线后端新增聚合接口
 * {@code GET /api/admin/teachers/{teacherId}/dashboard}；BFF
 * {@code /api/teacher/dashboard} 不接收前端传入的教师 ID，而是强制取
 * 当前会话 userId，从根上消除横向越权。
 *
 * <p>与原写死版本的差异（接线即纠错）：原 mock 的 {@code delta}
 * （+2 / +18）与 {@code bars} 趋势、{@code GRADING_TASKS} 逐作业待批改明细、
 * {@code STUDENT_ALERTS} 学情预警、{@code ACTIVITY_TREND} 活跃度曲线，
 * 后端均无对应数据源或仅能提供总数，已改为「真实总数 + 明细入口」或
 * 显式标注「未接入」，不再编造。
 */
type CourseBrief = {
  id: string;
  code: string | null;
  name: string;
  status: string;
  studentCount: number;
};

type TeacherSummary = {
  teacherId: string;
  courseCount: number;
  activeCourseCount: number;
  assignmentCount: number;
  publishedAssignmentCount: number;
  studentCount: number;
  pendingGradingCount: number;
  courses: CourseBrief[];
  notIntegrated: string[];
};

function formatNumber(value: number) {
  return value.toLocaleString("zh-CN");
}

export function TeacherDashboardContent() {
  const t = getTranslations("Teacher.dashboard");

  const [summary, setSummary] = useState<TeacherSummary | null>(null);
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
      const response = await fetch("/api/teacher/dashboard", {
        cache: "no-store",
        credentials: "include",
      });
      const body: TeacherSummary | { message?: string } = await response.json();
      if (!response.ok) {
        throw new Error((body as { message?: string }).message ?? t("loadFailed"));
      }
      const data = body as TeacherSummary;
      setSummary({
        teacherId: data.teacherId ?? "",
        courseCount: data.courseCount ?? 0,
        activeCourseCount: data.activeCourseCount ?? 0,
        assignmentCount: data.assignmentCount ?? 0,
        publishedAssignmentCount: data.publishedAssignmentCount ?? 0,
        studentCount: data.studentCount ?? 0,
        pendingGradingCount: data.pendingGradingCount ?? 0,
        courses: Array.isArray(data.courses) ? data.courses : [],
        notIntegrated: Array.isArray(data.notIntegrated) ? data.notIntegrated : [],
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

  const stats = [
    { icon: BookOpen, label: t("activeCourses"), value: summary ? formatNumber(summary.activeCourseCount) : "—", tone: "text-sky-600" },
    { icon: ClipboardList, label: t("publishedAssignments"), value: summary ? formatNumber(summary.publishedAssignmentCount) : "—", tone: "text-emerald-600" },
    { icon: Users, label: t("totalStudents"), value: summary ? formatNumber(summary.studentCount) : "—", tone: "text-violet-600" },
    { icon: TrendingUp, label: t("pendingGradingCount"), value: summary ? formatNumber(summary.pendingGradingCount) : "—", tone: "text-amber-600" },
  ];

  const heroStats: [string, string][] = [
    [t("pendingGradingCount"), summary ? formatNumber(summary.pendingGradingCount) : "—"],
    [t("totalStudents"), summary ? formatNumber(summary.studentCount) : "—"],
    [t("activeCourses"), summary ? formatNumber(summary.activeCourseCount) : "—"],
  ];

  return (
    <div className="console-page space-y-5">
      <section className="console-hero console-hero-grid">
        <div className="flex flex-col gap-4 lg:flex-row lg:items-center lg:justify-between">
          <div>
            <Badge variant="secondary" className="mb-3">Teaching Workspace</Badge>
            <h1 className="text-2xl font-semibold tracking-tight">{t("title")}</h1>
            <p className="mt-2 max-w-2xl text-sm leading-6 text-muted-foreground">
              {t("subtitle")}
            </p>
          </div>
          <div className="flex flex-col items-stretch gap-2">
            <Button
              variant="outline"
              size="sm"
              className="gap-2"
              onClick={() => void load(true)}
              disabled={refreshing || loading}
            >
              <RefreshCw className={`size-4${refreshing ? " animate-spin" : ""}`} /> {t("refresh")}
            </Button>
            <div className="grid min-w-[320px] grid-cols-3 gap-2">
              {heroStats.map(([label, value]) => (
                <div
                  key={label}
                  className="rounded-xl border border-border/70 bg-background/50 px-3 py-2 text-center"
                >
                  <p className="truncate text-sm font-semibold">{value}</p>
                  <p className="truncate text-[11px] text-muted-foreground">{label}</p>
                </div>
              ))}
            </div>
          </div>
        </div>
      </section>

      {error && (
        <p className="rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-700">
          {error}
        </p>
      )}

      {loading && !summary ? (
        <p className="py-16 text-center text-sm text-muted-foreground">{t("loading")}</p>
      ) : (
        <>
          <section className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
            {stats.map((stat) => {
              const Icon = stat.icon;
              return (
                <div key={stat.label} className="console-metric">
                  <span className={`console-icon-tile ${stat.tone}`}>
                    <Icon className="size-5" />
                  </span>
                  <p className="mt-4 text-2xl font-semibold tracking-tight">{stat.value}</p>
                  <p className="mt-1 text-xs text-muted-foreground">{stat.label}</p>
                </div>
              );
            })}
          </section>

          <section className="grid gap-4 xl:grid-cols-2">
            <div className="console-panel">
              <PanelHeader
                icon={ClipboardList}
                title={t("pendingGrading")}
                href="/teacher/grading"
                viewAll={t("viewAll")}
              />
              <div className="mt-4 space-y-3">
                <div className="console-status-row flex items-center gap-3 p-3">
                  <span className="console-icon-tile text-amber-600">
                    <ClipboardList className="size-4" />
                  </span>
                  <div className="min-w-0 flex-1">
                    <p className="text-sm font-medium">{t("pendingTotal")}</p>
                    <p className="text-xs text-muted-foreground">{t("gradingDetailHint")}</p>
                  </div>
                  <Badge variant="secondary">
                    {t("pendingBadge", { count: summary ? formatNumber(summary.pendingGradingCount) : "—" })}
                  </Badge>
                </div>
                <p className="rounded-lg border border-dashed px-3 py-2 text-xs text-muted-foreground">
                  {t("gradingNotIntegrated")}
                </p>
              </div>
            </div>

            <div className="console-panel">
              <PanelHeader icon={AlertTriangle} title={t("studentAlerts")} />
              <div className="mt-4 space-y-2">
                {summary && summary.notIntegrated.length > 0 ? (
                  summary.notIntegrated.map((item) => (
                    <div key={item} className="console-status-row flex items-center gap-3 p-3">
                      <Info className="size-4 shrink-0 text-muted-foreground" />
                      <p className="min-w-0 flex-1 text-sm text-muted-foreground">{item}</p>
                      <Badge variant="secondary" className="shrink-0 text-[10px]">
                        {t("notIntegrated")}
                      </Badge>
                    </div>
                  ))
                ) : (
                  <p className="py-8 text-center text-sm text-muted-foreground">{t("emptyNotIntegrated")}</p>
                )}
              </div>
            </div>
          </section>

          <section className="grid gap-4 xl:grid-cols-[1.1fr_0.9fr]">
            <div className="console-panel">
              <PanelHeader
                icon={BookOpen}
                title={t("recentCourses")}
                href="/teacher/courses"
                viewAll={t("viewAll")}
              />
              <div className="mt-4 grid gap-3 md:grid-cols-2">
                {summary && summary.courses.length > 0 ? (
                  summary.courses.map((course) => (
                    <div key={course.id} className="console-module-card">
                      <div className="flex items-start justify-between gap-3">
                        <div className="min-w-0">
                          <p className="truncate text-sm font-semibold">{course.name}</p>
                          <p className="mt-1 text-xs text-muted-foreground">
                            {course.code ?? t("noCode")} · {t("studentCount", { count: course.studentCount })}
                          </p>
                        </div>
                        <Badge
                          variant={course.status === "ACTIVE" ? "default" : "secondary"}
                          className="text-[10px]"
                        >
                          {course.status === "ACTIVE" ? t("status.published") : t("status.draft")}
                        </Badge>
                      </div>
                    </div>
                  ))
                ) : (
                  <p className="py-8 text-center text-sm text-muted-foreground md:col-span-2">
                    {t("emptyCourses")}
                  </p>
                )}
              </div>
            </div>

            <div className="console-panel">
              <PanelHeader icon={BarChart3} title={t("activityTrend")} />
              <div className="mt-4 rounded-lg border border-dashed px-3 py-10 text-center">
                <BarChart3 className="mx-auto mb-3 size-8 opacity-40 text-muted-foreground" />
                <p className="text-sm text-muted-foreground">
                  {t("activityTrendNotIntegrated")}
                </p>
                <Badge variant="secondary" className="mt-3 text-[10px]">
                  {t("notIntegrated")}
                </Badge>
              </div>
            </div>
          </section>
        </>
      )}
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
