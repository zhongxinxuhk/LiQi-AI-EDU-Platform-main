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
}

interface LabSubmission {
  id: string;
  templateId: string;
  templateTitle: string;
  courseCode: string;
  status: string;
  createdAt: string;
}

interface ScheduleSlotItem {
  id: string;
  courseCode: string;
  courseTitle: string;
  className: string | null;
  weekday: number; // 1=Mon..7=Sun
  slotIndex: number; // 0..4
  startWeek: number;
  endWeek: number;
  room: string;
  semester: string;
}

interface DashboardPayload {
  classes: ClassItem[];
  templates: LabTemplate[];
  submissions: LabSubmission[];
}

const WEEKDAYS = ["周一", "周二", "周三", "周四", "周五", "周六", "周日"] as const;
const TIME_SLOTS = [
  { label: "08:00 - 09:40", index: 0 },
  { label: "10:00 - 11:40", index: 1 },
  { label: "14:00 - 15:40", index: 2 },
  { label: "16:00 - 17:40", index: 3 },
  { label: "19:00 - 20:40", index: 4 },
] as const;

export function ScheduleContent() {
  const [data, setData] = useState<DashboardPayload | null>(null);
  const [schedules, setSchedules] = useState<ScheduleSlotItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [refreshTick, setRefreshTick] = useState(0);

  const jsDay = new Date().getDay();
  const todayIndex = jsDay === 0 ? 6 : jsDay - 1;

  useEffect(() => {
    let active = true;
    (async () => {
      try {
        const [dashRes, schedRes] = await Promise.all([
          fetch("/api/dashboard/student", { cache: "no-store" }),
          fetch("/api/admin/academic/schedules", { cache: "no-store" }),
        ]);
        if (dashRes.ok && active) {
          setData((await dashRes.json()) as DashboardPayload);
        }
        if (schedRes.ok && active) {
          const list = (await schedRes.json()) as ScheduleSlotItem[];
          setSchedules(Array.isArray(list) ? list : []);
        }
        if (active) setError(null);
      } catch (e) {
        if (active) setError(e instanceof Error ? e.message : "加载课表失败");
      } finally {
        if (active) setLoading(false);
      }
    })();
    return () => {
      active = false;
    };
  }, [refreshTick]);

  const classes = data?.classes ?? [];
  const templates = data?.templates ?? [];
  const submissions = data?.submissions ?? [];
  const activeSessions = submissions.filter((s) => s.status === "IN_PROGRESS");

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div>
          <h1 className="flex items-center gap-2 text-xl font-bold">
            <Calendar className="size-5 text-primary" />
            我的教务周课表与实训排期
          </h1>
          <p className="text-xs text-muted-foreground">
            直连教务排课表（`edu_course_schedule`）与实训服务，今日为 {WEEKDAYS[todayIndex]}
          </p>
        </div>
        <Button
          variant="outline"
          size="sm"
          className="gap-1.5"
          onClick={() => {
            setLoading(true);
            setRefreshTick((v) => v + 1);
          }}
          disabled={loading}
        >
          <RefreshCw className={cn("size-3.5", loading && "animate-spin")} />
          刷新课表
        </Button>
      </div>

      {error && (
        <div className="rounded-lg border border-destructive/40 bg-destructive/5 px-4 py-3 text-sm text-destructive">
          {error}
        </div>
      )}

      {/* 真实教务周课表矩阵 */}
      <Card>
        <CardHeader className="pb-3">
          <CardTitle className="flex items-center justify-between text-base">
            <span className="flex items-center gap-2">
              <Clock className="size-4 text-primary" />
              标准周课表 ({schedules.length} 节已排课程)
            </span>
          </CardTitle>
        </CardHeader>
        <CardContent className="p-0">
          <div className="overflow-x-auto">
            <table className="w-full min-w-[700px] border-collapse text-sm">
              <thead>
                <tr>
                  <th className="w-28 border-b border-r bg-muted/40 px-3 py-2.5 text-center text-xs font-medium text-muted-foreground">
                    节次时间
                  </th>
                  {WEEKDAYS.map((day, i) => (
                    <th
                      key={day}
                      className={cn(
                        "border-b border-r px-2 py-2.5 text-center text-xs font-medium last:border-r-0",
                        i === todayIndex ? "bg-primary/5 font-semibold text-primary" : "text-muted-foreground"
                      )}
                    >
                      {day}
                    </th>
                  ))}
                </tr>
              </thead>
              <tbody>
                {TIME_SLOTS.map((slot) => (
                  <tr key={slot.label}>
                    <td className="border-b border-r bg-muted/30 px-2 py-3 text-center text-xs text-muted-foreground">
                      {slot.label}
                    </td>
                    {WEEKDAYS.map((_, dayIdx) => {
                      const entry = schedules.find(
                        (s) => s.weekday === dayIdx + 1 && s.slotIndex === slot.index
                      );
                      return (
                        <td
                          key={dayIdx}
                          className={cn(
                            "border-b border-r px-1.5 py-1.5 last:border-r-0",
                            dayIdx === todayIndex && "bg-primary/[0.02]"
                          )}
                        >
                          {entry ? (
                            <div className="rounded-lg border border-blue-200 bg-blue-50/70 px-2 py-1.5 dark:border-blue-800 dark:bg-blue-950/40">
                              <p className="text-xs font-medium text-blue-700 dark:text-blue-300">
                                {entry.courseTitle}
                              </p>
                              <p className="mt-0.5 text-[11px] text-muted-foreground">
                                {entry.room} · 第{entry.startWeek}-{entry.endWeek}周
                              </p>
                            </div>
                          ) : (
                            <div className="flex min-h-[42px] items-center justify-center">
                              <span className="text-[11px] text-muted-foreground/40">—</span>
                            </div>
                          )}
                        </td>
                      );
                    })}
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </CardContent>
      </Card>

      <div className="grid gap-6 lg:grid-cols-2">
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
            {classes.length === 0 ? (
              <p className="py-6 text-center text-xs text-muted-foreground">
                暂无已加入的教学班级，可前往「我的课程」或「机构域引导页」输入班级邀请码加入
              </p>
            ) : (
              classes.map((cls) => (
                <div key={cls.id} className="flex items-center justify-between rounded-lg border px-3.5 py-2.5">
                  <div>
                    <p className="text-sm font-medium">{cls.name}</p>
                    <p className="text-xs text-muted-foreground">班级编号：{cls.code || cls.id.slice(0, 8)}</p>
                  </div>
                  <Badge variant="secondary" className="text-xs">
                    {cls.studentCount ?? 0} 名同学
                  </Badge>
                </div>
              ))
            )}
          </CardContent>
        </Card>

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
            {templates.length === 0 ? (
              <p className="py-6 text-center text-xs text-muted-foreground">当前暂无可安排的实训任务</p>
            ) : (
              templates.slice(0, 6).map((tpl) => {
                const active = activeSessions.find((s) => s.templateId === tpl.id);
                return (
                  <div key={tpl.id} className="flex items-center justify-between gap-3 rounded-lg border px-3.5 py-2.5">
                    <div className="min-w-0">
                      <p className="truncate text-sm font-medium">{tpl.title}</p>
                      <p className="text-xs text-muted-foreground">
                        {tpl.courseCode} · 单次配额 {tpl.ttlMinutes} 分钟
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
