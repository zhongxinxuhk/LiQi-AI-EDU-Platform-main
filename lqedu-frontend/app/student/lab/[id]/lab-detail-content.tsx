"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { Link } from "@/lib/navigation";
import { cn } from "@/lib/utils";
import { getTranslations } from "@/lib/static-translations";
import {
  getDefaultWorkbench,
  type LabExperiment,
  type LabStatus,
  type LabType,
  type WorkbenchType,
} from "@/lib/student-labs";
import { getLab, getWorkspaceCapability } from "@/lib/labs/api";
import type { WorkspaceCapability } from "@/lib/labs/types";
import { NotIntegratedNote } from "@/components/student/preference-feedback";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import {
  ArrowLeft,
  BookOpen,
  CheckCircle2,
  Clock,
  Code2,
  Cpu,
  Database,
  ExternalLink,
  FileText,
  FlaskConical,
  Gauge,
  Layers,
  Loader2,
  Monitor,
  Play,
  Server,
  Sparkles,
  TerminalSquare,
} from "lucide-react";

/**
 * 实验详情（第 6 期：数据来自后端真实接口，原 mock 目录已删除）。
 *
 * <p>字段口径：
 * <ul>
 *   <li>真实：名称 / 类型 / 课程 / 镜像（默认环境）/ 说明 / CPU·内存·GPU·数据集资源；</li>
 *   <li>暂无数据源（状态、用时、进度、目标、步骤、资料、实验模块）一律标注「未接入」，
 *       不以近似值填充；缺口原因由后端 notIntegrated 原文声明，页面底部统一呈现；</li>
 *   <li>容器平台未接入时禁用「进入实验控制台」并显式提示（第 6 期约定，见交付报告）。</li>
 * </ul>
 */

const STATUS_STYLE: Record<LabStatus, string> = {
  available: "bg-zinc-100 text-zinc-700 dark:bg-zinc-900 dark:text-zinc-300",
  inProgress: "bg-emerald-50 text-emerald-700 dark:bg-emerald-950 dark:text-emerald-300",
  completed: "bg-zinc-100 text-zinc-600 dark:bg-zinc-900 dark:text-zinc-400",
  expired: "bg-red-100 text-red-700 dark:bg-red-950 dark:text-red-300",
};

const STATUS_LABEL_KEYS: Record<LabStatus, string> = {
  available: "status.available",
  inProgress: "status.inProgress",
  completed: "status.completed",
  expired: "status.expired",
};

const TYPE_LABEL_KEYS: Record<LabType, string> = {
  coding: "filter.coding",
  training: "filter.training",
  data: "filter.data",
};

const TYPE_ICON: Record<LabType, React.ElementType> = {
  coding: Code2,
  training: Cpu,
  data: Database,
};

const WORKBENCH_ICON: Record<WorkbenchType, React.ElementType> = {
  jupyter: FlaskConical,
  vscode: Code2,
  terminal: TerminalSquare,
  "ai-studio": Sparkles,
};

const STEP_STYLE = {
  done: "border-emerald-200 bg-emerald-50 text-emerald-700 dark:border-emerald-900 dark:bg-emerald-950/40 dark:text-emerald-300",
  current: "border-blue-200 bg-blue-50 text-blue-700 dark:border-blue-900 dark:bg-blue-950/40 dark:text-blue-300",
  pending: "border-border bg-muted/30 text-muted-foreground",
};

export default function LabDetailContent({ labId }: { labId: string }) {
  const t = getTranslations("Student.lab");
  const [experiment, setExperiment] = useState<LabExperiment | null>(null);
  const [capability, setCapability] = useState<WorkspaceCapability | null>(null);
  const [selectedWorkbench, setSelectedWorkbench] = useState<WorkbenchType>("jupyter");
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");

  const loadDetail = useCallback(async () => {
    setLoading(true);
    setError("");
    try {
      const detail = await getLab(labId);
      setExperiment(detail);
      setSelectedWorkbench(getDefaultWorkbench(detail));
      // 能力声明失败不阻断详情：canEnter 保守取 false，按钮下方给出状态说明
      setCapability(await getWorkspaceCapability().catch(() => null));
    } catch (err) {
      setExperiment(null);
      setError(err instanceof Error ? err.message : t("detail.loadFailed"));
    } finally {
      setLoading(false);
    }
  }, [labId, t]);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      void loadDetail();
    }, 0);
    return () => window.clearTimeout(timer);
  }, [loadDetail]);

  const selected = useMemo(
    () => experiment?.workbenches.find((item) => item.type === selectedWorkbench)
      ?? experiment?.workbenches[0],
    [experiment, selectedWorkbench]
  );

  if (loading) {
    return (
      <div className="flex flex-col items-center justify-center rounded-xl border border-dashed py-16 text-muted-foreground">
        <Loader2 className="mb-3 size-8 animate-spin opacity-40" />
        <p className="text-sm">{t("detail.loading")}</p>
      </div>
    );
  }

  if (error || !experiment) {
    return (
      <div className="space-y-4">
        <Link
          href="/student/lab"
          className="inline-flex w-fit items-center gap-1.5 text-sm text-muted-foreground hover:text-foreground"
        >
          <ArrowLeft className="size-4" />
          {t("detail.backToList")}
        </Link>
        <p className="rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-700">
          {error || t("detail.notFound")}
        </p>
        <Button variant="outline" size="sm" onClick={() => void loadDetail()}>
          {t("detail.retry")}
        </Button>
      </div>
    );
  }

  const TypeIcon = experiment.type ? TYPE_ICON[experiment.type] : FlaskConical;
  const blockedReason = !capability || !capability.available
    ? capability?.message ?? t("detail.envUnknown")
    : experiment.workbenches.length === 0
      ? t("detail.noWorkbenchModule")
      : "";
  const canEnter = blockedReason === "";

  return (
    <div className="space-y-5">
      <div className="flex flex-col gap-3 xl:flex-row xl:items-start xl:justify-between">
        <div className="space-y-3">
          <Link
            href="/student/lab"
            className="inline-flex w-fit items-center gap-1.5 text-sm text-muted-foreground hover:text-foreground"
          >
            <ArrowLeft className="size-4" />
            {t("detail.backToList")}
          </Link>

          <div className="flex flex-wrap items-center gap-2">
            {experiment.status ? (
              <Badge className={cn("border-0", STATUS_STYLE[experiment.status])}>
                  {t(STATUS_LABEL_KEYS[experiment.status])}
              </Badge>
            ) : (
                <Badge variant="outline">{t("detail.notIntegrated")}</Badge>
            )}
            {experiment.type ? (
                <Badge variant="outline">{t(TYPE_LABEL_KEYS[experiment.type])}</Badge>
            ) : (
                <Badge variant="outline">{t("detail.notIntegrated")}</Badge>
            )}
            <Badge variant="secondary">{experiment.course}</Badge>
          </div>

          <div>
            <h1 className="text-2xl font-semibold tracking-tight">{experiment.name}</h1>
            <p className="mt-2 max-w-3xl text-sm leading-6 text-muted-foreground">
              {experiment.summary ?? "—"}
            </p>
          </div>
        </div>

        <div className="grid min-w-full gap-2 sm:grid-cols-3 xl:min-w-[420px]">
          <Metric icon={Clock} label={t("detail.metricDuration")} value={experiment.duration ?? t("detail.notIntegrated")} />
          <Metric
            icon={Gauge}
            label={t("detail.metricProgress")}
            value={experiment.progress === null ? t("detail.notIntegrated") : `${experiment.progress}%`}
          />
          <Metric icon={Server} label={t("detail.metricEnvironment")} value={experiment.environment ?? t("detail.notIntegrated")} />
        </div>
      </div>

      <div className="grid gap-5 xl:grid-cols-[minmax(0,1fr)_360px]">
        <div className="space-y-5">
          <Card className="bg-card/90 shadow-sm">
            <CardHeader className="border-b">
              <CardTitle className="flex items-center gap-2">
                <TypeIcon className="size-4 text-primary" />
                {t("detail.sectionObjectives")}
              </CardTitle>
            </CardHeader>
            <CardContent className="pt-1">
              {experiment.objectives.length > 0 ? (
                <div className="grid gap-3 md:grid-cols-3">
                  {experiment.objectives.map((objective, index) => (
                    <div key={objective} className="rounded-lg border bg-background/80 p-3">
                      <div className="mb-2 flex size-7 items-center justify-center rounded-md bg-primary/10 text-xs font-semibold text-primary">
                        {index + 1}
                      </div>
                      <p className="text-sm leading-5">{objective}</p>
                    </div>
                  ))}
                </div>
              ) : (
                <GapPlaceholder />
              )}
            </CardContent>
          </Card>

          <Card className="bg-card/90 shadow-sm">
            <CardHeader className="border-b">
              <CardTitle className="flex items-center gap-2">
                <Monitor className="size-4 text-primary" />
                {t("detail.sectionWorkbenches")}
              </CardTitle>
            </CardHeader>
            <CardContent className="pt-1">
              {experiment.workbenches.length > 0 ? (
                <div className="grid gap-3 lg:grid-cols-3">
                  {experiment.workbenches.map((workbench) => {
                    const Icon = WORKBENCH_ICON[workbench.type];
                    const active = selectedWorkbench === workbench.type;
                    return (
                      <button
                        key={workbench.type}
                        type="button"
                        onClick={() => setSelectedWorkbench(workbench.type)}
                        className={cn(
                          "group rounded-lg border p-4 text-left transition-all hover:-translate-y-0.5 hover:shadow-sm",
                          active
                            ? "border-primary bg-primary/5 ring-2 ring-primary/10"
                            : "bg-background/80 hover:border-primary/40"
                        )}
                      >
                        <div className="flex items-start justify-between gap-3">
                          <div className="flex size-10 items-center justify-center rounded-lg bg-primary/10">
                            <Icon className="size-5 text-primary" />
                          </div>
                          {active && <CheckCircle2 className="size-4 text-primary" />}
                        </div>
                        <h3 className="mt-3 text-sm font-semibold">{workbench.name}</h3>
                        <p className="mt-1 min-h-10 text-xs leading-5 text-muted-foreground">
                          {workbench.description}
                        </p>
                        <div className="mt-3 flex flex-wrap gap-1.5">
                          <Badge variant="secondary" className="text-[10px]">
                            {workbench.bestFor}
                          </Badge>
                          <Badge variant="outline" className="text-[10px]">
                            {workbench.startup}
                          </Badge>
                        </div>
                      </button>
                    );
                  })}
                </div>
              ) : (
                <GapPlaceholder />
              )}
            </CardContent>
          </Card>

          <Card className="bg-card/90 shadow-sm">
            <CardHeader className="border-b">
              <CardTitle className="flex items-center gap-2">
                <Layers className="size-4 text-primary" />
                {t("detail.sectionSteps")}
              </CardTitle>
            </CardHeader>
            <CardContent className="pt-1">
              {experiment.steps.length > 0 ? (
                <div className="space-y-3">
                  {experiment.steps.map((step, index) => (
                    <div key={step.title} className="grid gap-3 rounded-lg border bg-background/80 p-3 sm:grid-cols-[36px_1fr_auto] sm:items-center">
                      <div className={cn("flex size-9 items-center justify-center rounded-full border text-sm font-semibold", STEP_STYLE[step.status])}>
                        {index + 1}
                      </div>
                      <div>
                        <div className="flex flex-wrap items-center gap-2">
                          <h3 className="text-sm font-medium">{step.title}</h3>
                          {step.status === "current" && <Badge className="h-4 text-[10px]">{t("detail.stepCurrent")}</Badge>}
                        </div>
                        <p className="mt-1 text-xs leading-5 text-muted-foreground">{step.description}</p>
                      </div>
                      <div className="text-xs text-muted-foreground">{t("detail.stepMinutes", { minutes: step.estimatedMinutes })}</div>
                    </div>
                  ))}
                </div>
              ) : (
                <GapPlaceholder />
              )}
            </CardContent>
          </Card>
        </div>

        <aside className="space-y-5">
          <Card className="sticky top-4 bg-card/95 shadow-sm">
            <CardHeader className="border-b">
              <CardTitle className="flex items-center gap-2">
                <Play className="size-4 text-primary" />
                {t("detail.sectionLaunch")}
              </CardTitle>
            </CardHeader>
            <CardContent className="space-y-4">
              <div className="rounded-lg border bg-muted/30 p-3">
                <div className="text-xs text-muted-foreground">{t("detail.currentWorkbench")}</div>
                {selected ? (
                  <>
                    <div className="mt-1 text-sm font-semibold">{selected.name}</div>
                    <div className="mt-1 text-xs leading-5 text-muted-foreground">{selected.description}</div>
                  </>
                ) : (
                  <>
                      <div className="mt-1 text-sm font-semibold">{t("detail.notIntegrated")}</div>
                    <div className="mt-1 text-xs leading-5 text-muted-foreground">
                        {t("detail.noWorkbenchField")}
                    </div>
                  </>
                )}
              </div>

              <div className="grid grid-cols-2 gap-2">
                {experiment.resources.map((resource) => (
                  <div key={resource.label} className="rounded-lg border bg-background/80 p-3">
                    <div className="text-[11px] text-muted-foreground">{resource.label}</div>
                    <div className="mt-1 text-sm font-semibold">{resource.value}</div>
                  </div>
                ))}
              </div>

              <div className="rounded-lg border bg-background/80 p-3">
                <div className="mb-2 flex items-center justify-between text-xs">
                    <span className="text-muted-foreground">{t("detail.metricProgress")}</span>
                  <span className="font-medium">
                      {experiment.progress === null ? t("detail.notIntegrated") : `${experiment.progress}%`}
                  </span>
                </div>
                <div className="h-2 overflow-hidden rounded-full bg-muted">
                  <div
                    className="h-full rounded-full bg-primary"
                    style={{ width: experiment.progress === null ? "0%" : `${experiment.progress}%` }}
                  />
                </div>
              </div>

              <Link
                href={`/student/lab/${experiment.id}/workspace?type=${selectedWorkbench}`}
                target="_blank"
                rel="noopener noreferrer"
                aria-disabled={!canEnter}
                tabIndex={canEnter ? undefined : -1}
                className={cn(
                  "inline-flex h-9 w-full items-center justify-center gap-2 rounded-lg bg-primary px-3 text-sm font-medium text-primary-foreground hover:bg-primary/80",
                  !canEnter && "pointer-events-none opacity-50"
                )}
              >
                  {t("detail.enterConsole")}
                <ExternalLink className="size-4" />
              </Link>
              {blockedReason && (
                <p className="text-xs leading-5 text-muted-foreground">{blockedReason}</p>
              )}
                <Button variant="outline" className="w-full" disabled title={t("detail.reportDisabledHint")}>
                <FileText className="size-4" />
                  {t("detail.viewReport")}
                  <Badge variant="outline" className="ml-1 text-[10px]">{t("detail.notIntegrated")}</Badge>
              </Button>
            </CardContent>
          </Card>

          <Card className="bg-card/90 shadow-sm">
            <CardHeader className="border-b">
              <CardTitle className="flex items-center gap-2">
                <BookOpen className="size-4 text-primary" />
                  {t("detail.sectionMaterials")}
              </CardTitle>
            </CardHeader>
            <CardContent className="pt-1">
              {experiment.tags.length > 0 ? (
                <div className="space-y-2 text-sm">
                  {experiment.tags.map((tag) => (
                    <div key={tag} className="flex items-center justify-between rounded-lg border bg-background/80 px-3 py-2">
                      <span>{tag}</span>
                        <Badge variant="outline" className="text-[10px]">{t("detail.materialBadge")}</Badge>
                    </div>
                  ))}
                </div>
              ) : (
                <GapPlaceholder />
              )}
            </CardContent>
          </Card>
        </aside>
      </div>

      <NotIntegratedNote
        badgeLabel={t("detail.notIntegrated")}
        title={t("detail.notIntegratedNoteTitle")}
        items={experiment.notIntegrated}
      />
    </div>
  );
}

/** 无数据源区块的占位：保留原版卡片与外框，仅在数据位置标注「未接入」。 */
function GapPlaceholder() {
  const t = getTranslations("Student.lab");
  return (
    <div className="rounded-lg border border-dashed px-4 py-6 text-center text-xs text-muted-foreground">
      {t("detail.notIntegrated")}
    </div>
  );
}

function Metric({
  icon: Icon,
  label,
  value,
}: {
  icon: React.ElementType;
  label: string;
  value: string;
}) {
  return (
    <div className="rounded-lg border bg-card/90 p-3 shadow-sm">
      <div className="flex items-center gap-2 text-xs text-muted-foreground">
        <Icon className="size-3.5 text-primary" />
        {label}
      </div>
      <div className="mt-1 text-sm font-semibold">{value}</div>
    </div>
  );
}
