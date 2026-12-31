"use client";

import { useEffect, useMemo, useState } from "react";
import Link from "next/link";
import { useRouter } from "@/lib/navigation";
import { useTranslations } from "@/lib/static-translations";
import {
  Trophy,
  Search,
  Cpu,
  Clock,
  Award,
  ArrowRight,
  RefreshCw,
} from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { cn } from "@/lib/utils";

type StatusFilter = "all" | "registering" | "ongoing" | "ended";

interface LabTemplateDto {
  id: string;
  title: string;
  courseCode: string;
  description: string;
  cpuCores: number;
  memoryMb: number;
  gpuCount: number;
  ttlMinutes: number;
}

interface LabSubmissionDto {
  id: string;
  templateId: string;
  status: string;
  score: number | null;
  maxScore: number;
}

interface ChallengeItem {
  id: string;
  title: string;
  courseCode: string;
  status: "registering" | "ongoing" | "ended";
  spec: string;
  ttlMinutes: number;
  description: string;
  scoreText: string | null;
  paletteIndex: number;
}

const PALETTES = [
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
];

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
  const router = useRouter();
  const [activeFilter, setActiveFilter] = useState<StatusFilter>("all");
  const [searchQuery, setSearchQuery] = useState("");
  const [items, setItems] = useState<ChallengeItem[]>([]);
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
          if (active) setError(`加载实训挑战赛题失败 (${res.status})`);
          return;
        }
        const data = (await res.json()) as {
          templates?: LabTemplateDto[];
          submissions?: LabSubmissionDto[];
        };
        const subMap = new Map<string, LabSubmissionDto>();
        for (const sub of data.submissions ?? []) {
          if (!subMap.has(sub.templateId)) subMap.set(sub.templateId, sub);
        }

        const mapped: ChallengeItem[] = (data.templates ?? []).map((tpl, idx) => {
          const sub = subMap.get(tpl.id);
          let status: "registering" | "ongoing" | "ended" = "registering";
          if (sub) {
            status = sub.status === "GRADED" ? "ended" : "ongoing";
          }
          const memGb = (tpl.memoryMb / 1024).toFixed(tpl.memoryMb % 1024 === 0 ? 0 : 1);
          const spec =
            tpl.gpuCount > 0
              ? `${tpl.cpuCores}C / ${memGb}G / ${tpl.gpuCount} GPU`
              : `${tpl.cpuCores}C / ${memGb}G CPU`;
          return {
            id: tpl.id,
            title: tpl.title,
            courseCode: tpl.courseCode,
            status,
            spec,
            ttlMinutes: tpl.ttlMinutes || 90,
            description: tpl.description || "基于平台容器与自动评测引擎开展实战评分挑战。",
            scoreText: sub?.score != null ? `已获成绩 ${sub.score}/${sub.maxScore}` : null,
            paletteIndex: idx % PALETTES.length,
          };
        });

        if (active) {
          setItems(mapped);
          setError(null);
        }
      } catch (e) {
        if (active) setError(e instanceof Error ? e.message : "加载赛题失败");
      } finally {
        if (active) setLoading(false);
      }
    })();
    return () => {
      active = false;
    };
  }, [refreshTick]);

  const handleJoinChallenge = async (templateId: string) => {
    setStartingId(templateId);
    setError(null);
    try {
      const res = await fetch(`/api/labs/templates/${encodeURIComponent(templateId)}/start`, {
        method: "POST",
      });
      if (!res.ok) {
        const err = (await res.json().catch(() => ({}))) as { message?: string };
        setError(err.message || `启动赛题环境失败 (${res.status})`);
        return;
      }
      router.push(`/student/lab/${templateId}/workspace`);
    } catch (e) {
      setError(e instanceof Error ? e.message : "启动赛题环境失败");
    } finally {
      setStartingId(null);
    }
  };

  const filtered = useMemo(
    () =>
      items.filter((item) => {
        const q = searchQuery.trim().toLowerCase();
        const matchesSearch =
          !q ||
          item.title.toLowerCase().includes(q) ||
          item.courseCode.toLowerCase().includes(q);
        const matchesFilter = activeFilter === "all" || item.status === activeFilter;
        return matchesSearch && matchesFilter;
      }),
    [items, searchQuery, activeFilter]
  );

  return (
    <div className="space-y-6">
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
        <div className="flex flex-wrap gap-2">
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
          <Button
            variant="outline"
            size="sm"
            disabled={loading}
            onClick={() => {
              setLoading(true);
              setRefreshTick((v) => v + 1);
            }}
          >
            <RefreshCw className={cn("size-3.5", loading && "animate-spin")} />
          </Button>
        </div>
      </div>

      {error && (
        <div className="rounded-lg border border-destructive/40 bg-destructive/5 px-4 py-3 text-sm text-destructive">
          {error}
        </div>
      )}

      {loading ? (
        <div className="flex items-center justify-center rounded-xl border py-16 text-sm text-muted-foreground">
          <RefreshCw className="mr-2 size-4 animate-spin" />
          正在同步实训挑战赛题...
        </div>
      ) : filtered.length === 0 ? (
        <div className="flex flex-col items-center justify-center rounded-xl border border-dashed py-16 text-muted-foreground">
          <Trophy className="mb-3 size-10 opacity-40" />
          <p className="text-sm">{t("competition.empty")}</p>
        </div>
      ) : (
        <div className="grid gap-5 sm:grid-cols-2">
          {filtered.map((comp) => {
            const palette = PALETTES[comp.paletteIndex];
            const isStarting = startingId === comp.id;
            return (
              <Card
                key={comp.id}
                className={cn("group overflow-hidden transition-shadow hover:shadow-lg", palette.border)}
              >
                <div className={cn("flex h-3 items-center", palette.bg)} />

                <CardHeader className="flex-row items-start justify-between gap-3">
                  <div className="flex items-center gap-3">
                    <div
                      className={cn(
                        "flex size-10 shrink-0 items-center justify-center rounded-lg",
                        palette.bg
                      )}
                    >
                      <Trophy className={cn("size-5", palette.icon)} />
                    </div>
                    <div>
                      <CardTitle className="text-base leading-snug">{comp.title}</CardTitle>
                      <p className="mt-0.5 text-xs text-muted-foreground">{comp.courseCode}</p>
                    </div>
                  </div>
                  <Badge variant={STATUS_BADGE_VARIANT[comp.status]} className="shrink-0">
                    {t(`competition.status.${comp.status}`)}
                  </Badge>
                </CardHeader>

                <CardContent className="space-y-4">
                  <p className="text-sm leading-relaxed text-muted-foreground">{comp.description}</p>

                  <div className="flex flex-wrap items-center gap-4 text-xs text-muted-foreground">
                    <span className="flex items-center gap-1.5">
                      <Cpu className="size-3.5" />
                      算力配额：{comp.spec}
                    </span>
                    <span className="flex items-center gap-1.5">
                      <Clock className="size-3.5" />
                      限时：{comp.ttlMinutes} 分钟
                    </span>
                    {comp.scoreText && (
                      <span className="font-medium text-primary">{comp.scoreText}</span>
                    )}
                  </div>

                  {comp.status === "registering" ? (
                    <Button
                      size="sm"
                      className="w-full justify-between"
                      disabled={isStarting}
                      onClick={() => void handleJoinChallenge(comp.id)}
                    >
                      <span className="flex items-center gap-1.5">
                        <Award className="size-3.5" />
                        {isStarting ? "启动环境中..." : "参与挑战并启动环境"}
                      </span>
                      <ArrowRight className="size-3.5 transition-transform group-hover:translate-x-0.5" />
                    </Button>
                  ) : (
                    <Link
                      href={
                        comp.status === "ongoing"
                          ? `/student/lab/${comp.id}/workspace`
                          : `/student/lab/${comp.id}`
                      }
                      className="block"
                    >
                      <Button variant="outline" size="sm" className="w-full justify-between">
                        {comp.status === "ongoing" ? "进入挑战工作空间" : t("competition.viewDetails")}
                        <ArrowRight className="size-3.5 transition-transform group-hover:translate-x-0.5" />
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
