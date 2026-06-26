"use client";

import { useState } from "react";
import { useTranslations } from "next-intl";
import {
  Trophy,
  Search,
  Users,
  Calendar,
  Award,
  ArrowRight,
} from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { cn } from "@/lib/utils";

/* ── 竞赛数据 ── */
const COMPETITIONS = [
  {
    id: "1",
    title: "全国大学生 AI 创新大赛",
    status: "registering" as const,
    teamSize: "团队3-5人",
    deadline: "2026-07-15",
    description: "面向全国高校学生的 AI 创新应用竞赛",
    colorScheme: {
      bg: "bg-blue-100 dark:bg-blue-950",
      icon: "text-blue-600 dark:text-blue-400",
      border: "border-blue-200 dark:border-blue-800",
    },
  },
  {
    id: "2",
    title: "机器学习挑战赛",
    status: "ongoing" as const,
    teamSize: "团队1-3人",
    deadline: "2026-06-01",
    description: "基于真实场景的 ML 建模竞赛",
    colorScheme: {
      bg: "bg-green-100 dark:bg-green-950",
      icon: "text-green-600 dark:text-green-400",
      border: "border-green-200 dark:border-green-800",
    },
  },
  {
    id: "3",
    title: "大模型应用开发赛",
    status: "registering" as const,
    teamSize: "团队2-4人",
    deadline: "2026-08-01",
    description: "构建创新的大模型应用",
    colorScheme: {
      bg: "bg-purple-100 dark:bg-purple-950",
      icon: "text-purple-600 dark:text-purple-400",
      border: "border-purple-200 dark:border-purple-800",
    },
  },
  {
    id: "4",
    title: "数据科学马拉松",
    status: "ended" as const,
    teamSize: "个人",
    deadline: "2026-05-01",
    description: "48小时极限数据挑战",
    colorScheme: {
      bg: "bg-orange-100 dark:bg-orange-950",
      icon: "text-orange-600 dark:text-orange-400",
      border: "border-orange-200 dark:border-orange-800",
    },
  },
];

type StatusFilter = "all" | "registering" | "ongoing" | "ended";

const FILTER_KEYS: StatusFilter[] = ["all", "registering", "ongoing", "ended"];

const STATUS_BADGE_VARIANT: Record<
  StatusFilter,
  "default" | "secondary" | "destructive" | "outline"
> = {
  all: "outline",
  registering: "default",
  ongoing: "secondary",
  ended: "outline",
};

export function CompetitionContent() {
  const t = useTranslations("Student");
  const [activeFilter, setActiveFilter] = useState<StatusFilter>("all");
  const [searchQuery, setSearchQuery] = useState("");

  /* ── 筛选逻辑 ── */
  const filtered = COMPETITIONS.filter((item) => {
    const matchesSearch = item.title
      .toLowerCase()
      .includes(searchQuery.toLowerCase());
    const matchesFilter =
      activeFilter === "all" || item.status === activeFilter;
    return matchesSearch && matchesFilter;
  });

  return (
    <div className="mx-auto max-w-6xl space-y-6">
      {/* ── 页面标题 ── */}
      <div>
        <h1 className="flex items-center gap-2 text-2xl font-bold">
          <Trophy className="size-6 text-primary" />
          {t("competition.title")}
        </h1>
        <p className="mt-1 text-sm text-muted-foreground">
          {t("competition.subtitle")}
        </p>
      </div>

      {/* ── 搜索与筛选 ── */}
      <div className="flex flex-col gap-3 sm:flex-row sm:items-center">
        <div className="relative flex-1">
          <Search className="absolute left-3 top-1/2 size-4 -translate-y-1/2 text-muted-foreground" />
          <Input
            placeholder={t("competition.searchPlaceholder")}
            className="h-9 pl-9"
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
          />
        </div>
        <div className="flex gap-2">
          {FILTER_KEYS.map((key) => (
            <Button
              key={key}
              variant={activeFilter === key ? "default" : "outline"}
              size="sm"
              onClick={() => setActiveFilter(key)}
            >
              {t(`competition.filter.${key}`)}
            </Button>
          ))}
        </div>
      </div>

      {/* ── 竞赛卡片网格 ── */}
      {filtered.length === 0 ? (
        <div className="flex flex-col items-center justify-center rounded-xl border border-dashed py-16 text-muted-foreground">
          <Trophy className="mb-3 size-10 opacity-40" />
          <p className="text-sm">{t("competition.empty")}</p>
        </div>
      ) : (
        <div className="grid gap-5 sm:grid-cols-2">
          {filtered.map((comp) => (
            <Card
              key={comp.id}
              className={cn(
                "group overflow-hidden transition-shadow hover:shadow-lg",
                comp.colorScheme.border
              )}
            >
              {/* 彩色顶部装饰 */}
              <div
                className={cn(
                  "flex h-3 items-center",
                  comp.colorScheme.bg
                )}
              />

              <CardHeader className="flex-row items-start justify-between gap-3">
                <div className="flex items-center gap-3">
                  <div
                    className={cn(
                      "flex size-10 shrink-0 items-center justify-center rounded-lg",
                      comp.colorScheme.bg
                    )}
                  >
                    <Trophy
                      className={cn("size-5", comp.colorScheme.icon)}
                    />
                  </div>
                  <CardTitle className="text-base leading-snug">
                    {comp.title}
                  </CardTitle>
                </div>
                <Badge
                  variant={STATUS_BADGE_VARIANT[comp.status]}
                  className="shrink-0"
                >
                  {t(`competition.status.${comp.status}`)}
                </Badge>
              </CardHeader>

              <CardContent className="space-y-4">
                {/* 描述 */}
                <p className="text-sm text-muted-foreground leading-relaxed">
                  {comp.description}
                </p>

                {/* 元信息 */}
                <div className="flex flex-wrap items-center gap-4 text-xs text-muted-foreground">
                  <span className="flex items-center gap-1.5">
                    <Users className="size-3.5" />
                    {comp.teamSize}
                  </span>
                  <span className="flex items-center gap-1.5">
                    <Calendar className="size-3.5" />
                    {t("competition.registerDeadline")}：{comp.deadline}
                  </span>
                </div>

                {/* 操作按钮 */}
                {comp.status === "registering" ? (
                  <Button
                    size="sm"
                    className="w-full justify-between"
                  >
                    <span className="flex items-center gap-1.5">
                      <Award className="size-3.5" />
                      {t("competition.register")}
                    </span>
                    <ArrowRight className="size-3.5 transition-transform group-hover:translate-x-0.5" />
                  </Button>
                ) : (
                  <Button
                    variant="outline"
                    size="sm"
                    className="w-full justify-between"
                  >
                    {t("competition.viewDetails")}
                    <ArrowRight className="size-3.5 transition-transform group-hover:translate-x-0.5" />
                  </Button>
                )}
              </CardContent>
            </Card>
          ))}
        </div>
      )}
    </div>
  );
}
