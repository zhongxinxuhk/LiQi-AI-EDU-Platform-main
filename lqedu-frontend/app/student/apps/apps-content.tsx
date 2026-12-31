"use client";

import { useEffect, useState } from "react";
import Link from "next/link";
import { useRouter } from "@/lib/navigation";
import {
  Code,
  Cpu,
  Terminal,
  BookOpen,
  ClipboardCheck,
  Sparkles,
  Play,
  ExternalLink,
  RefreshCw,
  Layers,
} from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { cn } from "@/lib/utils";

interface LabTemplate {
  id: string;
  code: string;
  title: string;
  courseCode: string;
  description: string;
  imageId: string;
  cpuCores: number;
  memoryMb: number;
  gpuCount: number;
  ttlMinutes: number;
}

interface LabSubmission {
  id: string;
  templateId: string;
  templateTitle: string;
  courseCode: string;
  jobStatus: string | null;
  workspaceUrl: string | null;
  status: string;
  createdAt: string;
}

interface DashboardPayload {
  templates: LabTemplate[];
  submissions: LabSubmission[];
}

const PLATFORM_APPS = [
  {
    name: "实验中心",
    description: "浏览并启动课程实训环境",
    href: "/student/lab",
    icon: Code,
    color: "text-green-600 dark:text-green-400",
    bgColor: "bg-green-50 dark:bg-green-950/40",
  },
  {
    name: "在线考核",
    description: "实训评测与成绩查看",
    href: "/student/exam",
    icon: ClipboardCheck,
    color: "text-blue-600 dark:text-blue-400",
    bgColor: "bg-blue-50 dark:bg-blue-950/40",
  },
  {
    name: "我的课程",
    description: "班级学习进度与邀请码加课",
    href: "/student/courses",
    icon: BookOpen,
    color: "text-purple-600 dark:text-purple-400",
    bgColor: "bg-purple-50 dark:bg-purple-950/40",
  },
  {
    name: "AI 实训工坊",
    description: "大模型与 Agent 实践入口",
    href: "/student/ai",
    icon: Sparkles,
    color: "text-amber-600 dark:text-amber-400",
    bgColor: "bg-amber-50 dark:bg-amber-950/40",
  },
];

export function AppsContent() {
  const router = useRouter();
  const [data, setData] = useState<DashboardPayload | null>(null);
  const [loading, setLoading] = useState(true);
  const [launchingId, setLaunchingId] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  const [refreshTick, setRefreshTick] = useState(0);

  useEffect(() => {
    let active = true;
    (async () => {
      try {
        const res = await fetch("/api/dashboard/student", { cache: "no-store" });
        if (!res.ok) {
          if (active) setError(`加载实训应用列表失败 (${res.status})`);
          return;
        }
        const json = (await res.json()) as DashboardPayload;
        if (active) {
          setData(json);
          setError(null);
        }
      } catch (e) {
        if (active) setError(e instanceof Error ? e.message : "加载失败");
      } finally {
        if (active) setLoading(false);
      }
    })();
    return () => {
      active = false;
    };
  }, [refreshTick]);

  const handleRefresh = () => {
    setLoading(true);
    setError(null);
    setRefreshTick((t) => t + 1);
  };

  const handleLaunchTemplate = async (templateId: string) => {
    setLaunchingId(templateId);
    setError(null);
    try {
      const res = await fetch(`/api/labs/templates/${encodeURIComponent(templateId)}/start`, {
        method: "POST",
      });
      if (!res.ok) {
        const err = (await res.json().catch(() => ({}))) as { message?: string };
        throw new Error(err.message || `启动实训工作空间失败 (${res.status})`);
      }
      router.push(`/student/lab/${templateId}/workspace`);
    } catch (e) {
      setError(e instanceof Error ? e.message : "启动环境失败");
    } finally {
      setLaunchingId(null);
    }
  };

  const activeWorkspaces = (data?.submissions ?? []).filter(
    (s) => s.status === "IN_PROGRESS" || Boolean(s.workspaceUrl)
  );
  const templates = data?.templates ?? [];

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div>
          <h1 className="text-xl font-bold">在线应用与实训工作台</h1>
          <p className="text-xs text-muted-foreground">
            直接接入实训容器集群，管理运行中的 JupyterLab / VS Code 工作空间并一键启动课程模板
          </p>
        </div>
        <Button variant="outline" size="sm" className="gap-1.5" onClick={handleRefresh} disabled={loading}>
          <RefreshCw className={cn("size-3.5", loading && "animate-spin")} />
          刷新状态
        </Button>
      </div>

      {error && (
        <div className="rounded-lg border border-destructive/40 bg-destructive/5 px-4 py-3 text-sm text-destructive">
          {error}
        </div>
      )}

      {activeWorkspaces.length > 0 && (
        <Card>
          <CardHeader className="pb-3">
            <CardTitle className="flex items-center gap-2 text-base">
              <Terminal className="size-4 text-emerald-600" />
              运行中的实训工作空间 ({activeWorkspaces.length})
            </CardTitle>
          </CardHeader>
          <CardContent className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
            {activeWorkspaces.map((sub) => (
              <div
                key={sub.id}
                className="flex flex-col justify-between gap-3 rounded-xl border bg-muted/20 p-4"
              >
                <div className="space-y-1">
                  <div className="flex items-center justify-between gap-2">
                    <span className="truncate text-sm font-semibold">{sub.templateTitle}</span>
                    <Badge variant="secondary" className="shrink-0 text-[10px]">
                      {sub.jobStatus || sub.status}
                    </Badge>
                  </div>
                  <p className="text-xs text-muted-foreground">课程代码：{sub.courseCode}</p>
                </div>
                <div className="flex items-center gap-2">
                  <Link href={`/student/lab/${sub.templateId}/workspace`} className="flex-1">
                    <Button size="sm" className="w-full gap-1.5">
                      <ExternalLink className="size-3.5" />
                      进入工作空间
                    </Button>
                  </Link>
                  <Link href={`/student/lab/${sub.templateId}`}>
                    <Button variant="outline" size="sm">
                      详情
                    </Button>
                  </Link>
                </div>
              </div>
            ))}
          </CardContent>
        </Card>
      )}

      <Card>
        <CardHeader className="pb-3">
          <CardTitle className="flex items-center gap-2 text-base">
            <Cpu className="size-4 text-primary" />
            可一键启动的实训容器环境 ({templates.length})
          </CardTitle>
        </CardHeader>
        <CardContent>
          {loading ? (
            <div className="flex items-center justify-center py-10 text-sm text-muted-foreground">
              <RefreshCw className="mr-2 size-4 animate-spin" />
              正在加载实训环境模板...
            </div>
          ) : templates.length === 0 ? (
            <div className="flex flex-col items-center justify-center py-10 text-muted-foreground">
              <Layers className="mb-2 size-8 opacity-40" />
              <p className="text-sm">当前暂无已发布的实训容器模板</p>
            </div>
          ) : (
            <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
              {templates.map((tpl) => {
                const isLaunching = launchingId === tpl.id;
                return (
                  <div
                    key={tpl.id}
                    className="flex flex-col justify-between gap-3 rounded-xl border p-4 transition-shadow hover:shadow-sm"
                  >
                    <div className="space-y-2">
                      <div className="flex items-start justify-between gap-2">
                        <h3 className="text-sm font-semibold leading-snug">{tpl.title}</h3>
                        <Badge variant="outline" className="shrink-0 text-[10px]">
                          {tpl.courseCode}
                        </Badge>
                      </div>
                      <p className="line-clamp-2 text-xs text-muted-foreground">
                        {tpl.description || `镜像：${tpl.imageId}`}
                      </p>
                      <div className="flex flex-wrap gap-1.5 text-[11px] text-muted-foreground">
                        <span className="rounded bg-muted px-1.5 py-0.5">{tpl.cpuCores} vCPU</span>
                        <span className="rounded bg-muted px-1.5 py-0.5">
                          {(tpl.memoryMb / 1024).toFixed(tpl.memoryMb % 1024 === 0 ? 0 : 1)} GB 内存
                        </span>
                        {tpl.gpuCount > 0 && (
                          <span className="rounded bg-purple-100 px-1.5 py-0.5 text-purple-700 dark:bg-purple-950 dark:text-purple-300">
                            {tpl.gpuCount} GPU
                          </span>
                        )}
                        <span className="rounded bg-muted px-1.5 py-0.5">TTL {tpl.ttlMinutes}m</span>
                      </div>
                    </div>

                    <div className="flex items-center gap-2 pt-1">
                      <Button
                        size="sm"
                        className="flex-1 gap-1.5"
                        disabled={isLaunching}
                        onClick={() => void handleLaunchTemplate(tpl.id)}
                      >
                        <Play className="size-3.5" />
                        {isLaunching ? "启动中..." : "启动环境"}
                      </Button>
                      <Link href={`/student/lab/${tpl.id}`}>
                        <Button variant="outline" size="sm">
                          说明
                        </Button>
                      </Link>
                    </div>
                  </div>
                );
              })}
            </div>
          )}
        </CardContent>
      </Card>

      <div>
        <h2 className="mb-3 text-sm font-semibold text-muted-foreground">平台模块快捷入口</h2>
        <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
          {PLATFORM_APPS.map((app) => {
            const Icon = app.icon;
            return (
              <Link key={app.name} href={app.href} className="block">
                <Card className="group h-full transition-all hover:shadow-md">
                  <CardContent className="flex flex-col items-center gap-3 py-6 text-center">
                    <div
                      className={cn(
                        "flex size-12 items-center justify-center rounded-2xl transition-transform group-hover:scale-105",
                        app.bgColor
                      )}
                    >
                      <Icon className={cn("size-6", app.color)} />
                    </div>
                    <div>
                      <p className="text-sm font-semibold">{app.name}</p>
                      <p className="mt-1 text-xs text-muted-foreground">{app.description}</p>
                    </div>
                  </CardContent>
                </Card>
              </Link>
            );
          })}
        </div>
      </div>
    </div>
  );
}
