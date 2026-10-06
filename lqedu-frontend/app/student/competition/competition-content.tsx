"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { getTranslations } from "@/lib/static-translations";
import {
  Trophy,
  Search,
  Users,
  Calendar,
  Award,
  ArrowRight,
  Loader2,
  AlertCircle,
} from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { NotIntegratedNote } from "@/components/student/preference-feedback";
import { cn } from "@/lib/utils";

/*
 * 竞赛项目（真实数据）。
 *
 * 数据来自 GET /api/student/competitions（BFF 用会话身份填充 studentId）：后端返回
 * 全部竞赛（校级 / 平台级活动，无班级维度）并按「报名中 → 进行中 → 已结束」排序。
 * 报名 / 作品提交 / 评审均未接入（后端 notIntegrated 声明），写入口一律置灰 + title；
 * 页面不含任何演示竞赛数据。
 */

/* ── 类型定义 ── */
type CompetitionStatus = "registering" | "ongoing" | "ended";

/** 后端状态（枚举名）→ 页面状态；未知值不进入渲染（契约校验降级掉该行）。 */
const SERVER_STATUS: Record<string, CompetitionStatus> = {
  REGISTERING: "registering",
  ONGOING: "ongoing",
  ENDED: "ended",
};

interface Competition {
  id: string;
  title: string;
  description: string | null;
  status: CompetitionStatus;
  minTeamSize: number;
  maxTeamSize: number;
  registerDeadline: string | null;
}

type CompetitionsPayload = {
  competitions?: unknown;
  notIntegrated?: unknown;
  message?: unknown;
};

/**
 * 渲染侧契约边界：渲染期会被解引用的字段必须全部校验
 * （缺 id / 标题 / 团队规模或状态无法归类 → 丢弃该行，不崩整页）。
 */
function readCompetitions(value: unknown): Competition[] {
  if (!Array.isArray(value)) {
    return [];
  }
  const competitions: Competition[] = [];
  for (const item of value) {
    if (!item || typeof item !== "object") continue;
    const source = item as Record<string, unknown>;
    const status =
      typeof source.status === "string" ? SERVER_STATUS[source.status] : undefined;
    if (!status) continue;
    if (typeof source.id !== "string" || typeof source.title !== "string") continue;
    if (
      typeof source.minTeamSize !== "number" ||
      typeof source.maxTeamSize !== "number"
    ) {
      continue;
    }
    competitions.push({
      id: source.id,
      title: source.title,
      description: typeof source.description === "string" ? source.description : null,
      status,
      minTeamSize: source.minTeamSize,
      maxTeamSize: source.maxTeamSize,
      registerDeadline:
        typeof source.registerDeadline === "string" ? source.registerDeadline : null,
    });
  }
  return competitions;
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

/* ── 筛选项配置（纯展示配置，不含竞赛数据） ── */
const FILTERS: { key: string; status: CompetitionStatus | "all" }[] = [
  { key: "filter.all", status: "all" },
  { key: "filter.registering", status: "registering" },
  { key: "filter.ongoing", status: "ongoing" },
  { key: "filter.ended", status: "ended" },
];

const STATUS_LABEL: Record<CompetitionStatus, string> = {
  registering: "status.registering",
  ongoing: "status.ongoing",
  ended: "status.ended",
};

/* ── 装饰配色（展示常量：原版 4 色循环，按列表序位取用） ── */
const COLOR_SCHEMES = [
  {
    bg: "bg-blue-100 dark:bg-blue-950",
    icon: "text-blue-600 dark:text-blue-400",
    border: "border-blue-200 dark:border-blue-800",
  },
  {
    bg: "bg-green-100 dark:bg-green-950",
    icon: "text-green-600 dark:text-green-400",
    border: "border-green-200 dark:border-green-800",
  },
  {
    bg: "bg-purple-100 dark:bg-purple-950",
    icon: "text-purple-600 dark:text-purple-400",
    border: "border-purple-200 dark:border-purple-800",
  },
  {
    bg: "bg-orange-100 dark:bg-orange-950",
    icon: "text-orange-600 dark:text-orange-400",
    border: "border-orange-200 dark:border-orange-800",
  },
] as const;

const STATUS_BADGE_VARIANT: Record<
  CompetitionStatus,
  "default" | "secondary" | "outline"
> = {
  registering: "default",
  ongoing: "secondary",
  ended: "outline",
};

/* ── 主组件 ── */
export function CompetitionContent() {
  const t = getTranslations("Student.competition");
  const [competitions, setCompetitions] = useState<Competition[]>([]);
  const [notIntegrated, setNotIntegrated] = useState<string[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [activeFilter, setActiveFilter] = useState<CompetitionStatus | "all">("all");
  const [searchQuery, setSearchQuery] = useState("");

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const response = await fetch("/api/student/competitions", { cache: "no-store" });
      const payload = (await response.json().catch(() => null)) as CompetitionsPayload | null;
      if (!response.ok) {
        throw new Error(
          typeof payload?.message === "string" ? payload.message : t("loadFailed"),
        );
      }
      setCompetitions(readCompetitions(payload?.competitions));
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
    // （与考试 / 课表页面保持一致的写法）。
    const timer = window.setTimeout(() => {
      void load();
    }, 0);
    return () => window.clearTimeout(timer);
  }, [load]);

  /* 筛选逻辑（列表已全量取回，本地过滤即真实过滤） */
  const filtered = useMemo(() => {
    return competitions.filter((item) => {
      const matchesSearch = item.title
        .toLowerCase()
        .includes(searchQuery.toLowerCase());
      const matchesFilter =
        activeFilter === "all" || item.status === activeFilter;
      return matchesSearch && matchesFilter;
    });
  }, [competitions, searchQuery, activeFilter]);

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
      {/* ── 搜索与筛选 ── */}
      <div className="flex flex-col gap-3 sm:flex-row sm:items-center">
        <div className="relative flex-1">
          <Search className="absolute left-3 top-1/2 size-4 -translate-y-1/2 text-muted-foreground" />
          <Input
            placeholder={t("searchPlaceholder")}
            className="h-9 pl-9"
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
          />
        </div>
        <div className="flex gap-2">
          {FILTERS.map((f) => (
            <Button
              key={f.status}
              variant={activeFilter === f.status ? "default" : "outline"}
              size="sm"
              onClick={() => setActiveFilter(f.status)}
            >
              {t(f.key)}
            </Button>
          ))}
        </div>
      </div>

      {/* ── 竞赛卡片网格 ── */}
      {filtered.length === 0 ? (
        <div className="flex flex-col items-center justify-center rounded-xl border border-dashed py-16 text-muted-foreground">
          <Trophy className="mb-3 size-10 opacity-40" />
          <p className="text-sm">{t("empty")}</p>
        </div>
      ) : (
        <div className="grid gap-5 sm:grid-cols-2">
          {filtered.map((comp, index) => (
            <CompetitionCard
              key={comp.id}
              competition={comp}
              color={COLOR_SCHEMES[index % COLOR_SCHEMES.length]}
              t={t}
            />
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

/* ── 单张竞赛卡片 ── */
function CompetitionCard({
  competition,
  color,
  t,
}: {
  competition: Competition;
  color: (typeof COLOR_SCHEMES)[number];
  t: ReturnType<typeof getTranslations>;
}) {
  const teamLabel =
    competition.minTeamSize === 1 && competition.maxTeamSize === 1
      ? t("team.personal")
      : t("team.range", {
          min: competition.minTeamSize,
          max: competition.maxTeamSize,
        });

  return (
    <Card
      className={cn(
        "group overflow-hidden transition-shadow hover:shadow-lg",
        color.border
      )}
    >
      {/* 彩色顶部装饰 */}
      <div className={cn("flex h-3 items-center", color.bg)} />

      <CardHeader className="flex-row items-start justify-between gap-3">
        <div className="flex items-center gap-3">
          <div
            className={cn(
              "flex size-10 shrink-0 items-center justify-center rounded-lg",
              color.bg
            )}
          >
            <Trophy className={cn("size-5", color.icon)} />
          </div>
          <CardTitle className="text-base leading-snug">
            {competition.title}
          </CardTitle>
        </div>
        <Badge
          variant={STATUS_BADGE_VARIANT[competition.status]}
          className="shrink-0"
        >
          {t(STATUS_LABEL[competition.status])}
        </Badge>
      </CardHeader>

      <CardContent className="space-y-4">
        {/* 描述 */}
        {competition.description !== null && (
          <p className="text-sm text-muted-foreground leading-relaxed">
            {competition.description}
          </p>
        )}

        {/* 元信息 */}
        <div className="flex flex-wrap items-center gap-4 text-xs text-muted-foreground">
          <span className="flex items-center gap-1.5">
            <Users className="size-3.5" />
            {teamLabel}
          </span>
          {competition.registerDeadline !== null && (
            <span className="flex items-center gap-1.5">
              <Calendar className="size-3.5" />
              {t("registerDeadline")}：{formatDate(competition.registerDeadline)}
            </span>
          )}
        </div>

        {/* 操作按钮：报名 / 详情均未接入，置灰并注明口径 */}
        {competition.status === "registering" ? (
          <Button
            size="sm"
            className="w-full justify-between"
            disabled
            title={t("actionUnavailable")}
          >
            <span className="flex items-center gap-1.5">
              <Award className="size-3.5" />
              {t("action.register")}
            </span>
            <ArrowRight className="size-3.5 transition-transform group-hover:translate-x-0.5" />
          </Button>
        ) : (
          <Button
            variant="outline"
            size="sm"
            className="w-full justify-between"
            disabled
            title={t("actionUnavailable")}
          >
            {t("action.viewDetails")}
            <ArrowRight className="size-3.5 transition-transform group-hover:translate-x-0.5" />
          </Button>
        )}
      </CardContent>
    </Card>
  );
}
