"use client";

import { useCallback, useEffect, useState } from "react";
import { getTranslations } from "@/lib/static-translations";
import {
  ClipboardList,
  Plus,
  Upload,
  Lock,
  Eye,
  Sparkles,
  Check,
  X,
} from "lucide-react";
import { Card, CardContent } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Input } from "@/components/ui/input";

interface TeacherCourseOption {
  id: string;
  name: string;
}

interface AssignmentItem {
  id: string;
  courseId: string;
  title: string;
  type: string;
  description?: string | null;
  totalScore: number | string;
  deadline?: string | null;
  status: string;
  submissionCount: number;
}

interface SubmissionItem {
  id: string;
  studentName: string;
  content?: string | null;
  status: string;
  submittedAt?: string | null;
  score?: number | string | null;
  feedback?: string | null;
}

const TYPE_LABEL_KEYS: Record<string, string> = {
  HOMEWORK: "typeLabels.HOMEWORK",
  EXAM: "typeLabels.EXAM",
  PROJECT: "typeLabels.PROJECT",
};

const STATUS_LABEL_KEYS: Record<string, string> = {
  DRAFT: "statusLabels.DRAFT",
  PUBLISHED: "statusLabels.PUBLISHED",
  CLOSED: "statusLabels.CLOSED",
  SUBMITTED: "statusLabels.SUBMITTED",
  LATE: "statusLabels.LATE",
};

function formatTime(value: string | null | undefined) {
  if (!value) return "-";
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return value;
  return date.toLocaleString("zh-CN", { hour12: false });
}

export default function GradingContent() {
  const t = getTranslations("Teacher.grading");
  const [courses, setCourses] = useState<TeacherCourseOption[]>([]);
  const [assignments, setAssignments] = useState<AssignmentItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [success, setSuccess] = useState("");
  const [formOpen, setFormOpen] = useState(false);
  const [actionId, setActionId] = useState<string | null>(null);
  const [selectedAssignment, setSelectedAssignment] = useState<AssignmentItem | null>(null);
  const [submissions, setSubmissions] = useState<SubmissionItem[]>([]);
  const [gradingTarget, setGradingTarget] = useState<string | null>(null);
  const [gradeForm, setGradeForm] = useState({ score: "", feedback: "" });
  const [form, setForm] = useState({
    title: "", type: "HOMEWORK", courseId: "", totalScore: "100", deadline: "", description: "",
  });

  const loadAssignments = useCallback(async () => {
    setLoading(true);
    setError("");
    try {
      const response = await fetch("/api/teacher/assignments?pageSize=100", {
        cache: "no-store",
        credentials: "include",
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? t("loadAssignmentsFailed"));
      }
      setAssignments(Array.isArray(body.items) ? body.items : []);
    } catch (err) {
      setError(err instanceof Error ? err.message : t("loadAssignmentsFailed"));
    } finally {
      setLoading(false);
    }
    }, [t]);

  const loadCourses = useCallback(async () => {
    try {
      const response = await fetch("/api/teacher/courses", {
        cache: "no-store",
        credentials: "include",
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? t("loadCoursesFailed"));
      }
      if (!Array.isArray(body)) {
        throw new Error(t("coursesInvalid"));
      }
      setCourses(body);
      setForm((f) => (f.courseId || body.length === 0 ? f : { ...f, courseId: body[0].id }));
    } catch (err) {
      // 课程下拉是发布作业的前置条件：失败必须可见，不能表现为「无课程可选」。
      setError(err instanceof Error ? err.message : t("loadCoursesFailed"));
    }
    }, [setForm, t]);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      void Promise.all([loadAssignments(), loadCourses()]);
    }, 0);
    return () => window.clearTimeout(timer);
  }, [loadAssignments, loadCourses]);

  async function submitForm() {
    setActionId("create");
    setError("");
    setSuccess("");
    try {
      const payload = {
        courseId: form.courseId || null,
        chapterId: null,
        templateId: null,
        title: form.title.trim(),
        type: form.type,
        description: form.description.trim() || null,
        totalScore: Number(form.totalScore) || 100,
        deadline: form.deadline || null,
      };
      const response = await fetch("/api/teacher/assignments", {
        method: "POST",
        credentials: "include",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(payload),
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? t("createFailed"));
      }
      setSuccess(t("created"));
      setFormOpen(false);
      await loadAssignments();
    } catch (err) {
      setError(err instanceof Error ? err.message : t("createFailed"));
    } finally {
      setActionId(null);
    }
  }

  async function changeStatus(item: AssignmentItem, action: "publish" | "close") {
    setActionId(item.id);
    setError("");
    setSuccess("");
    try {
      const response = await fetch(`/api/teacher/assignments/${item.id}/${action}`, {
        method: "POST",
        credentials: "include",
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? t("statusFailed"));
      }
      setSuccess(action === "publish" ? t("published") : t("closed"));
      await loadAssignments();
    } catch (err) {
      setError(err instanceof Error ? err.message : t("statusFailed"));
    } finally {
      setActionId(null);
    }
  }

  async function openSubmissions(item: AssignmentItem) {
    setSelectedAssignment(item);
    setError("");
    setSuccess("");
    setGradingTarget(null);
    setGradeForm({ score: "", feedback: "" });
    try {
      const response = await fetch(`/api/teacher/assignments/${item.id}/submissions?pageSize=100`, {
        cache: "no-store",
        credentials: "include",
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? t("submissionsFailed"));
      }
      setSubmissions(Array.isArray(body.items) ? body.items : []);
    } catch (err) {
      setError(err instanceof Error ? err.message : t("submissionsFailed"));
    }
  }

  async function refreshSubmissions() {
    if (!selectedAssignment) return;
    try {
      const response = await fetch(`/api/teacher/assignments/${selectedAssignment.id}/submissions?pageSize=100`, {
        cache: "no-store",
        credentials: "include",
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? t("refreshFailed"));
      }
      if (!Array.isArray(body.items)) {
        throw new Error(t("submissionsInvalid"));
      }
      setSubmissions(body.items);
    } catch (err) {
      // 评分后刷新失败若被吞掉，界面会停留在旧列表上冒充「最新状态」。
      setError(err instanceof Error ? err.message : t("refreshFailed"));
    }
  }

  function openGradeForm(submission: SubmissionItem) {
    setGradingTarget(submission.id);
    setGradeForm({
      score: submission.score != null ? String(submission.score) : "",
      feedback: submission.feedback ?? "",
    });
    setError("");
    setSuccess("");
  }

  async function submitGrade() {
    if (!gradingTarget) return;
    setActionId(gradingTarget);
    setError("");
    setSuccess("");
    try {
      const response = await fetch(`/api/teacher/submissions/${gradingTarget}/grade`, {
        method: "POST",
        credentials: "include",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          score: Number(gradeForm.score),
          feedback: gradeForm.feedback.trim() || null,
        }),
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? t("gradeFailed"));
      }
      setSuccess(t("gradeSaved"));
      setGradingTarget(null);
      setGradeForm({ score: "", feedback: "" });
      await refreshSubmissions();
      await loadAssignments();
    } catch (err) {
      setError(err instanceof Error ? err.message : t("gradeFailed"));
    } finally {
      setActionId(null);
    }
  }

  async function autoGrade() {
    if (!selectedAssignment) return;
    setActionId("auto");
    setError("");
    setSuccess("");
    try {
      const response = await fetch(`/api/teacher/assignments/${selectedAssignment.id}/auto-grade`, {
        method: "POST",
        credentials: "include",
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? t("autoGradeFailed"));
      }
      const graded = Array.isArray(body) ? body.length : 0;
      setSuccess(graded > 0 ? t("autoGradeDone", { count: graded }) : t("autoGradeNone"));
      await refreshSubmissions();
      await loadAssignments();
    } catch (err) {
      setError(err instanceof Error ? err.message : t("autoGradeFailed"));
    } finally {
      setActionId(null);
    }
  }

  return (
    <div className="mx-auto max-w-6xl space-y-6">
      <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h1 className="text-2xl font-bold">{t("title")}</h1>
          <p className="text-sm text-muted-foreground">{t("subtitle")}</p>
        </div>
        <Button className="gap-2" onClick={() => setFormOpen(true)}>
          <Plus className="size-4" /> {t("newAssignment")}
        </Button>
      </div>

      {error && <p className="rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-700">{error}</p>}
      {success && <p className="rounded-lg border border-green-200 bg-green-50 px-3 py-2 text-sm text-green-700">{success}</p>}

      {formOpen && (
        <Card>
          <CardContent className="space-y-4 p-4">
            <div className="flex items-center justify-between">
              <h2 className="text-base font-semibold">{t("newAssignment")}</h2>
              <Button variant="ghost" size="sm" onClick={() => setFormOpen(false)}>{t("close")}</Button>
            </div>
            <div className="grid gap-3 md:grid-cols-3">
              <Field label={t("titleLabel")} value={form.title} onChange={(v) => setForm((f) => ({ ...f, title: v }))} />
              <label className="space-y-1.5">
                <span className="text-xs font-medium text-muted-foreground">{t("typeLabel")}</span>
                <select
                  value={form.type}
                  onChange={(e) => setForm((f) => ({ ...f, type: e.target.value }))}
                  className="h-9 w-full rounded-lg border border-input bg-background px-3 text-sm"
                >
                {Object.entries(TYPE_LABEL_KEYS).map(([value, key]) => (
                  <option key={value} value={value}>{t(key)}</option>
                  ))}
                </select>
              </label>
              <label className="space-y-1.5">
                <span className="text-xs font-medium text-muted-foreground">{t("courseLabel")}</span>
                <select
                  value={form.courseId}
                  onChange={(e) => setForm((f) => ({ ...f, courseId: e.target.value }))}
                  className="h-9 w-full rounded-lg border border-input bg-background px-3 text-sm"
                >
                <option value="">{t("selectCourse")}</option>
                  {courses.map((course) => (
                    <option key={course.id} value={course.id}>{course.name}</option>
                  ))}
                </select>
              </label>
              <Field label={t("totalScoreLabel")} type="number" value={form.totalScore} onChange={(v) => setForm((f) => ({ ...f, totalScore: v }))} />
              <Field label={t("deadlineLabel")} type="datetime-local" value={form.deadline} onChange={(v) => setForm((f) => ({ ...f, deadline: v }))} />
            </div>
            <Field label={t("descriptionLabel")} value={form.description} onChange={(v) => setForm((f) => ({ ...f, description: v }))} />
            <div className="flex justify-end">
              <Button onClick={() => void submitForm()} disabled={actionId !== null || !form.title.trim() || !form.courseId}>
                {t("createAssignment")}
              </Button>
            </div>
          </CardContent>
        </Card>
      )}

      {selectedAssignment && (
        <Card>
          <CardContent className="space-y-3 p-4">
            <div className="flex items-center justify-between">
              <h2 className="text-base font-semibold">{t("submissionsTitle", { title: selectedAssignment.title })}</h2>
              <div className="flex items-center gap-2">
                <Button
                  variant="outline"
                  size="sm"
                  className="gap-1"
                  disabled={actionId !== null}
                  onClick={() => void autoGrade()}
                >
                  <Sparkles className="size-3.5" /> {t("autoGrade")}
                </Button>
                <Button variant="ghost" size="sm" onClick={() => setSelectedAssignment(null)}>{t("close")}</Button>
              </div>
            </div>
            {submissions.length === 0 ? (
              <p className="py-6 text-center text-sm text-muted-foreground">{t("emptySubmissions")}</p>
            ) : (
              submissions.map((submission) => (
                <div key={submission.id} className="rounded-lg border bg-muted/20 p-3">
                  <div className="flex items-center gap-2">
                    <span className="text-sm font-medium">{submission.studentName}</span>
                    <Badge variant={submission.status === "LATE" ? "outline" : "default"} className="text-[10px]">
                    {STATUS_LABEL_KEYS[submission.status] ? t(STATUS_LABEL_KEYS[submission.status]) : submission.status}
                    </Badge>
                    <span className="text-xs text-muted-foreground">{formatTime(submission.submittedAt)}</span>
                    {submission.score != null ? (
                    <Badge variant="secondary" className="text-[10px]">{t("scoreBadge", { score: submission.score })}</Badge>
                    ) : (
                    <Badge variant="outline" className="text-[10px]">{t("pendingGrade")}</Badge>
                    )}
                    <Button
                      variant="ghost"
                      size="sm"
                      className="ml-auto gap-1 text-xs"
                      onClick={() => openGradeForm(submission)}
                    >
                    <Check className="size-3.5" /> {submission.score != null ? t("regrade") : t("grade")}
                    </Button>
                  </div>
                  <p className="mt-2 whitespace-pre-wrap rounded bg-background px-3 py-2 text-sm">
                  {submission.content || t("noContent")}
                  </p>
                  {submission.feedback && (
                  <p className="mt-1 text-xs text-muted-foreground">{t("feedbackPrefix", { content: submission.feedback })}</p>
                  )}

                  {gradingTarget === submission.id && (
                    <div className="mt-3 space-y-2 rounded-lg border bg-background p-3">
                      <div className="grid gap-2 sm:grid-cols-[140px_1fr_auto_auto]">
                        <Field
                      label={t("scoreLabel", { total: selectedAssignment.totalScore })}
                          type="number"
                          value={gradeForm.score}
                          onChange={(v) => setGradeForm((f) => ({ ...f, score: v }))}
                        />
                        <Field
                      label={t("feedbackLabel")}
                          value={gradeForm.feedback}
                          onChange={(v) => setGradeForm((f) => ({ ...f, feedback: v }))}
                        />
                        <div className="flex items-end gap-1">
                          <Button size="sm" className="gap-1" disabled={actionId !== null || !gradeForm.score} onClick={() => void submitGrade()}>
                        <Check className="size-3.5" /> {t("save")}
                          </Button>
                          <Button variant="ghost" size="sm" onClick={() => setGradingTarget(null)}>
                        <X className="size-3.5" /> {t("cancel")}
                          </Button>
                        </div>
                      </div>
                    </div>
                  )}
                </div>
              ))
            )}
          </CardContent>
        </Card>
      )}

      <div className="space-y-3">
        {loading ? (
            <p className="py-8 text-center text-sm text-muted-foreground">{t("loading")}</p>
        ) : assignments.length === 0 ? (
          <p className="rounded-xl border border-dashed py-10 text-center text-sm text-muted-foreground">
              {t("emptyAssignments")}
          </p>
        ) : (
          assignments.map((item) => (
            <Card key={item.id}>
              <CardContent className="flex items-center gap-4 p-4">
                <div className="flex size-12 shrink-0 items-center justify-center rounded-xl bg-blue-100 dark:bg-blue-950">
                  <ClipboardList className="size-6 text-blue-600 dark:text-blue-400" />
                </div>
                <div className="min-w-0 flex-1">
                  <div className="flex items-center gap-2">
                    <h3 className="truncate text-sm font-semibold">{item.title}</h3>
                  <Badge variant="outline" className="text-[10px]">{TYPE_LABEL_KEYS[item.type] ? t(TYPE_LABEL_KEYS[item.type]) : item.type}</Badge>
                    <Badge
                      variant={item.status === "PUBLISHED" ? "default" : "secondary"}
                      className="text-[10px]"
                    >
                    {STATUS_LABEL_KEYS[item.status] ? t(STATUS_LABEL_KEYS[item.status]) : item.status}
                    </Badge>
                  </div>
                  <p className="mt-0.5 text-xs text-muted-foreground">
                  {t("summary", { score: item.totalScore, deadline: formatTime(item.deadline), count: item.submissionCount })}
                  </p>
                </div>
                <div className="flex shrink-0 gap-1">
                  <Button variant="ghost" size="icon" className="size-8" title={t("viewSubmissions")} onClick={() => void openSubmissions(item)}>
                    <Eye className="size-4" />
                  </Button>
                  {item.status === "DRAFT" && (
                  <Button variant="ghost" size="icon" className="size-8 text-green-600" title={t("publish")} disabled={actionId !== null} onClick={() => void changeStatus(item, "publish")}>
                      <Upload className="size-4" />
                    </Button>
                  )}
                  {item.status === "PUBLISHED" && (
                  <Button variant="ghost" size="icon" className="size-8 text-destructive" title={t("close")} disabled={actionId !== null} onClick={() => void changeStatus(item, "close")}>
                      <Lock className="size-4" />
                    </Button>
                  )}
                </div>
              </CardContent>
            </Card>
          ))
        )}
      </div>
    </div>
  );
}

function Field({
  label,
  value,
  onChange,
  type = "text",
}: {
  label: string;
  value: string;
  onChange: (value: string) => void;
  type?: string;
}) {
  return (
    <label className="space-y-1.5">
      <span className="text-xs font-medium text-muted-foreground">{label}</span>
      <Input type={type} value={value} onChange={(event) => onChange(event.target.value)} />
    </label>
  );
}
