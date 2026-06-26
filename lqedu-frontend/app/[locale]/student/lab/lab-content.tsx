"use client";

import { useState } from "react";
import { useTranslations } from "next-intl";
import { cn } from "@/lib/utils";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import {
  FlaskConical,
  Search,
  Code,
  Cpu,
  Database,
  Clock,
  ExternalLink,
} from "lucide-react";

/* ── 实验类型 ── */
type LabType = "coding" | "training" | "data";
type LabStatus = "available" | "inProgress" | "completed" | "expired";

interface LabExperiment {
  id: string;
  name: string;
  type: LabType;
  environment: string;
  deadline: string;
  status: LabStatus;
}

/* ── 模拟实验数据 ── */
const EXPERIMENTS: LabExperiment[] = [
  {
    id: "1",
    name: "Python 基础编程练习",
    type: "coding",
    environment: "JupyterLab",
    deadline: "2026-07-15",
    status: "inProgress",
  },
  {
    id: "2",
    name: "NumPy 数据处理",
    type: "coding",
    environment: "JupyterLab",
    deadline: "2026-06-20",
    status: "completed",
  },
  {
    id: "3",
    name: "线性回归模型训练",
    type: "training",
    environment: "VSCode Web",
    deadline: "2026-07-20",
    status: "inProgress",
  },
  {
    id: "4",
    name: "图像分类 CNN",
    type: "training",
    environment: "JupyterLab",
    deadline: "2026-08-01",
    status: "available",
  },
  {
    id: "5",
    name: "数据可视化分析",
    type: "data",
    environment: "JupyterLab",
    deadline: "2026-06-18",
    status: "completed",
  },
  {
    id: "6",
    name: "大模型微调实验",
    type: "training",
    environment: "终端",
    deadline: "2026-08-15",
    status: "available",
  },
  {
    id: "7",
    name: "RAG 检索增强",
    type: "coding",
    environment: "VSCode Web",
    deadline: "2026-07-25",
    status: "inProgress",
  },
  {
    id: "8",
    name: "时序数据预测",
    type: "data",
    environment: "JupyterLab",
    deadline: "2026-06-10",
    status: "expired",
  },
];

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

/* ── 状态 → Badge variant 映射 ── */
const STATUS_VARIANT: Record<LabStatus, "default" | "secondary" | "outline" | "destructive"> = {
  available: "secondary",
  inProgress: "default",
  completed: "outline",
  expired: "destructive",
};

/* ── 状态 → 颜色 class 映射 ── */
const STATUS_COLOR: Record<LabStatus, string> = {
  available: "text-blue-600 dark:text-blue-400",
  inProgress: "text-green-600 dark:text-green-400",
  completed: "text-muted-foreground",
  expired: "text-destructive",
};

export default function LabContent() {
  const t = useTranslations("Student");
  const [search, setSearch] = useState("");
  const [filter, setFilter] = useState<LabType | "all">("all");

  const filtered = EXPERIMENTS.filter((exp) => {
    const matchSearch = exp.name.toLowerCase().includes(search.toLowerCase());
    const matchFilter = filter === "all" || exp.type === filter;
    return matchSearch && matchFilter;
  });

  return (
    <div className="mx-auto max-w-6xl space-y-6">
      {/* ── 页面标题 ── */}
      <div>
        <h1 className="flex items-center gap-2 text-2xl font-bold tracking-tight">
          <FlaskConical className="size-6 text-primary" />
          {t("lab.title")}
        </h1>
        <p className="mt-1 text-sm text-muted-foreground">
          {t("lab.subtitle")}
        </p>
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
        <div className="grid gap-4 sm:grid-cols-2">
          {filtered.map((exp) => {
            const TypeIcon = TYPE_ICON[exp.type];
            return (
              <Card key={exp.id} className="transition-shadow hover:shadow-md">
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
                    variant={STATUS_VARIANT[exp.status]}
                    className={cn("shrink-0 text-[11px]", STATUS_COLOR[exp.status])}
                  >
                    {t(`lab.status.${exp.status}`)}
                  </Badge>
                </CardHeader>
                <CardContent className="space-y-3">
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
                  {exp.status === "completed" ? (
                    <Button
                      variant="outline"
                      size="sm"
                      className="w-full"
                    >
                      {t("lab.submitReport")}
                    </Button>
                  ) : (
                    <Button
                      size="sm"
                      className="w-full"
                      disabled={exp.status === "expired"}
                    >
                      <ExternalLink className="size-3.5" />
                      {t("lab.enterLab")}
                    </Button>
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
