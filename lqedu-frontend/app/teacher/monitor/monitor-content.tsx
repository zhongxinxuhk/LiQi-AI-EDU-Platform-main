"use client";
import { SelectField } from "@/components/ui/form-controls";

import { useCallback, useEffect, useState } from "react";
import { getTranslations, type Translator } from "@/lib/static-translations";
import {
  BarChart3,
  Download,
  Users,
  ClipboardList,
  AlertTriangle,
} from "lucide-react";
import { Card, CardContent } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";

interface TeacherCourseOption {
  id: string;
  name: string;
}

interface GradebookRow {
  studentId: string;
  studentName: string;
  username: string;
  submissionCount: number;
  gradedCount: number;
  missingCount: number;
  averageScore: number | string | null;
  examGradedCount?: number;
  examAverageScore?: number | null;
}

interface GradebookData {
  courseId: string;
  courseName: string;
  totalAssignments: number;
  rows: GradebookRow[];
}

interface AssignmentOption {
  id: string;
  title: string;
}

interface Band {
  label: string;
  count: number;
}

interface AssignmentAnalytics {
  assignmentId: string;
  title: string;
  submissionCount: number;
  gradedCount: number;
  averageScore: number | string | null;
  highestScore: number | string | null;
  lowestScore: number | string | null;
  bands: Band[];
}

interface MissingEntry {
  studentId: string;
  studentName: string;
  username: string;
}

function exportCsv(gradebook: GradebookData, t: Translator) {
  const header = [
    t("csvHeaders.studentName"),
    t("csvHeaders.username"),
    t("csvHeaders.submissionCount"),
    t("csvHeaders.gradedCount"),
    t("csvHeaders.missingCount"),
    t("csvHeaders.averageScore"),
    t("gradebook.columns.examCount"),
    t("gradebook.columns.examAverage"),
  ];
  const lines = [header.join(",")];
  for (const row of gradebook.rows) {
    lines.push([
      csvText(row.studentName),
      csvText(row.username),
      row.submissionCount,
      row.gradedCount,
      row.missingCount,
      row.averageScore ?? "",
      row.examGradedCount ?? "",
      row.examAverageScore ?? "",
    ].join(","));
  }
  const blob = new Blob(["\uFEFF" + lines.join("\r\n")], { type: "text/csv;charset=utf-8" });
  const url = URL.createObjectURL(blob);
  const anchor = document.createElement("a");
  anchor.href = url;
  anchor.download = t("csvFileName", { name: gradebook.courseName });
  anchor.click();
  URL.revokeObjectURL(url);
}

function csvText(value: string): string {
  const text = /^[\s]*[=+@-]/.test(value) ? "'" + value : value;
  return '"' + text.replaceAll('"', '""') + '"';
}

export default function MonitorContent() {
  const t = getTranslations("Teacher.monitor");
  const [courses, setCourses] = useState<TeacherCourseOption[]>([]);
  const [courseId, setCourseId] = useState("");
  const [gradebook, setGradebook] = useState<GradebookData | null>(null);
  const [assignments, setAssignments] = useState<AssignmentOption[]>([]);
  const [assignmentsTotal, setAssignmentsTotal] = useState(0);
  const [assignmentId, setAssignmentId] = useState("");
  const [analytics, setAnalytics] = useState<AssignmentAnalytics | null>(null);
  const [missing, setMissing] = useState<MissingEntry[]>([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");

  const loadGradebook = useCallback(async (id: string, signal: AbortSignal) => {
    setLoading(true);
    setError("");
    try {
      const response = await fetch(`/api/teacher/courses/${id}/gradebook`, {
        cache: "no-store",
        credentials: "include",
        signal,
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? t("loadGradebookFailed"));
      }
      if (!signal.aborted) setGradebook(body);
    } catch (err) {
      if (!signal.aborted) setError(err instanceof Error ? err.message : t("loadGradebookFailed"));
    } finally {
      if (!signal.aborted) setLoading(false);
    }
  }, [t]);

  const loadAssignments = useCallback(async (id: string) => {
    try {
      const response = await fetch(`/api/teacher/assignments?courseId=${id}&pageSize=100`, {
        cache: "no-store",
        credentials: "include",
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? t("loadAssignmentsFailed"));
      }
      if (!Array.isArray(body.items)) {
        throw new Error(t("assignmentsInvalid"));
      }
      setAssignments(body.items);
      // 接口单页上限 100（后端 clamp 到 [1,100]）；记录 total 以便在渲染处显式提示截断
      setAssignmentsTotal(typeof body.total === "number" ? body.total : body.items.length);
      setAssignmentId("");
      setAnalytics(null);
      setMissing([]);
    } catch (err) {
      // 作业下拉失败若被吞掉，会显示成「这门课没有作业」，与事实不符。
      setError(err instanceof Error ? err.message : t("loadAssignmentsFailed"));
    }
  }, [t]);

  const loadAnalytics = useCallback(async (id: string) => {
    setError("");
    try {
      const [analyticsRes, missingRes] = await Promise.all([
        fetch(`/api/teacher/assignments/${id}/analytics`, { cache: "no-store", credentials: "include" }),
        fetch(`/api/teacher/assignments/${id}/missing-students`, { cache: "no-store", credentials: "include" }),
      ]);
      const [analyticsBody, missingBody] = await Promise.all([analyticsRes.json(), missingRes.json()]);
      if (!analyticsRes.ok) {
        throw new Error(analyticsBody.message ?? t("loadAnalyticsFailed"));
      }
      setAnalytics(analyticsBody);
      setMissing(missingRes.ok && Array.isArray(missingBody.items) ? missingBody.items : []);
    } catch (err) {
      setError(err instanceof Error ? err.message : t("loadAnalyticsFailed"));
    }
  }, [t]);

  const loadCourses = useCallback(async () => {
    try {
      const response = await fetch("/api/teacher/courses", { cache: "no-store", credentials: "include" });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? t("loadCoursesFailed"));
      }
      if (!Array.isArray(body)) {
        throw new Error(t("coursesInvalid"));
      }
      setCourses(body);
      if (body.length > 0) {
        setCourseId((current) => current || body[0].id);
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : t("loadCoursesFailed"));
    }
  }, [setCourseId, t]);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      void loadCourses();
    }, 0);
    return () => window.clearTimeout(timer);
  }, [loadCourses]);

  useEffect(() => {
    if (!courseId) return;
    const controller = new AbortController();
    const timer = window.setTimeout(() => {
      void Promise.all([loadGradebook(courseId, controller.signal), loadAssignments(courseId)]);
    }, 0);
    return () => {
      window.clearTimeout(timer);
      controller.abort();
    };
  }, [courseId, loadGradebook, loadAssignments]);

  useEffect(() => {
    if (!assignmentId) return;
    const timer = window.setTimeout(() => {
      void loadAnalytics(assignmentId);
    }, 0);
    return () => window.clearTimeout(timer);
  }, [assignmentId, loadAnalytics]);

  const maxBand = Math.max(1, ...(analytics?.bands ?? []).map((band) => band.count));
  const studentCount = gradebook?.rows.length ?? 0;

  function handleAssignmentChange(value: string) {
    setAssignmentId(value);
    if (!value) {
      setAnalytics(null);
      setMissing([]);
    }
  }

  return (
    <div className="mx-auto max-w-6xl space-y-6">
      <div>
        <h1 className="text-2xl font-bold">{t("title")}</h1>
        <p className="text-sm text-muted-foreground">{t("subtitle")}</p>
      </div>

      <div className="grid gap-3 sm:grid-cols-2">
        <label className="space-y-1.5">
          <span className="text-xs font-medium text-muted-foreground">{t("courseLabel")}</span>
          <SelectField
            value={courseId}
            onChange={(e) => {
              setGradebook(null);
              setCourseId(e.target.value);
              setLoading(Boolean(e.target.value));
            }}
            className="h-9 w-full rounded-lg border border-input bg-background px-3 text-sm"
          >
            <option value="">{t("selectCourse")}</option>
            {courses.map((course) => (
              <option key={course.id} value={course.id}>{course.name}</option>
            ))}
          </SelectField>
        </label>
        <label className="space-y-1.5">
          <span className="text-xs font-medium text-muted-foreground">{t("assignmentLabel")}</span>
          <SelectField
            value={assignmentId}
            onChange={(e) => handleAssignmentChange(e.target.value)}
            className="h-9 w-full rounded-lg border border-input bg-background px-3 text-sm"
          >
            <option value="">{t("selectAssignment")}</option>
            {assignments.map((assignment) => (
              <option key={assignment.id} value={assignment.id}>{assignment.title}</option>
            ))}
          </SelectField>
          {/* 下拉缺选项会直接阻断选择：截断必须显式说明，不能让教师以为作业不存在 */}
          {assignmentsTotal > assignments.length && (
            <p className="text-xs text-muted-foreground">
              {t("assignmentsTruncated", { shown: assignments.length, total: assignmentsTotal })}
            </p>
          )}
        </label>
      </div>

      {error && <p className="rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-700">{error}</p>}

      {/* 统计卡片 */}
      <div className="grid gap-4 sm:grid-cols-4">
        {[
          { label: t("stats.students"), value: studentCount, icon: Users, color: "text-blue-600" },
          { label: t("stats.publishedAssignments"), value: gradebook?.totalAssignments ?? 0, icon: ClipboardList, color: "text-green-600" },
          { label: t("stats.gradedSubmissions"), value: gradebook?.rows.reduce((sum, row) => sum + row.gradedCount, 0) ?? 0, icon: BarChart3, color: "text-purple-600" },
          { label: t("stats.missingTotal"), value: gradebook?.rows.reduce((sum, row) => sum + row.missingCount, 0) ?? 0, icon: AlertTriangle, color: "text-orange-600" },
        ].map((stat) => {
          const Icon = stat.icon;
          return (
            <Card key={stat.label}>
              <CardContent className="flex items-center gap-3 p-4">
                <Icon className={`size-8 ${stat.color}`} />
                <div>
                  <p className="text-xl font-bold">{loading ? "-" : stat.value}</p>
                  <p className="text-xs text-muted-foreground">{stat.label}</p>
                </div>
              </CardContent>
            </Card>
          );
        })}
      </div>

      {/* 作业分布 */}
      {analytics && (
        <Card>
          <CardContent className="space-y-3 p-4">
            <div className="flex items-center justify-between">
              <h2 className="text-base font-semibold">{t("analyticsPanel.title", { title: analytics.title })}</h2>
              <div className="flex gap-3 text-xs text-muted-foreground">
                <span>{t("analyticsPanel.submission", { count: analytics.submissionCount })}</span>
                <span>{t("analyticsPanel.graded", { count: analytics.gradedCount })}</span>
                <span>{t("analyticsPanel.average", { score: analytics.averageScore ?? "-" })}</span>
                <span>{t("analyticsPanel.highest", { score: analytics.highestScore ?? "-" })}</span>
                <span>{t("analyticsPanel.lowest", { score: analytics.lowestScore ?? "-" })}</span>
              </div>
            </div>
            <div className="flex h-32 items-end gap-2">
              {analytics.bands.map((band) => (
                <div key={band.label} className="flex flex-1 flex-col items-center gap-1">
                  <span className="text-xs font-medium">{band.count}</span>
                  <div
                    className="w-full rounded-t-md bg-blue-500"
                    style={{ height: `${(band.count / maxBand) * 100}%` }}
                  />
                  <span className="text-[10px] text-muted-foreground">{band.label}</span>
                </div>
              ))}
            </div>
          </CardContent>
        </Card>
      )}

      {/* 未提交名单 */}
      {assignmentId && missing.length > 0 && (
        <Card>
          <CardContent className="space-y-2 p-4">
            <h2 className="flex items-center gap-2 text-base font-semibold">
              <AlertTriangle className="size-4 text-orange-600" /> {t("missingTitle", { count: missing.length })}
            </h2>
            <div className="flex flex-wrap gap-2">
              {missing.map((entry) => (
                <Badge key={entry.studentId} variant="outline" className="gap-1 text-[11px]">
                  {entry.studentName}
                  <span className="font-mono text-muted-foreground">{entry.username}</span>
                </Badge>
              ))}
            </div>
          </CardContent>
        </Card>
      )}

      {/* 成绩单 */}
      <Card>
        <CardContent className="p-0">
          <div className="flex items-center justify-between border-b px-4 py-3">
            <h2 className="text-base font-semibold">
              {gradebook ? t("gradebook.titleWithCourse", { name: gradebook.courseName }) : t("gradebook.title")}
            </h2>
            <Button
              variant="outline"
              size="sm"
              className="gap-1"
              disabled={!gradebook || gradebook.rows.length === 0}
              onClick={() => gradebook && exportCsv(gradebook, t)}
            >
              <Download className="size-3.5" /> {t("gradebook.export")}
            </Button>
          </div>
          <div className="overflow-x-auto">
            <table className="w-full min-w-max">
              <thead>
                <tr className="border-b bg-muted/50 text-left text-xs font-medium text-muted-foreground">
                  <th className="px-4 py-3">{t("gradebook.columns.student")}</th>
                  <th className="px-4 py-3">{t("gradebook.columns.username")}</th>
                  <th className="px-4 py-3">{t("gradebook.columns.submissions")}</th>
                  <th className="px-4 py-3">{t("gradebook.columns.graded")}</th>
                  <th className="px-4 py-3">{t("gradebook.columns.missing")}</th>
                  <th className="px-4 py-3">{t("gradebook.columns.average")}</th>
                  <th className="px-4 py-3">{t("gradebook.columns.examCount")}</th>
                  <th className="px-4 py-3">{t("gradebook.columns.examAverage")}</th>
                </tr>
              </thead>
              <tbody>
                {gradebook?.rows.map((row) => (
                  <tr key={row.studentId} className="border-b transition-colors hover:bg-accent/50">
                    <td className="px-4 py-3 text-sm font-medium">{row.studentName}</td>
                    <td className="px-4 py-3 text-sm text-muted-foreground">{row.username}</td>
                    <td className="px-4 py-3 text-sm">{row.submissionCount}</td>
                    <td className="px-4 py-3 text-sm">{row.gradedCount}</td>
                    <td className="px-4 py-3">
                      <Badge variant={row.missingCount > 0 ? "destructive" : "outline"} className="text-[11px]">
                        {row.missingCount}
                      </Badge>
                    </td>
                    <td className="px-4 py-3 text-sm font-medium">{row.averageScore ?? "-"}</td>
                    <td className="px-4 py-3 text-sm">{row.examGradedCount ?? "—"}</td>
                    <td className="px-4 py-3 text-sm font-medium">{row.examAverageScore ?? "—"}</td>
                  </tr>
                ))}
                {!loading && gradebook && gradebook.rows.length === 0 && (
                  <tr>
                    <td colSpan={8} className="px-4 py-8 text-center text-sm text-muted-foreground">
                      {t("gradebook.empty")}
                    </td>
                  </tr>
                )}
                {loading && !gradebook && (
                  <tr>
                    <td colSpan={8} className="px-4 py-8 text-center text-sm text-muted-foreground">{t("gradebook.loading")}</td>
                  </tr>
                )}
              </tbody>
            </table>
          </div>
        </CardContent>
      </Card>
    </div>
  );
}
