"use client";
import { TextareaField } from "@/components/ui/form-controls";

import { useCallback, useEffect, useState } from "react";
import { ClipboardList, ChevronDown, ChevronRight, Send } from "lucide-react";
import { Card, CardContent } from "@/components/ui/card";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { getTranslations, type Translator } from "@/lib/static-translations";

interface MySubmission {
  id: string;
  content?: string | null;
  status: string;
  score?: number | string | null;
  feedback?: string | null;
  submittedAt?: string | null;
}

interface AssignmentItem {
  id: string;
  title: string;
  type: string;
  description?: string | null;
  totalScore: number | string;
  deadline?: string | null;
  status: string;
  mySubmission?: MySubmission | null;
}

const TYPE_LABEL_KEYS: Record<string, string> = {
  HOMEWORK: "type.HOMEWORK",
  EXAM: "type.EXAM",
  PROJECT: "type.PROJECT",
};

const SUBMISSION_STATUS_KEYS: Record<string, string> = {
  SUBMITTED: "submissionStatus.SUBMITTED",
  LATE: "submissionStatus.LATE",
  GRADED: "submissionStatus.GRADED",
};

function formatDeadline(value: string | null | undefined, t: Translator) {
  if (!value) return t("deadlineUnlimited");
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return value;
  return date.toLocaleString("zh-CN", { hour12: false });
}

export default function AssignmentSection({ courseId }: { courseId: string }) {
  const t = getTranslations("Student.courses.assignment");
  const [assignments, setAssignments] = useState<AssignmentItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [success, setSuccess] = useState("");
  const [expanded, setExpanded] = useState<Set<string>>(new Set());
  const [drafts, setDrafts] = useState<Record<string, string>>({});

  const loadAssignments = useCallback(async () => {
    setLoading(true);
    setError("");
    try {
      const response = await fetch(`/api/student/courses/${courseId}/assignments`, {
        cache: "no-store",
        credentials: "include",
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? t("loadFailed"));
      }
      setAssignments(Array.isArray(body) ? body : []);
    } catch (err) {
      setError(err instanceof Error ? err.message : t("loadFailed"));
    } finally {
      setLoading(false);
    }
  }, [courseId, t]);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      void loadAssignments();
    }, 0);
    return () => window.clearTimeout(timer);
  }, [loadAssignments]);

  function toggle(id: string) {
    setExpanded((current) => {
      const next = new Set(current);
      if (next.has(id)) {
        next.delete(id);
      } else {
        next.add(id);
      }
      return next;
    });
  }

  async function submit(assignmentId: string) {
    setError("");
    setSuccess("");
    try {
      const response = await fetch(`/api/student/assignments/${assignmentId}/submissions`, {
        method: "POST",
        credentials: "include",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ content: (drafts[assignmentId] ?? "").trim(), fileUrl: null }),
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? t("submitFailed"));
      }
      setSuccess(t("submitSuccess"));
      setDrafts((current) => ({ ...current, [assignmentId]: "" }));
      await loadAssignments();
    } catch (err) {
      setError(err instanceof Error ? err.message : t("submitFailed"));
    }
  }

  return (
    <div className="space-y-2">
      <h2 className="flex items-center gap-2 text-sm font-semibold text-muted-foreground">
        <ClipboardList className="size-4" /> {t("header")}
      </h2>

      {error && <p className="rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-700">{error}</p>}
      {success && <p className="rounded-lg border border-green-200 bg-green-50 px-3 py-2 text-sm text-green-700">{success}</p>}

      {loading ? (
        <p className="py-4 text-center text-sm text-muted-foreground">{t("loading")}</p>
      ) : assignments.length === 0 ? (
        <p className="rounded-xl border border-dashed py-8 text-center text-sm text-muted-foreground">
          {t("empty")}
        </p>
      ) : (
        assignments.map((assignment) => {
          const isOpen = expanded.has(assignment.id);
          const mine = assignment.mySubmission;
          const submitted = Boolean(mine);
          return (
            <Card key={assignment.id}>
              <button
                type="button"
                className="flex w-full items-center gap-3 px-4 py-3 text-left transition-colors hover:bg-accent/50"
                onClick={() => toggle(assignment.id)}
              >
                {isOpen ? (
                  <ChevronDown className="size-4 shrink-0 text-muted-foreground" />
                ) : (
                  <ChevronRight className="size-4 shrink-0 text-muted-foreground" />
                )}
                <ClipboardList className="size-4 shrink-0 text-green-600 dark:text-green-400" />
                <span className="min-w-0 flex-1 truncate text-sm font-medium">{assignment.title}</span>
                <Badge variant="outline" className="shrink-0 text-[10px]">
                  {TYPE_LABEL_KEYS[assignment.type] ? t(TYPE_LABEL_KEYS[assignment.type]) : assignment.type}
                </Badge>
                {submitted ? (
                  <Badge variant="default" className="shrink-0 text-[10px]">
                    {mine?.status && SUBMISSION_STATUS_KEYS[mine.status] ? t(SUBMISSION_STATUS_KEYS[mine.status]) : mine?.status}
                  </Badge>
                ) : (
                  <Badge variant="secondary" className="shrink-0 text-[10px]">{t("notSubmitted")}</Badge>
                )}
              </button>

              {isOpen && (
                <CardContent className="space-y-3 border-t bg-muted/20 p-4">
                  <div className="flex flex-wrap gap-4 text-xs text-muted-foreground">
                    <span>{t("totalScore", { score: assignment.totalScore })}</span>
                    <span>{t("deadline", { time: formatDeadline(assignment.deadline, t) })}</span>
                  </div>
                  {assignment.description && (
                    <p className="whitespace-pre-wrap rounded-lg border bg-background px-3 py-2 text-sm">
                      {assignment.description}
                    </p>
                  )}

                  {submitted ? (
                    <div className="space-y-2 rounded-lg border bg-background px-3 py-2">
                      <p className="text-xs text-muted-foreground">
                        {t("submittedAt", { time: formatDeadline(mine?.submittedAt, t) })}
                      </p>
                      <p className="whitespace-pre-wrap text-sm">{mine?.content || t("noContent")}</p>
                      {mine?.score != null && (
                        <p className="text-sm font-medium text-green-700">
                          {t("score", { score: mine.score, total: assignment.totalScore })}
                        </p>
                      )}
                      {mine?.feedback && (
                        <p className="whitespace-pre-wrap rounded bg-muted/40 px-3 py-2 text-sm">
                          {t("feedback", { feedback: mine.feedback })}
                        </p>
                      )}
                    </div>
                  ) : (
                    <div className="space-y-2">
                      <TextareaField
                        value={drafts[assignment.id] ?? ""}
                        onChange={(event) =>
                          setDrafts((current) => ({ ...current, [assignment.id]: event.target.value }))
                        }
                        placeholder={t("placeholder")}
                        className="min-h-24 w-full rounded-lg border border-input bg-background px-3 py-2 text-sm outline-none focus-visible:border-ring focus-visible:ring-3 focus-visible:ring-ring/50"
                      />
                      <div className="flex justify-end">
                        <Button
                          size="sm"
                          className="gap-1"
                          disabled={!(drafts[assignment.id] ?? "").trim()}
                          onClick={() => void submit(assignment.id)}
                        >
                          <Send className="size-3.5" /> {t("submit")}
                        </Button>
                      </div>
                    </div>
                  )}
                </CardContent>
              )}
            </Card>
          );
        })
      )}
    </div>
  );
}
