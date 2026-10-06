"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { getTranslations } from "@/lib/static-translations";
import {
  AlertCircle,
  ClipboardCheck,
  Search,
  Clock,
  Calendar,
  Award,
  ArrowRight,
  Loader2,
} from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { NotIntegratedNote } from "@/components/student/preference-feedback";
import { cn } from "@/lib/utils";

/*
 * 考试考核（真实数据）。
 *
 * 数据来自 GET /api/student/exams（BFF 用会话身份填充 studentId）：后端按
 * 「课程 ↔ 班级」绑定过滤可见性，并按「时间窗 + 本人提交」推导学生视角状态。
 * 作答 / 判分 / 成绩详情尚未接入（后端 notIntegrated 声明），写入口一律置灰 + title；
 * 页面不含任何演示考试数据。
 */

/* ── 类型定义 ── */
type ExamStatus = "upcoming" | "inProgress" | "completed" | "grading";

/** 后端学生视角状态（枚举名）→ 页面状态；未知值不进入渲染（契约校验降级掉该行）。 */
const SERVER_STATUS: Record<string, ExamStatus> = {
  UPCOMING: "upcoming",
  IN_PROGRESS: "inProgress",
  GRADING: "grading",
  COMPLETED: "completed",
};

interface Exam {
  id: string;
  name: string;
  duration: number;
  totalScore: number;
  status: ExamStatus;
  startAt: string | null;
  score: number | null;
}

type ExamsPayload = {
  exams?: unknown;
  notIntegrated?: unknown;
  message?: unknown;
};

/**
 * 渲染侧契约边界：渲染期会被解引用的字段必须全部校验
 * （缺 id / 标题 / 数值字段或状态无法归类 → 丢弃该行，不崩整页）。
 */
function readExams(value: unknown): Exam[] {
  if (!Array.isArray(value)) {
    return [];
  }
  const exams: Exam[] = [];
  for (const item of value) {
    if (!item || typeof item !== "object") continue;
    const source = item as Record<string, unknown>;
    const status =
      typeof source.status === "string" ? SERVER_STATUS[source.status] : undefined;
    if (!status) continue;
    if (typeof source.id !== "string" || typeof source.title !== "string") continue;
    if (
      typeof source.durationMinutes !== "number" ||
      typeof source.totalScore !== "number"
    ) {
      continue;
    }
    exams.push({
      id: source.id,
      name: source.title,
      duration: source.durationMinutes,
      totalScore: source.totalScore,
      status,
      startAt: typeof source.startAt === "string" ? source.startAt : null,
      score: typeof source.score === "number" ? source.score : null,
    });
  }
  return exams;
}

/** ISO 时间 → 「YYYY-MM-DD」（本地时区；数据取回后客户端渲染，无水合差异）。 */
function formatDate(iso: string): string {
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) {
    return iso;
  }
  const pad = (value: number) => String(value).padStart(2, "0");
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`;
}

/* ── 筛选项配置（纯展示配置，不含考试数据） ── */
const FILTERS: { key: string; status: ExamStatus | "all" }[] = [
  { key: "filter.all", status: "all" },
  { key: "filter.upcoming", status: "upcoming" },
  { key: "filter.inProgress", status: "inProgress" },
  { key: "filter.completed", status: "completed" },
];

/* ── 状态 → Badge 样式映射 ── */
const STATUS_STYLE: Record<ExamStatus, string> = {
  upcoming: "bg-blue-100 text-blue-700 dark:bg-blue-950 dark:text-blue-300",
  inProgress:
    "bg-green-100 text-green-700 dark:bg-green-950 dark:text-green-300",
  completed:
    "bg-gray-100 text-gray-700 dark:bg-gray-800 dark:text-gray-300",
  grading:
    "bg-amber-100 text-amber-700 dark:bg-amber-950 dark:text-amber-300",
};

const STATUS_LABEL: Record<ExamStatus, string> = {
  upcoming: "status.upcoming",
  inProgress: "status.inProgress",
  completed: "status.completed",
  grading: "status.grading",
};

/* ── 主组件 ── */
export function ExamContent() {
  const t = getTranslations("Student.exam");
  const [exams, setExams] = useState<Exam[]>([]);
  const [notIntegrated, setNotIntegrated] = useState<string[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [search, setSearch] = useState("");
  const [activeFilter, setActiveFilter] = useState<ExamStatus | "all">("all");

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const response = await fetch("/api/student/exams", { cache: "no-store" });
      const payload = (await response.json().catch(() => null)) as ExamsPayload | null;
      if (!response.ok) {
        throw new Error(
          typeof payload?.message === "string" ? payload.message : t("loadFailed"),
        );
      }
      setExams(readExams(payload?.exams));
      setNotIntegrated(
        Array.isArray(payload?.notIntegrated)
          ? payload.notIntegrated.filter(
              (item): item is string => typeof item === "string",
            )
          : [],
      );
    } catch (caught) {
      setError(caught instanceof Error ? caught.message : t("loadFailed"));
    } finally {
      setLoading(false);
    }
  }, [t]);

  useEffect(() => {
    // 延迟到下一轮事件循环，避免在 effect 内同步 setState 触发级联渲染
    // （与课表 / 工作台保持一致的写法）。
    const timer = window.setTimeout(() => {
      void load();
    }, 0);
    return () => window.clearTimeout(timer);
  }, [load]);

  /* 筛选逻辑（列表已全量取回，本地过滤即真实过滤） */
  const filtered = useMemo(() => {
    return exams.filter((exam) => {
      const matchSearch = exam.name.toLowerCase().includes(search.toLowerCase());
      const matchFilter = activeFilter === "all" || exam.status === activeFilter;
      return matchSearch && matchFilter;
    });
  }, [exams, search, activeFilter]);

  /* 统计卡片（基于全量列表，不用截断数据冒充） */
  const stats = useMemo(
    () => ({
      total: exams.length,
      upcoming: exams.filter((exam) => exam.status === "upcoming").length,
      inProgress: exams.filter((exam) => exam.status === "inProgress").length,
      completed: exams.filter((exam) => exam.status === "completed").length,
    }),
    [exams],
  );

  if (loading || error !== null) {
    return (
      <div className="space-y-6">
        <Card>
          {loading ? (
            <CardContent className="flex items-center justify-center gap-2 py-16 text-sm text-muted-foreground">
              <Loader2 className="size-4 animate-spin" />
              {t("loading")}
            </CardContent>
          ) : (
            <CardContent className="flex flex-col items-center gap-3 py-12">
              <div className="flex items-center gap-2 text-sm text-destructive">
                <AlertCircle className="size-4" />
                {error}
              </div>
              <Button variant="outline" size="sm" onClick={() => void load()}>
                {t("retry")}
              </Button>
            </CardContent>
          )}
        </Card>
      </div>
    );
  }

  return (
    <div className="space-y-6">
      {/* ── 统计概览 ── */}
      <div className="grid grid-cols-2 gap-4 sm:grid-cols-4">
        {[
          { label: t("stats.total"), value: stats.total, color: "text-foreground" },
          { label: t("stats.upcoming"), value: stats.upcoming, color: "text-blue-600" },
          { label: t("stats.inProgress"), value: stats.inProgress, color: "text-green-600" },
          { label: t("stats.completed"), value: stats.completed, color: "text-gray-600" },
        ].map((stat) => (
          <Card key={stat.label} size="sm">
            <CardContent className="flex items-center gap-3">
              <div>
                <p className={cn("text-2xl font-bold", stat.color)}>
                  {stat.value}
                </p>
                <p className="text-xs text-muted-foreground">{stat.label}</p>
              </div>
            </CardContent>
          </Card>
        ))}
      </div>

      {/* ── 搜索 + 筛选 ── */}
      <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
        {/* 搜索框 */}
        <div className="relative max-w-sm flex-1">
          <Search className="absolute left-2.5 top-1/2 size-4 -translate-y-1/2 text-muted-foreground" />
          <Input
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            placeholder={t("searchPlaceholder")}
            className="pl-9"
          />
        </div>

        {/* 筛选标签 */}
        <div className="flex items-center gap-1.5">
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
        </div>
      </div>

      {/* ── 考试列表 ── */}
      {filtered.length === 0 ? (
        <Card>
          <CardContent className="flex flex-col items-center justify-center py-16">
            <ClipboardCheck className="mb-3 size-10 text-muted-foreground/40" />
            <p className="text-sm text-muted-foreground">
              {t("empty")}
            </p>
          </CardContent>
        </Card>
      ) : (
        <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
          {filtered.map((exam) => (
            <ExamCard key={exam.id} exam={exam} t={t} />
          ))}
        </div>
      )}

      <NotIntegratedNote
        items={notIntegrated}
        badgeLabel={t("notIntegrated")}
        title={t("notIntegratedTitle")}
      />
    </div>
  );
}

/* ── 单张考试卡片 ── */
function ExamCard({
  exam,
  t,
}: {
  exam: Exam;
  t: ReturnType<typeof getTranslations>;
}) {
  const statusLabel = t(STATUS_LABEL[exam.status]);

  return (
    <Card
      className={cn(
        "transition-shadow hover:shadow-md",
        exam.status === "inProgress" && "ring-2 ring-green-500/30"
      )}
    >
      <CardHeader>
        <div className="flex items-start justify-between gap-2">
          <CardTitle className="text-base leading-snug">
            {exam.name}
          </CardTitle>
          <Badge
            className={cn(
              "shrink-0 text-[11px]",
              STATUS_STYLE[exam.status]
            )}
          >
            {statusLabel}
          </Badge>
        </div>
      </CardHeader>

      <CardContent className="space-y-4">
        {/* 考试信息行 */}
        <div className="grid grid-cols-2 gap-2.5">
          {/* 时长 */}
          <div className="flex items-center gap-2 text-sm text-muted-foreground">
            <Clock className="size-3.5 shrink-0" />
            <span>
              {exam.duration}
              {t("unit.minutes")}
            </span>
          </div>

          {/* 满分 */}
          <div className="flex items-center gap-2 text-sm text-muted-foreground">
            <Award className="size-3.5 shrink-0" />
            <span>
              {t("label.totalScore")} {exam.totalScore}
              {t("unit.points")}
            </span>
          </div>

          {/* 日期 / 得分 */}
          <div className="col-span-2 flex items-center gap-2 text-sm text-muted-foreground">
            {exam.status === "completed" ? (
              <>
                <Award className="size-3.5 shrink-0 text-amber-500" />
                <span className="font-medium text-foreground">
                  {t("label.score")}{" "}
                  <span className="text-lg text-primary">
                    {exam.score ?? "—"}
                  </span>
                  <span className="text-muted-foreground">
                    {" "}
                    / {exam.totalScore}
                    {t("unit.points")}
                  </span>
                </span>
              </>
            ) : exam.status === "grading" ? (
              <>
                <Clock className="size-3.5 shrink-0 text-amber-500" />
                <span>{t("label.pendingReview")}</span>
              </>
            ) : exam.startAt ? (
              <>
                <Calendar className="size-3.5 shrink-0" />
                <span>
                  {t("label.startTime")} {formatDate(exam.startAt)}
                </span>
              </>
            ) : null}
          </div>
        </div>

        {/* 操作按钮：作答 / 判分 / 成绩详情均未接入，置灰并注明口径 */}
        {exam.status === "upcoming" && (
          <Button className="w-full" size="sm" disabled title={t("actionUnavailable")}>
            {t("action.enter")}
            <ArrowRight className="ml-1 size-3.5" />
          </Button>
        )}
        {exam.status === "inProgress" && (
          <Button className="w-full" size="sm" disabled title={t("actionUnavailable")}>
            {t("action.enter")}
            <ArrowRight className="ml-1 size-3.5" />
          </Button>
        )}
        {exam.status === "completed" && (
          <Button
            variant="outline"
            className="w-full"
            size="sm"
            disabled
            title={t("actionUnavailable")}
          >
            {t("action.viewResult")}
            <ArrowRight className="ml-1 size-3.5" />
          </Button>
        )}
        {exam.status === "grading" && (
          <Button disabled className="w-full" size="sm">
            {t("action.pending")}
          </Button>
        )}
      </CardContent>
    </Card>
  );
}
