"use client";

import { useEffect, useState } from "react";
import Link from "next/link";
import { useTranslations } from "@/lib/static-translations";
import {
  MessageSquare,
  Database,
  GitBranch,
  ArrowRight,
  Sparkles,
  Zap,
  BarChart3,
  RefreshCw,
} from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { cn } from "@/lib/utils";

interface LabTemplate {
  id: string;
  title: string;
  courseCode: string;
  gpuCount: number;
  cpuCores: number;
}

interface LabSubmission {
  id: string;
  templateId: string;
  templateTitle: string;
  courseCode: string;
  status: string;
  score: number | null;
  maxScore: number;
  createdAt: string;
}

interface StudentDashboard {
  summary?: {
    availableLabs: number;
    inProgressLabs: number;
    completedLabs: number;
    avgScore: number | null;
  };
  templates?: LabTemplate[];
  submissions?: LabSubmission[];
}

export function StudentAIWorkbench() {
  const t = useTranslations("Student");
  const [data, setData] = useState<StudentDashboard | null>(null);
  const [loading, setLoading] = useState(true);
  const [refreshTick, setRefreshTick] = useState(0);

  useEffect(() => {
    let active = true;
    (async () => {
      try {
        const res = await fetch("/api/dashboard/student", { cache: "no-store" });
        if (res.ok && active) {
          setData((await res.json()) as StudentDashboard);
        }
      } finally {
        if (active) setLoading(false);
      }
    })();
    return () => {
      active = false;
    };
  }, [refreshTick]);

  const templates = data?.templates ?? [];
  const submissions = data?.submissions ?? [];
  const gpuTemplates = templates.filter((tpl) => tpl.gpuCount > 0);
  const firstTemplateHref = templates[0] ? `/student/lab/${templates[0].id}` : "/student/lab";

  const tools = [
    {
      icon: MessageSquare,
      title: t("ai.promptLab"),
      desc: "接入实训容器集群开展大语言模型 Prompt 调优、推理测试与 Notebook 交互实验。",
      badge: `${templates.length} 个实训模板`,
      href: "/student/lab",
      colorScheme: {
        iconBg: "bg-blue-100 dark:bg-blue-900/60",
        iconColor: "text-blue-600 dark:text-blue-400",
        badgeVariant: "default" as const,
        hoverBorder: "hover:border-blue-300 dark:hover:border-blue-700",
        btnBg: "bg-blue-600 hover:bg-blue-700",
      },
    },
    {
      icon: Database,
      title: t("ai.ragWorkbench"),
      desc: "通过在线容器工作台启动 Python / JupyterLab 环境，完成向量检索与知识库构建实训。",
      badge: `${gpuTemplates.length} 个 GPU 模板`,
      href: "/student/apps",
      colorScheme: {
        iconBg: "bg-green-100 dark:bg-green-900/60",
        iconColor: "text-green-600 dark:text-green-400",
        badgeVariant: "default" as const,
        hoverBorder: "hover:border-green-300 dark:hover:border-green-700",
        btnBg: "bg-green-600 hover:bg-green-700",
      },
    },
    {
      icon: GitBranch,
      title: t("ai.agentStudio"),
      desc: "进入推荐实训任务，使用自动化评测用例校验多步推理 Agent 的输出质量。",
      badge: "实训评测闭环",
      href: firstTemplateHref,
      colorScheme: {
        iconBg: "bg-purple-100 dark:bg-purple-900/60",
        iconColor: "text-purple-600 dark:text-purple-400",
        badgeVariant: "secondary" as const,
        hoverBorder: "hover:border-purple-300 dark:hover:border-purple-700",
        btnBg: "bg-purple-600 hover:bg-purple-700",
      },
    },
  ];

  const stats = [
    {
      label: "可用 AI 实训模板",
      value: String(data?.summary?.availableLabs ?? 0),
      icon: MessageSquare,
    },
    {
      label: "已完成实训评测",
      value: String(data?.summary?.completedLabs ?? 0),
      icon: Zap,
    },
    {
      label: "实训平均成绩",
      value: data?.summary?.avgScore != null ? `${data.summary.avgScore} 分` : "暂无评分",
      icon: BarChart3,
    },
  ];

  return (
    <div className="space-y-6">
      <div className="grid gap-5 lg:grid-cols-3">
        {tools.map((tool) => {
          const Icon = tool.icon;
          const c = tool.colorScheme;
          return (
            <Card
              key={tool.title}
              className={cn(
                "group relative transition-all duration-200 hover:-translate-y-0.5 hover:shadow-lg",
                c.hoverBorder
              )}
            >
              <CardContent className="p-6">
                <div className="flex items-start justify-between">
                  <div className={cn("flex size-14 items-center justify-center rounded-2xl", c.iconBg)}>
                    <Icon className={cn("size-7", c.iconColor)} />
                  </div>
                  <Badge variant={c.badgeVariant} className="text-[10px]">
                    {tool.badge}
                  </Badge>
                </div>

                <h3 className="mt-5 text-lg font-semibold">{tool.title}</h3>
                <p className="mt-2 text-sm leading-relaxed text-muted-foreground">{tool.desc}</p>

                <Link href={tool.href} className="mt-5 block">
                  <Button size="sm" className={cn("w-full gap-1.5 text-white", c.btnBg)}>
                    {t("ai.enterTool")}
                    <ArrowRight className="size-4 transition-transform group-hover:translate-x-0.5" />
                  </Button>
                </Link>
              </CardContent>
            </Card>
          );
        })}
      </div>

      <div className="grid gap-6 lg:grid-cols-2">
        <Card>
          <CardHeader className="flex flex-row items-center justify-between pb-3">
            <CardTitle className="flex items-center gap-2 text-base">
              <Sparkles className="size-4 text-primary" />
              实训工坊实时统计
            </CardTitle>
            <Button
              variant="ghost"
              size="sm"
              className="h-7 gap-1 text-xs"
              disabled={loading}
              onClick={() => {
                setLoading(true);
                setRefreshTick((v) => v + 1);
              }}
            >
              <RefreshCw className={cn("size-3", loading && "animate-spin")} />
              刷新
            </Button>
          </CardHeader>
          <CardContent>
            <div className="space-y-4">
              {stats.map((stat) => {
                const StatIcon = stat.icon;
                return (
                  <div
                    key={stat.label}
                    className="flex items-center gap-4 rounded-xl border p-4 transition-colors hover:bg-accent"
                  >
                    <div className="flex size-10 items-center justify-center rounded-lg bg-primary/10">
                      <StatIcon className="size-5 text-primary" />
                    </div>
                    <div className="flex-1">
                      <p className="text-sm text-muted-foreground">{stat.label}</p>
                      <p className="text-2xl font-bold">{loading ? "..." : stat.value}</p>
                    </div>
                  </div>
                );
              })}
            </div>
          </CardContent>
        </Card>

        <Card>
          <CardHeader className="flex flex-row items-center justify-between pb-3">
            <CardTitle className="flex items-center gap-2 text-base">
              <MessageSquare className="size-4 text-primary" />
              近期 AI 实训记录
            </CardTitle>
            <Link
              href="/student/lab"
              className="flex items-center gap-1 text-xs text-muted-foreground hover:text-primary"
            >
              查看全部
              <ArrowRight className="size-3" />
            </Link>
          </CardHeader>
          <CardContent>
            {loading ? (
              <p className="py-10 text-center text-xs text-muted-foreground">正在同步实训记录...</p>
            ) : submissions.length === 0 ? (
              <div className="py-10 text-center text-xs text-muted-foreground">
                暂无实训启动记录，请从上方入口选择 AI 实训模板开始。
              </div>
            ) : (
              <div className="space-y-1">
                {submissions.slice(0, 5).map((sub) => (
                  <Link
                    key={sub.id}
                    href={`/student/lab/${sub.templateId}`}
                    className="flex items-center gap-3 rounded-lg p-3 transition-colors hover:bg-accent"
                  >
                    <div className="flex size-9 shrink-0 items-center justify-center rounded-lg bg-muted text-xs font-bold text-muted-foreground">
                      {sub.courseCode.slice(0, 2)}
                    </div>
                    <div className="min-w-0 flex-1">
                      <p className="truncate text-sm font-medium">{sub.templateTitle}</p>
                      <div className="mt-0.5 flex items-center gap-2 text-xs text-muted-foreground">
                        <Badge variant="outline" className="px-1.5 py-0 text-[10px] font-normal">
                          {sub.status}
                        </Badge>
                        {sub.score != null && (
                          <span className="text-primary font-medium">
                            {sub.score}/{sub.maxScore}
                          </span>
                        )}
                        <span>{new Date(sub.createdAt).toLocaleDateString("zh-CN")}</span>
                      </div>
                    </div>
                    <ArrowRight className="size-4 shrink-0 text-muted-foreground/50" />
                  </Link>
                ))}
              </div>
            )}
          </CardContent>
        </Card>
      </div>
    </div>
  );
}
