"use client";

import { useEffect, useState } from "react";
import Link from "next/link";
import { Calendar, Clock, BookOpen, FlaskConical, RefreshCw, ArrowRight } from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { cn } from "@/lib/utils";

interface ClassItem {
  id: string;
  name: string;
  code?: string;
  studentCount?: number;
}

interface LabTemplate {
  id: string;
  title: string;
  courseCode: string;
  ttlMinutes: number;
  cpuCores: number;
  memoryMb: number;
  gpuCount: number;
}

interface LabSubmission {
  id: string;
  templateId: string;
  templateTitle: string;
  courseCode: string;
  status: string;
  jobStatus: string | null;
  createdAt: string;
  submittedAt: string | null;
}

interface DashboardPayload {
  classes: ClassItem[];
  templates: LabTemplate[];
  submissions: LabSubmission[];
}

const WEEKDAYS = ["周一", "周二", "周三", "周四", "周五", "周六", "周日"] as const;

function formatTime(iso?: string | null): string {
  if (!iso) return "-";
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return iso;
  return date.toLocaleString("zh-CN", {
    month: "2-digit",
    day: "2-digit",
    hour: "2-digit",
    minute: "2-digit",
  });
}

export function ScheduleContent() {
  const [data, setData] = useState<DashboardPayload | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const jsDay = new Date().getDay();
  const todayIndex = jsDay === 0 ? 6 : jsDay - 1;

  const [refreshTick, setRefreshTick] = useState(0);

  useEffect(() => {
    let active = true;
    (async () => {
      try {
        const res = await fetch("/api/dashboard/student", { cache: "no-store" });
        if (!res.ok) {
          if (active) setError(`加载学习日程失败 (${res.status})`);
          return;
        }
        const json = (await res.json()) as DashboardPayload;
        if (active) {
          setData(json);
          setError(null);
        }
      } catch (e) {
        if (active) setError(e instanceof Error ? e.message : "加载日程失败");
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

  const classes = data?.classes ?? [];
  const templates = data?.templates ?? [];
  const submissions = data?.submissions ?? [];
  const activeSessions = submissions.filter((s) => s.status === "IN_PROGRESS");

  // Group recent real submissions by weekday (0=Mon..6=Sun)
  const submissionsByDay = WEEKDAYS.map((day, idx) => {
    const items = submissions.filter((sub) => {
      const d = new Date(sub.submittedAt || sub.createdAt);
      if (Number.isNaN(d.getTime())) return false;
      const monIdx = d.getDay() === 0 ? 6 : d.getDay() - 1;
      return monIdx === idx;
    });
    return { day, isToday: idx === todayIndex, items };
  });

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div>
          <h1 className="flex items-center gap-2 text-xl font-bold">
            <Calendar className="size-5 text-primary" />
            我的课程与实训排期
          </h1>
          <p className="text-xs text-muted-foreground">
            基于真实教务班级、实训任务与实验提交记录自动聚合，今日为 {WEEKDAYS[todayIndex]}
          </p>
        </div>
        <Button variant="outline" size="sm" className="gap-1.5" onClick={handleRefresh} disabled={loading}>
          <RefreshCw className={cn("size-3.5", loading && "animate-spin")} />
          刷新排期
        </Button>
      </div>

      {error && (
        <div className="rounded-lg border border-destructive/40 bg-destructive/5 px-4 py-3 text-sm text-destructive">
          {error}
        </div>
      )}

      {/* 本周实训轨迹矩阵 */}
      <Card>
        <CardHeader className="pb-3">
          <CardTitle className="flex items-center gap-2 text-base">
            <Clock className="size-4 text-primary" />
            本周实训活动分布
          </CardTitle>
        </CardHeader>
        <CardContent>
          <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-7">
            {submissionsByDay.map((col) => (
              <div
                key={col.day}
                className={cn(
                  "flex min-h-[120px] flex-col rounded-xl border p-3",
                  col.isToday ? "border-primary/50 bg-primary/[0.03]" : "bg-muted/10"
                )}
              >
                <div className="mb-2 flex items-center justify-between">
                  <span className={cn("text-xs font-semibold", col.isToday && "text-primary")}>
                    {col.day}
                  </span>
                  {col.isToday && (
                    <Badge variant="default" className="h-4 px-1.5 text-[10px]">
                      今日
                    </Badge>
                  )}
                </div>

                {col.items.length === 0 ? (
                  <p className="my-auto text-center text-[11px] text-muted-foreground/60">暂无安排</p>
                ) : (
                  <div className="space-y-1.5">
                    {col.items.slice(0, 3).map((item) => (
                      <Link
                        key={item.id}
                        href={`/student/lab/${item.templateId}`}
                        className="block rounded-lg border bg-background px-2 py-1.5 text-[11px] transition-colors hover:border-primary/50"
                      >
                        <p className="truncate font-medium">{item.templateTitle}</p>
                        <p className="mt-0.5 text-[10px] text-muted-foreground">
                          {item.courseCode} · {item.status}
                        </p>
                      </Link>
                    ))}
                  </div>
                )}
              </div>
            ))}
          </div>
        </CardContent>
      </Card>

      <div className="grid gap-6 lg:grid-cols-2">
        {/* 已修课程与班级 */}
        <Card>
          <CardHeader className="flex flex-row items-center justify-between pb-3">
            <CardTitle className="flex items-center gap-2 text-base">
              <BookOpen className="size-4 text-primary" />
              在读课程班级 ({classes.length})
            </CardTitle>
            <Link href="/student/courses">
              <Button variant="ghost" size="sm" className="h-7 gap-1 text-xs">
                管理课程 <ArrowRight className="size-3" />
              </Button>
            </Link>
          </CardHeader>
          <CardContent className="space-y-2.5">
            {loading ? (
              <p className="py-6 text-center text-xs text-muted-foreground">加载中...</p>
            ) : classes.length === 0 ? (
              <p className="py-6 text-center text-xs text-muted-foreground">
                暂无已加入的教学班级，可前往「我的课程」输入邀请码加入
              </p>
            ) : (
              classes.map((cls) => (
                <div
                  key={cls.id}
                  className="flex items-center justify-between rounded-lg border px-3.5 py-2.5"
                >
                  <div>
                    <p className="text-sm font-medium">{cls.name}</p>
                    <p className="text-xs text-muted-foreground">
                      班级编号：{cls.code || cls.id.slice(0, 8)}
                    </p>
                  </div>
                  <Badge variant="secondary" className="text-xs">
                    {cls.studentCount ?? 0} 名同学
                  </Badge>
                </div>
              ))
            )}
          </CardContent>
        </Card>

        {/* 进行中与待开展实训 */}
        <Card>
          <CardHeader className="flex flex-row items-center justify-between pb-3">
            <CardTitle className="flex items-center gap-2 text-base">
              <FlaskConical className="size-4 text-primary" />
              实训排期与时长 ({activeSessions.length} 进行中 / {templates.length} 模板)
            </CardTitle>
            <Link href="/student/lab">
              <Button variant="ghost" size="sm" className="h-7 gap-1 text-xs">
                实验中心 <ArrowRight className="size-3" />
              </Button>
            </Link>
          </CardHeader>
          <CardContent className="space-y-2.5">
            {loading ? (
              <p className="py-6 text-center text-xs text-muted-foreground">加载中...</p>
            ) : templates.length === 0 ? (
              <p className="py-6 text-center text-xs text-muted-foreground">当前暂无可安排的实训任务</p>
            ) : (
              templates.slice(0, 6).map((tpl) => {
                const active = activeSessions.find((s) => s.templateId === tpl.id);
                return (
                  <div
                    key={tpl.id}
                    className="flex items-center justify-between gap-3 rounded-lg border px-3.5 py-2.5"
                  >
                    <div className="min-w-0">
                      <p className="truncate text-sm font-medium">{tpl.title}</p>
                      <p className="text-xs text-muted-foreground">
                        {tpl.courseCode} · 单次配额 {tpl.ttlMinutes} 分钟
                        {active ? ` · 开始于 ${formatTime(active.createdAt)}` : ""}
                      </p>
                    </div>
                    <Link href={active ? `/student/lab/${tpl.id}/workspace` : `/student/lab/${tpl.id}`}>
                      <Button size="sm" variant={active ? "default" : "outline"} className="shrink-0 text-xs">
                        {active ? "继续实验" : "查看"}
                      </Button>
                    </Link>
                  </div>
                );
              })
            )}
          </CardContent>
        </Card>
      </div>
    </div>
  );
}
