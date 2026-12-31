"use client";

import { useEffect, useState } from "react";
import Link from "next/link";
import { useTranslations } from "@/lib/static-translations";
import {
  Sparkles,
  FileText,
  BookOpen,
  Wand2,
  MessageSquare,
  BarChart3,
  Lightbulb,
  ArrowRight,
  RefreshCw,
} from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { cn } from "@/lib/utils";

interface TeacherDashboardData {
  stats?: {
    activeClasses: number;
    activeExperiments: number;
    totalTemplates: number;
    totalStudents: number;
    pendingGradingCount: number;
    gradedCount: number;
    avgCompletion: number;
    passRate: number;
  };
}

export function TeacherAIToolsBoard() {
  const t = useTranslations("Teacher.aiTools");
  const [data, setData] = useState<TeacherDashboardData | null>(null);
  const [loading, setLoading] = useState(true);
  const [refreshTick, setRefreshTick] = useState(0);

  useEffect(() => {
    let active = true;
    (async () => {
      try {
        const res = await fetch("/api/dashboard/teacher", { cache: "no-store" });
        if (res.ok && active) {
          setData((await res.json()) as TeacherDashboardData);
        }
      } finally {
        if (active) setLoading(false);
      }
    })();
    return () => {
      active = false;
    };
  }, [refreshTick]);

  const stats = data?.stats;

  const tools = [
    {
      icon: Wand2,
      title: t("smartGrading"),
      desc: "调用实训自动评测与人工复核工作流，快速完成代码与实验报告批改。",
      badge: `${stats?.pendingGradingCount ?? 0} 份待批`,
      href: "/teacher/grading",
      color: "bg-blue-100 dark:bg-blue-950",
      iconColor: "text-blue-600 dark:text-blue-400",
    },
    {
      icon: BookOpen,
      title: t("courseDesign"),
      desc: "管理所授教学班级、学生名单及课程实训目录，查看实时选课进度。",
      badge: `${stats?.activeClasses ?? 0} 个班级`,
      href: "/teacher/courses",
      color: "bg-purple-100 dark:bg-purple-950",
      iconColor: "text-purple-600 dark:text-purple-400",
    },
    {
      icon: FileText,
      title: t("examGeneration"),
      desc: "维护课程实训模板、镜像配额与自动评测测试用例，一键发布至班级。",
      badge: `${stats?.totalTemplates ?? 0} 个模板`,
      href: "/teacher/experiments",
      color: "bg-green-100 dark:bg-green-950",
      iconColor: "text-green-600 dark:text-green-400",
    },
    {
      icon: BarChart3,
      title: t("learningAnalytics"),
      desc: "实时巡检课堂学生容器运行状态、提交活跃度与低于及格线学情预警。",
      badge: `及格率 ${stats?.passRate ?? 0}%`,
      href: "/teacher/monitor",
      color: "bg-orange-100 dark:bg-orange-950",
      iconColor: "text-orange-600 dark:text-orange-400",
    },
    {
      icon: MessageSquare,
      title: t("teachingAssistant"),
      desc: "查看教师控制台整体学情指标、待办批改任务与班级活跃度总览。",
      badge: null,
      href: "/teacher/dashboard",
      color: "bg-teal-100 dark:bg-teal-950",
      iconColor: "text-teal-600 dark:text-teal-400",
    },
    {
      icon: Lightbulb,
      title: t("knowledgeGraph"),
      desc: "管理教师个人资料、第三方身份绑定与教学操作安全审计日志。",
      badge: null,
      href: "/teacher/settings",
      color: "bg-yellow-100 dark:bg-yellow-950",
      iconColor: "text-yellow-600 dark:text-yellow-400",
    },
  ];

  return (
    <div className="mx-auto max-w-6xl space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div>
          <h1 className="text-2xl font-bold">{t("title")}</h1>
          <p className="text-sm text-muted-foreground">{t("subtitle")}</p>
        </div>
        <Button
          variant="outline"
          size="sm"
          className="gap-1.5"
          disabled={loading}
          onClick={() => {
            setLoading(true);
            setRefreshTick((v) => v + 1);
          }}
        >
          <RefreshCw className={cn("size-3.5", loading && "animate-spin")} />
          刷新统计
        </Button>
      </div>

      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
        {tools.map((tool) => {
          const Icon = tool.icon;
          return (
            <Link key={tool.title} href={tool.href} className="block">
              <Card className="group h-full cursor-pointer transition-shadow hover:shadow-md">
                <CardContent className="p-5">
                  <div className="flex items-start justify-between">
                    <div className={`flex size-12 items-center justify-center rounded-xl ${tool.color}`}>
                      <Icon className={`size-6 ${tool.iconColor}`} />
                    </div>
                    {tool.badge && (
                      <Badge variant="secondary" className="text-[10px]">
                        {tool.badge}
                      </Badge>
                    )}
                  </div>
                  <h3 className="mt-4 text-sm font-semibold">{tool.title}</h3>
                  <p className="mt-1 text-xs leading-relaxed text-muted-foreground">{tool.desc}</p>
                  <div className="mt-3 inline-flex items-center gap-1 text-xs font-medium text-primary">
                    {t("startUsing")} <ArrowRight className="size-3 transition-transform group-hover:translate-x-0.5" />
                  </div>
                </CardContent>
              </Card>
            </Link>
          );
        })}
      </div>

      <Card>
        <CardHeader className="flex flex-row items-center justify-between pb-3">
          <CardTitle className="flex items-center gap-2 text-base">
            <Sparkles className="size-4 text-primary" />
            智能教学与评测实时统计
          </CardTitle>
          <Badge variant="secondary" className="text-[11px]">
            实时数据
          </Badge>
        </CardHeader>
        <CardContent>
          <div className="grid gap-4 sm:grid-cols-4">
            <div className="rounded-xl border p-4 text-center">
              <p className="text-2xl font-bold">{loading ? "..." : stats?.gradedCount ?? 0}</p>
              <p className="text-xs text-muted-foreground">已批改实训提交</p>
            </div>
            <div className="rounded-xl border p-4 text-center">
              <p className="text-2xl font-bold">{loading ? "..." : stats?.activeClasses ?? 0}</p>
              <p className="text-xs text-muted-foreground">在授教学班级</p>
            </div>
            <div className="rounded-xl border p-4 text-center">
              <p className="text-2xl font-bold">{loading ? "..." : stats?.totalTemplates ?? 0}</p>
              <p className="text-xs text-muted-foreground">已建实训模板</p>
            </div>
            <div className="rounded-xl border p-4 text-center">
              <p className="text-2xl font-bold">{loading ? "..." : `${stats?.passRate ?? 0}%`}</p>
              <p className="text-xs text-muted-foreground">实训评测及格率</p>
            </div>
          </div>
        </CardContent>
      </Card>
    </div>
  );
}
