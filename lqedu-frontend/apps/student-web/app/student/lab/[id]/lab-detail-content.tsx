"use client";

import { useEffect, useMemo, useState } from "react";
import { Link } from "@/lib/navigation";
import { cn } from "@/lib/utils";
import {
  getDefaultWorkbench,
  type LabExperiment,
  type LabStatus,
  type LabType,
  type WorkbenchType,
} from "@/lib/student-labs";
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
  FileText,
  FlaskConical,
  Gauge,
  Layers,
  Monitor,
  Play,
  Server,
  Sparkles,
  TerminalSquare,
  Trophy,
  ExternalLink,
} from "lucide-react";

const STATUS_STYLE: Record<LabStatus, string> = {
  available: "bg-zinc-100 text-zinc-700 dark:bg-zinc-900 dark:text-zinc-300",
  inProgress: "bg-emerald-50 text-emerald-700 dark:bg-emerald-950 dark:text-emerald-300",
  completed: "bg-zinc-100 text-zinc-600 dark:bg-zinc-900 dark:text-zinc-400",
  expired: "bg-red-100 text-red-700 dark:bg-red-950 dark:text-red-300",
};

const STATUS_LABEL: Record<LabStatus, string> = {
  available: "可开始",
  inProgress: "进行中",
  completed: "已完成",
  expired: "已截止",
};

const TYPE_LABEL: Record<LabType, string> = {
  coding: "编程实验",
  training: "模型训练",
  data: "数据分析",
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

const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

interface LeaderboardItem {
  rank: number;
  userId: string;
  submissionId: string;
  score: number;
  maxScore: number;
  passRatio: number;
}

export default function LabDetailContent({ experiment }: { experiment: LabExperiment }) {
  const [selectedWorkbench, setSelectedWorkbench] = useState<WorkbenchType>(() =>
    getDefaultWorkbench(experiment)
  );
  const [leaderboard, setLeaderboard] = useState<LeaderboardItem[]>([]);

  useEffect(() => {
    if (!UUID_RE.test(experiment.id)) return;
    let active = true;
    async function fetchLeaderboard() {
      try {
        const res = await fetch(`/api/labs/templates/${encodeURIComponent(experiment.id)}/leaderboard?limit=5`, {
          cache: "no-store",
        });
        if (res.ok && active) {
          const data = (await res.json()) as LeaderboardItem[];
          setLeaderboard(Array.isArray(data) ? data : []);
        }
      } catch {
        // non-blocking leaderboard
      }
    }
    void fetchLeaderboard();
    return () => {
      active = false;
    };
  }, [experiment.id]);

  const TypeIcon = TYPE_ICON[experiment.type];
  const selected = useMemo(
    () => experiment.workbenches.find((item) => item.type === selectedWorkbench) ?? experiment.workbenches[0],
    [experiment.workbenches, selectedWorkbench]
  );

  const canEnter = experiment.status !== "expired";

  return (
    <div className="space-y-5">
      <div className="flex flex-col gap-3 xl:flex-row xl:items-start xl:justify-between">
        <div className="space-y-3">
          <Link
            href="/student/lab"
            className="inline-flex w-fit items-center gap-1.5 text-sm text-muted-foreground hover:text-foreground"
          >
            <ArrowLeft className="size-4" />
            返回实验列表
          </Link>

          <div className="flex flex-wrap items-center gap-2">
            <Badge className={cn("border-0", STATUS_STYLE[experiment.status])}>
              {STATUS_LABEL[experiment.status]}
            </Badge>
            <Badge variant="outline">{TYPE_LABEL[experiment.type]}</Badge>
            <Badge variant="secondary">{experiment.course}</Badge>
          </div>

          <div>
            <h1 className="text-2xl font-semibold tracking-tight">{experiment.name}</h1>
            <p className="mt-2 max-w-3xl text-sm leading-6 text-muted-foreground">
              {experiment.summary}
            </p>
          </div>
        </div>

        <div className="grid min-w-full gap-2 sm:grid-cols-3 xl:min-w-[420px]">
          <Metric icon={Clock} label="预计用时" value={experiment.duration} />
          <Metric icon={Gauge} label="完成进度" value={`${experiment.progress}%`} />
          <Metric icon={Server} label="默认环境" value={experiment.environment} />
        </div>
      </div>

      <div className="grid gap-5 xl:grid-cols-[minmax(0,1fr)_360px]">
        <div className="space-y-5">
          <Card className="bg-card/90 shadow-sm">
            <CardHeader className="border-b">
              <CardTitle className="flex items-center gap-2">
                <TypeIcon className="size-4 text-primary" />
                实验目标
              </CardTitle>
            </CardHeader>
            <CardContent className="grid gap-3 pt-1 md:grid-cols-3">
              {experiment.objectives.map((objective, index) => (
                <div key={objective} className="rounded-lg border bg-background/80 p-3">
                  <div className="mb-2 flex size-7 items-center justify-center rounded-md bg-primary/10 text-xs font-semibold text-primary">
                    {index + 1}
                  </div>
                  <p className="text-sm leading-5">{objective}</p>
                </div>
              ))}
            </CardContent>
          </Card>

          <Card className="bg-card/90 shadow-sm">
            <CardHeader className="border-b">
              <CardTitle className="flex items-center gap-2">
                <Monitor className="size-4 text-primary" />
                选择实验模块
              </CardTitle>
            </CardHeader>
            <CardContent className="grid gap-3 pt-1 lg:grid-cols-3">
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
            </CardContent>
          </Card>

          <Card className="bg-card/90 shadow-sm">
            <CardHeader className="border-b">
              <CardTitle className="flex items-center gap-2">
                <Layers className="size-4 text-primary" />
                实验步骤
              </CardTitle>
            </CardHeader>
            <CardContent className="space-y-3 pt-1">
              {experiment.steps.map((step, index) => (
                <div key={step.title} className="grid gap-3 rounded-lg border bg-background/80 p-3 sm:grid-cols-[36px_1fr_auto] sm:items-center">
                  <div className={cn("flex size-9 items-center justify-center rounded-full border text-sm font-semibold", STEP_STYLE[step.status])}>
                    {index + 1}
                  </div>
                  <div>
                    <div className="flex flex-wrap items-center gap-2">
                      <h3 className="text-sm font-medium">{step.title}</h3>
                      {step.status === "current" && <Badge className="h-4 text-[10px]">当前</Badge>}
                    </div>
                    <p className="mt-1 text-xs leading-5 text-muted-foreground">{step.description}</p>
                  </div>
                  <div className="text-xs text-muted-foreground">{step.estimatedMinutes} 分钟</div>
                </div>
              ))}
            </CardContent>
          </Card>
        </div>

        <aside className="space-y-5">
          <Card className="sticky top-4 bg-card/95 shadow-sm">
            <CardHeader className="border-b">
              <CardTitle className="flex items-center gap-2">
                <Play className="size-4 text-primary" />
                启动实验控制台
              </CardTitle>
            </CardHeader>
            <CardContent className="space-y-4">
              <div className="rounded-lg border bg-muted/30 p-3">
                <div className="text-xs text-muted-foreground">当前实验模块</div>
                <div className="mt-1 text-sm font-semibold">{selected?.name}</div>
                <div className="mt-1 text-xs leading-5 text-muted-foreground">{selected?.description}</div>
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
                  <span className="text-muted-foreground">完成进度</span>
                  <span className="font-medium">{experiment.progress}%</span>
                </div>
                <div className="h-2 overflow-hidden rounded-full bg-muted">
                  <div className="h-full rounded-full bg-primary" style={{ width: `${experiment.progress}%` }} />
                </div>
              </div>

              <Link
                href={`/student/lab/${experiment.id}/workspace?type=${selectedWorkbench}`}
                target="_blank"
                rel="noopener noreferrer"
                aria-disabled={!canEnter}
                className={cn(
                  "inline-flex h-9 w-full items-center justify-center gap-2 rounded-lg bg-primary px-3 text-sm font-medium text-primary-foreground hover:bg-primary/80",
                  !canEnter && "pointer-events-none opacity-50"
                )}
              >
                进入实验控制台
                <ExternalLink className="size-4" />
              </Link>
              <Button variant="outline" className="w-full">
                <FileText className="size-4" />
                查看实验报告
              </Button>
            </CardContent>
          </Card>

          <Card className="bg-card/90 shadow-sm">
            <CardHeader className="border-b">
              <CardTitle className="flex items-center gap-2">
                <BookOpen className="size-4 text-primary" />
                实验资料
              </CardTitle>
            </CardHeader>
            <CardContent className="space-y-2 text-sm">
              {experiment.tags.map((tag) => (
                <div key={tag} className="flex items-center justify-between rounded-lg border bg-background/80 px-3 py-2">
                  <span>{tag}</span>
                  <Badge variant="outline" className="text-[10px]">资料</Badge>
                </div>
              ))}
            </CardContent>
          </Card>

          {leaderboard.length > 0 && (
            <Card className="bg-card/90 shadow-sm">
              <CardHeader className="border-b">
                <CardTitle className="flex items-center gap-2 text-base">
                  <Trophy className="size-4 text-amber-500" />
                  实训成绩榜 Top 5
                </CardTitle>
              </CardHeader>
              <CardContent className="space-y-2 pt-3 text-xs">
                {leaderboard.map((item) => (
                  <div key={item.submissionId} className="flex items-center justify-between rounded-md border bg-background/80 px-2.5 py-1.5">
                    <div className="flex items-center gap-2">
                      <Badge variant={item.rank <= 3 ? "default" : "outline"} className="h-5 w-5 justify-center p-0 text-[10px]">
                        {item.rank}
                      </Badge>
                      <span className="font-mono text-muted-foreground">{item.userId.slice(0, 8)}</span>
                    </div>
                    <span className="font-semibold">
                      {item.score}/{item.maxScore} ({Math.round(item.passRatio * 100)}%)
                    </span>
                  </div>
                ))}
              </CardContent>
            </Card>
          )}
        </aside>
      </div>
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
