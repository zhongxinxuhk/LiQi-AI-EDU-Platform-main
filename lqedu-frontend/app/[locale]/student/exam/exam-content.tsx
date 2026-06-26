"use client";

import { useState } from "react";
import { useTranslations } from "next-intl";
import {
  ClipboardCheck,
  Search,
  Clock,
  Calendar,
  Award,
  ArrowRight,
} from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { cn } from "@/lib/utils";

/* ── 类型定义 ── */
type ExamStatus = "upcoming" | "inProgress" | "completed" | "grading";

interface Exam {
  id: string;
  name: string;
  duration: number;
  totalScore: number;
  status: ExamStatus;
  date?: string;
  score?: number;
}

/* ── 模拟考试数据 ── */
const EXAMS: Exam[] = [
  {
    id: "1",
    name: "深度学习期末考试",
    duration: 120,
    totalScore: 100,
    status: "upcoming",
    date: "2026-07-05",
  },
  {
    id: "2",
    name: "Python 编程测验",
    duration: 60,
    totalScore: 50,
    status: "inProgress",
    date: "2026-06-27",
  },
  {
    id: "3",
    name: "机器学习期中考试",
    duration: 90,
    totalScore: 100,
    status: "completed",
    score: 87,
  },
  {
    id: "4",
    name: "大模型应用开发报告",
    duration: 180,
    totalScore: 100,
    status: "completed",
    score: 92,
  },
  {
    id: "5",
    name: "计算机视觉实验考核",
    duration: 90,
    totalScore: 50,
    status: "upcoming",
    date: "2026-07-10",
  },
  {
    id: "6",
    name: "NLP 综合实训评估",
    duration: 120,
    totalScore: 100,
    status: "grading",
  },
];

/* ── 筛选项配置 ── */
const FILTERS: { key: string; status: ExamStatus | "all" }[] = [
  { key: "exam.filter.all", status: "all" },
  { key: "exam.filter.upcoming", status: "upcoming" },
  { key: "exam.filter.inProgress", status: "inProgress" },
  { key: "exam.filter.completed", status: "completed" },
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
  upcoming: "exam.status.upcoming",
  inProgress: "exam.status.inProgress",
  completed: "exam.status.completed",
  grading: "exam.status.grading",
};

/* ── 主组件 ── */
export function ExamContent() {
  const t = useTranslations("Student");
  const [search, setSearch] = useState("");
  const [activeFilter, setActiveFilter] = useState<ExamStatus | "all">("all");

  /* 筛选逻辑 */
  const filtered = EXAMS.filter((exam) => {
    const matchSearch = exam.name.toLowerCase().includes(search.toLowerCase());
    const matchFilter =
      activeFilter === "all" || exam.status === activeFilter;
    return matchSearch && matchFilter;
  });

  /* 统计卡片 */
  const stats = {
    total: EXAMS.length,
    upcoming: EXAMS.filter((e) => e.status === "upcoming").length,
    inProgress: EXAMS.filter((e) => e.status === "inProgress").length,
    completed: EXAMS.filter((e) => e.status === "completed").length,
  };

  return (
    <div className="mx-auto max-w-6xl space-y-6">
      {/* ── 页头 ── */}
      <div className="flex flex-col gap-1">
        <h1 className="flex items-center gap-3 text-2xl font-bold tracking-tight">
          <div className="flex size-10 items-center justify-center rounded-xl bg-primary/10">
            <ClipboardCheck className="size-5 text-primary" />
          </div>
          {t("exam.title")}
        </h1>
        <p className="ml-[52px] text-sm text-muted-foreground">
          {t("exam.subtitle")}
        </p>
      </div>

      {/* ── 统计概览 ── */}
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
            placeholder={t("exam.searchPlaceholder")}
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
              {t("exam.empty")}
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
    </div>
  );
}

/* ── 单张考试卡片 ── */
function ExamCard({
  exam,
  t,
}: {
  exam: Exam;
  t: ReturnType<typeof useTranslations>;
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
              {t("exam.unit.minutes")}
            </span>
          </div>

          {/* 满分 */}
          <div className="flex items-center gap-2 text-sm text-muted-foreground">
            <Award className="size-3.5 shrink-0" />
            <span>
              {t("exam.label.totalScore")} {exam.totalScore}
              {t("exam.unit.points")}
            </span>
          </div>

          {/* 日期 / 得分 */}
          <div className="col-span-2 flex items-center gap-2 text-sm text-muted-foreground">
            {exam.status === "completed" ? (
              <>
                <Award className="size-3.5 shrink-0 text-amber-500" />
                <span className="font-medium text-foreground">
                  {t("exam.label.score")}{" "}
                  <span className="text-lg text-primary">
                    {exam.score}
                  </span>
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
                <span>
                  {t("exam.label.startTime")} {exam.date}
                </span>
              </>
            ) : null}
          </div>
        </div>

        {/* 操作按钮 */}
        {exam.status === "upcoming" && (
          <Button className="w-full" size="sm">
            {t("exam.action.enter")}
            <ArrowRight className="ml-1 size-3.5" />
          </Button>
        )}
        {exam.status === "inProgress" && (
          <Button className="w-full" size="sm">
            {t("exam.action.enter")}
            <ArrowRight className="ml-1 size-3.5" />
          </Button>
        )}
        {exam.status === "completed" && (
          <Button variant="outline" className="w-full" size="sm">
            {t("exam.action.viewResult")}
            <ArrowRight className="ml-1 size-3.5" />
          </Button>
        )}
        {exam.status === "grading" && (
          <Button disabled className="w-full" size="sm">
            {t("exam.action.pending")}
          </Button>
        )}
      </CardContent>
    </Card>
  );
}
