"use client";

import { useEffect, useMemo, useState } from "react";
import Link from "next/link";
import { useRouter } from "@/lib/navigation";
import { useTranslations } from "@/lib/static-translations";
import {
  ClipboardCheck,
  Search,
  Clock,
  Calendar,
  Award,
  ArrowRight,
  RefreshCw,
} from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { cn } from "@/lib/utils";

type ExamStatus = "upcoming" | "inProgress" | "completed" | "grading";

interface ExamItem {
  id: string;
  templateId: string;
  name: string;
  courseCode: string;
  duration: number;
  totalScore: number;
  status: ExamStatus;
  date?: string;
  score?: number | null;
  feedback?: string | null;
}

interface LabTemplateDto {
  id: string;
  title: string;
  courseCode: string;
  ttlMinutes: number;
}

interface LabSubmissionDto {
  id: string;
  templateId: string;
  templateTitle: string;
  courseCode: string;
  status: string;
  score: number | null;
  maxScore: number;
  feedback: string | null;
  submittedAt: string | null;
  evaluatedAt: string | null;
  createdAt: string;
}

const FILTERS: { key: string; status: ExamStatus | "all" }[] = [
  { key: "exam.filter.all", status: "all" },
  { key: "exam.filter.upcoming", status: "upcoming" },
  { key: "exam.filter.inProgress", status: "inProgress" },
  { key: "exam.filter.completed", status: "completed" },
];

const STATUS_STYLE: Record<ExamStatus, string> = {
  upcoming: "bg-blue-100 text-blue-700 dark:bg-blue-950 dark:text-blue-300",
  inProgress: "bg-green-100 text-green-700 dark:bg-green-950 dark:text-green-300",
  completed: "bg-gray-100 text-gray-700 dark:bg-gray-800 dark:text-gray-300",
  grading: "bg-amber-100 text-amber-700 dark:bg-amber-950 dark:text-amber-300",
};

const STATUS_LABEL: Record<ExamStatus, string> = {
  upcoming: "exam.status.upcoming",
  inProgress: "exam.status.inProgress",
  completed: "exam.status.completed",
  grading: "exam.status.grading",
};

function formatDate(iso?: string | null): string | undefined {
  if (!iso) return undefined;
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return iso;
  return d.toLocaleString("zh-CN", {
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
    hour: "2-digit",
    minute: "2-digit",
  });
}

export function ExamContent() {
  const t = useTranslations("Student");
  const router = useRouter();
  const [search, setSearch] = useState("");
  const [activeFilter, setActiveFilter] = useState<ExamStatus | "all">("all");
  const [exams, setExams] = useState<ExamItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [startingId, setStartingId] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  const [refreshTick, setRefreshTick] = useState(0);

  useEffect(() => {
    let active = true;
    (async () => {
      try {
        const res = await fetch("/api/dashboard/student", { cache: "no-store" });
        if (!res.ok) {
          if (active) setError(`加载实训考核数据失败 (${res.status})`);
          return;
        }
        const payload = (await res.json()) as {
          templates?: LabTemplateDto[];
          submissions?: LabSubmissionDto[];
        };

        const templates = payload.templates ?? [];
        const submissions = payload.submissions ?? [];
        const latestByTemplate = new Map<string, LabSubmissionDto>();

        for (const sub of submissions) {
          const existing = latestByTemplate.get(sub.templateId);
          if (!existing || new Date(sub.createdAt).getTime() > new Date(existing.createdAt).getTime()) {
            latestByTemplate.set(sub.templateId, sub);
          }
        }

        const derived: ExamItem[] = templates.map((tpl) => {
          const sub = latestByTemplate.get(tpl.id);
          let status: ExamStatus = "upcoming";
          if (sub) {
            if (sub.status === "GRADED") status = "completed";
            else if (sub.status === "SUBMITTED") status = "grading";
            else status = "inProgress";
          }
          return {
            id: sub ? sub.id : tpl.id,
            templateId: tpl.id,
            name: tpl.title,
            courseCode: tpl.courseCode,
            duration: tpl.ttlMinutes || 90,
            totalScore: sub?.maxScore || 100,
            status,
            date: formatDate(sub?.evaluatedAt || sub?.submittedAt || sub?.createdAt),
            score: sub?.score ?? null,
            feedback: sub?.feedback ?? null,
          };
        });

        if (active) {
          setExams(derived);
          setError(null);
        }
      } catch (e) {
        if (active) setError(e instanceof Error ? e.message : "加载考核列表失败");
      } finally {
        if (active) setLoading(false);
      }
    })();
    return () => {
      active = false;
    };
  }, [refreshTick]);

  const handleRefresh = () => {
    setLoading(true);
    setError(null);
    setRefreshTick((t) => t + 1);
  };

  const handleStartExam = async (templateId: string) => {
    setStartingId(templateId);
    setError(null);
    try {
      const res = await fetch(`/api/labs/templates/${encodeURIComponent(templateId)}/start`, {
        method: "POST",
      });
      if (!res.ok) {
        const err = (await res.json().catch(() => ({}))) as { message?: string };
        throw new Error(err.message || `初始化考核环境失败 (${res.status})`);
      }
      router.push(`/student/lab/${templateId}/workspace`);
    } catch (e) {
      setError(e instanceof Error ? e.message : "进入考核失败");
    } finally {
      setStartingId(null);
    }
  };

  const filtered = useMemo(
    () =>
      exams.filter((exam) => {
        const q = search.trim().toLowerCase();
        const matchSearch =
          !q ||
          exam.name.toLowerCase().includes(q) ||
          exam.courseCode.toLowerCase().includes(q);
        const matchFilter = activeFilter === "all" || exam.status === activeFilter;
        return matchSearch && matchFilter;
      }),
    [exams, search, activeFilter]
  );

  const stats = useMemo(
    () => ({
      total: exams.length,
      upcoming: exams.filter((e) => e.status === "upcoming").length,
      inProgress: exams.filter((e) => e.status === "inProgress" || e.status === "grading").length,
      completed: exams.filter((e) => e.status === "completed").length,
    }),
    [exams]
  );

  return (
    <div className="space-y-6">
      <div className="grid grid-cols-2 gap-4 sm:grid-cols-4">
        {[
          { label: t("exam.stats.total"), value: stats.total, color: "text-foreground" },
          { label: t("exam.stats.upcoming"), value: stats.upcoming, color: "text-blue-600" },
          { label: t("exam.stats.inProgress"), value: stats.inProgress, color: "text-green-600" },
          { label: t("exam.stats.completed"), value: stats.completed, color: "text-gray-600" },
        ].map((stat) => (
          <Card key={stat.label} size="sm">
            <CardContent className="flex items-center gap-3">
              <div>
                <p className={cn("text-2xl font-bold", stat.color)}>{stat.value}</p>
                <p className="text-xs text-muted-foreground">{stat.label}</p>
              </div>
            </CardContent>
          </Card>
        ))}
      </div>

      {error && (
        <div className="rounded-lg border border-destructive/40 bg-destructive/5 px-4 py-3 text-sm text-destructive">
          {error}
        </div>
      )}

      <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
        <div className="relative max-w-sm flex-1">
          <Search className="absolute left-2.5 top-1/2 size-4 -translate-y-1/2 text-muted-foreground" />
          <Input
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            placeholder={t("exam.searchPlaceholder")}
            className="pl-9"
          />
        </div>

        <div className="flex flex-wrap items-center gap-1.5">
          {FILTERS.map((f) => (
            <Button
              key={f.status}
              variant={activeFilter === f.status ? "default" : "ghost"}
              size="sm"
              onClick={() => setActiveFilter(f.status)}
            >
              {t(f.key)}
            </Button>
          ))}
          <Button variant="outline" size="sm" onClick={handleRefresh} disabled={loading}>
            <RefreshCw className={cn("size-3.5", loading && "animate-spin")} />
          </Button>
        </div>
      </div>

      {loading ? (
        <Card>
          <CardContent className="flex items-center justify-center py-16 text-sm text-muted-foreground">
            <RefreshCw className="mr-2 size-4 animate-spin" />
            正在同步在线实训考核任务...
          </CardContent>
        </Card>
      ) : filtered.length === 0 ? (
        <Card>
          <CardContent className="flex flex-col items-center justify-center py-16">
            <ClipboardCheck className="mb-3 size-10 text-muted-foreground/40" />
            <p className="text-sm text-muted-foreground">{t("exam.empty")}</p>
          </CardContent>
        </Card>
      ) : (
        <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
          {filtered.map((exam) => {
            const statusLabel = t(STATUS_LABEL[exam.status]);
            const isStarting = startingId === exam.templateId;
            return (
              <Card
                key={exam.id}
                className={cn(
                  "transition-shadow hover:shadow-md",
                  exam.status === "inProgress" && "ring-2 ring-green-500/30"
                )}
              >
                <CardHeader>
                  <div className="flex items-start justify-between gap-2">
                    <div>
                      <CardTitle className="text-base leading-snug">{exam.name}</CardTitle>
                      <p className="mt-1 text-xs text-muted-foreground">{exam.courseCode}</p>
                    </div>
                    <Badge className={cn("shrink-0 text-[11px]", STATUS_STYLE[exam.status])}>
                      {statusLabel}
                    </Badge>
                  </div>
                </CardHeader>

                <CardContent className="space-y-4">
                  <div className="grid grid-cols-2 gap-2.5">
                    <div className="flex items-center gap-2 text-sm text-muted-foreground">
                      <Clock className="size-3.5 shrink-0" />
                      <span>
                        {exam.duration}
                        {t("exam.unit.minutes")}
                      </span>
                    </div>

                    <div className="flex items-center gap-2 text-sm text-muted-foreground">
                      <Award className="size-3.5 shrink-0" />
                      <span>
                        {t("exam.label.totalScore")} {exam.totalScore}
                        {t("exam.unit.points")}
                      </span>
                    </div>

                    <div className="col-span-2 flex items-center gap-2 text-sm text-muted-foreground">
                      {exam.status === "completed" ? (
                        <>
                          <Award className="size-3.5 shrink-0 text-amber-500" />
                          <span className="font-medium text-foreground">
                            {t("exam.label.score")}{" "}
                            <span className="text-lg text-primary">{exam.score ?? 0}</span>
                            <span className="text-muted-foreground">
                              {" "}
                              / {exam.totalScore}
                              {t("exam.unit.points")}
                            </span>
                          </span>
                        </>
                      ) : exam.status === "grading" ? (
                        <>
                          <Clock className="size-3.5 shrink-0 text-amber-500" />
                          <span>{t("exam.label.pendingReview")}</span>
                        </>
                      ) : exam.date ? (
                        <>
                          <Calendar className="size-3.5 shrink-0" />
                          <span>最近活动：{exam.date}</span>
                        </>
                      ) : (
                        <>
                          <Calendar className="size-3.5 shrink-0" />
                          <span>已开放，随时可进入作答</span>
                        </>
                      )}
                    </div>
                  </div>

                  {exam.status === "upcoming" && (
                    <Button
                      className="w-full"
                      size="sm"
                      disabled={isStarting}
                      onClick={() => void handleStartExam(exam.templateId)}
                    >
                      {isStarting ? "启动环境中..." : t("exam.action.enter")}
                      <ArrowRight className="ml-1 size-3.5" />
                    </Button>
                  )}
                  {exam.status === "inProgress" && (
                    <Link href={`/student/lab/${exam.templateId}/workspace`} className="block">
                      <Button className="w-full" size="sm">
                        继续考核作答
                        <ArrowRight className="ml-1 size-3.5" />
                      </Button>
                    </Link>
                  )}
                  {(exam.status === "completed" || exam.status === "grading") && (
                    <Link href={`/student/lab/${exam.templateId}`} className="block">
                      <Button variant="outline" className="w-full" size="sm">
                        {exam.status === "completed" ? t("exam.action.viewResult") : "查看提交状态"}
                        <ArrowRight className="ml-1 size-3.5" />
                      </Button>
                    </Link>
                  )}
                </CardContent>
              </Card>
            );
          })}
        </div>
      )}
    </div>
  );
}
