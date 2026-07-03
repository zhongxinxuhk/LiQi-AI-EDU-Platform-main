"use client";

import { useState } from "react";
import { useTranslations } from "@/lib/static-translations";
import { Link } from "@/lib/navigation";
import { cn } from "@/lib/utils";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { LAB_EXPERIMENTS, type LabStatus, type LabType } from "@/lib/student-labs";
import {
  FlaskConical,
  Search,
  Code,
  Cpu,
  Database,
  Clock,
  ArrowRight,
  Layers,
} from "lucide-react";

/* ── 筛选标签 ── */
const FILTERS: { key: string; value: LabType | "all" }[] = [
  { key: "lab.filter.all", value: "all" },
  { key: "lab.filter.coding", value: "coding" },
  { key: "lab.filter.training", value: "training" },
  { key: "lab.filter.data", value: "data" },
];

/* ── 类型 → 图标映射 ── */
const TYPE_ICON: Record<LabType, React.ElementType> = {
  coding: Code,
  training: Cpu,
  data: Database,
};

/* ── 环境图标 ── */
function EnvironmentIcon({ env }: { env: string }) {
  if (env === "VSCode Web") return <Code className="size-3.5" />;
  if (env === "终端") return <Cpu className="size-3.5" />;
  return <FlaskConical className="size-3.5" />;
}

/* ── 状态 → Badge 样式映射 ── */
const STATUS_STYLE: Record<LabStatus, string> = {
  available: "bg-zinc-100 text-zinc-700 dark:bg-zinc-900 dark:text-zinc-300",
  inProgress: "bg-emerald-50 text-emerald-700 dark:bg-emerald-950 dark:text-emerald-300",
  completed: "bg-zinc-100 text-zinc-600 dark:bg-zinc-900 dark:text-zinc-400",
  expired: "bg-red-50 text-red-700 dark:bg-red-950 dark:text-red-300",
};

export default function LabContent() {
  const t = useTranslations("Student");
  const [search, setSearch] = useState("");
  const [filter, setFilter] = useState<LabType | "all">("all");

  const filtered = LAB_EXPERIMENTS.filter((exp) => {
    const matchSearch = exp.name.toLowerCase().includes(search.toLowerCase());
    const matchFilter = filter === "all" || exp.type === filter;
    return matchSearch && matchFilter;
  });

  return (
    <div className="space-y-6">
      <div className="flex flex-col gap-2">
        <div className="inline-flex w-fit items-center gap-2 rounded-full border bg-card/70 px-3 py-1 text-xs text-muted-foreground shadow-sm">
          <Layers className="size-3.5 text-primary" />
          实验详情 · 实验模块 · 工具门户
        </div>
        <div>
          <h1 className="text-2xl font-semibold tracking-tight">{t("lab.title")}</h1>
          <p className="mt-1 text-sm text-muted-foreground">{t("lab.subtitle")}</p>
        </div>
      </div>

      {/* ── 搜索 + 筛选 ── */}
      <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
        <div className="relative w-full max-w-sm">
          <Search className="absolute left-2.5 top-1/2 size-4 -translate-y-1/2 text-muted-foreground" />
          <Input
            placeholder={t("lab.searchPlaceholder")}
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            className="pl-8"
          />
        </div>
        <div className="flex gap-2">
          {FILTERS.map((f) => (
            <Button
              key={f.value}
              variant={filter === f.value ? "default" : "outline"}
              size="sm"
              onClick={() => setFilter(f.value)}
            >
              {t(f.key)}
            </Button>
          ))}
        </div>
      </div>

      {/* ── 实验卡片网格 ── */}
      {filtered.length === 0 ? (
        <div className="flex flex-col items-center justify-center py-20 text-muted-foreground">
          <FlaskConical className="mb-4 size-12 opacity-30" />
          <p className="text-sm">暂无匹配的实验</p>
        </div>
      ) : (
        <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-3">
          {filtered.map((exp) => {
            const TypeIcon = TYPE_ICON[exp.type];
            return (
              <Card key={exp.id} className="card-hover-glow group transition-all hover:-translate-y-0.5 hover:shadow-md">
                <CardHeader className="flex flex-row items-start justify-between gap-2 pb-2">
                  <div className="flex items-center gap-2.5">
                    <div className="flex size-9 shrink-0 items-center justify-center rounded-lg bg-primary/10">
                      <TypeIcon className="size-4.5 text-primary" />
                    </div>
                    <CardTitle className="text-sm font-medium leading-snug">
                      {exp.name}
                    </CardTitle>
                  </div>
                  <Badge
                    className={cn("shrink-0 text-[11px] font-medium border-0", STATUS_STYLE[exp.status])}
                  >
                    {t(`lab.status.${exp.status}`)}
                  </Badge>
                </CardHeader>
                <CardContent className="space-y-3">
                  <p className="line-clamp-2 min-h-10 text-xs leading-relaxed text-muted-foreground">
                    {exp.summary}
                  </p>
                  <div>
                    <div className="mb-1.5 flex items-center justify-between text-[11px] text-muted-foreground">
                      <span>完成进度</span>
                      <span>{exp.progress}%</span>
                    </div>
                    <div className="h-1.5 overflow-hidden rounded-full bg-muted">
                      <div
                        className="h-full rounded-full bg-primary transition-all"
                        style={{ width: `${exp.progress}%` }}
                      />
                    </div>
                  </div>
                  {/* 元信息行 */}
                  <div className="flex flex-wrap items-center gap-x-4 gap-y-1 text-xs text-muted-foreground">
                    {/* 实验类型标签 */}
                    <Badge variant="secondary" className="text-[10px]">
                      {t(`lab.filter.${exp.type}`)}
                    </Badge>
                    {/* 实验环境 */}
                    <span className="inline-flex items-center gap-1">
                      <EnvironmentIcon env={exp.environment} />
                      {exp.environment}
                    </span>
                    {/* 截止时间 */}
                    <span className="inline-flex items-center gap-1">
                      <Clock className="size-3.5" />
                      {t("lab.deadline")}：{exp.deadline}
                    </span>
                  </div>
                  {/* 操作按钮 */}
                  <div className="pt-1">
                    <Link
                      href={`/student/lab/${exp.id}`}
                      className="inline-flex h-8 w-full items-center justify-center gap-1.5 rounded-lg border border-border bg-background px-2.5 text-sm font-medium hover:bg-muted"
                    >
                      实验详情
                      <ArrowRight className="size-3.5" />
                    </Link>
                  </div>
                </CardContent>
              </Card>
            );
          })}
        </div>
      )}
    </div>
  );
}
