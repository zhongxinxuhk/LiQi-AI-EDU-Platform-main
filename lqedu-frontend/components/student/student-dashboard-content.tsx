"use client";

import { useCallback, useEffect, useState } from "react";
import Link from "next/link";
import { useTranslations } from "@/lib/static-translations";
import {
  Bell,
  BookOpen,
  Brain,
  Calendar,
  ChevronRight,
  ClipboardCheck,
  FileText,
  FlaskConical,
  Info,
  RefreshCw,
  Trophy,
} from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";

/**
 * 学生学习工作台（真实数据）。
 *
 * <p>对应方案文档 §4.1「学生·学习工作台」：本页<b>不新增后端接口</b>，
 * 复用既有 A 类能力——{@code GET /api/admin/students/{id}/courses}（经
 * {@code /api/student/courses} 转发，服务端强制取会话 userId）、
 * {@code /api/student/notifications}（列表 + 未读数），
 * 以及第 2 期接入的 {@code GET /api/admin/students/{id}/schedule}
 * （经 {@code /api/student/schedule} 转发，服务端强制取会话 userId）。
 *
 * <p>与原写死版本的差异（接线即纠错）：原 mock 的 {@code COURSES.progress}
 * （学习进度 %）后端无数据源（{@code CourseResponse} 不含该字段），故不再展示假进度条；
 * {@code SCHEDULE_TODAY} 已于第 2 期改为真实课表（{@code edu_schedule_slot}）——
 * 因教学周历未接入、无法推算「当前教学周」，今日课表按<b>星期</b>匹配，
 * 每条附真实周次区间，缺口明细来自后端 {@code notIntegrated}；
 * {@code APPLICATIONS}（申请进度）仍无数据源，顺延至第 4 期
 * （动表前需先确认审批层级规则），当前显式标注「未接入」。
 * 快捷入口由死按钮改为真实 {@code Link}，避免「点了没反应」。
 */
type StudentCourse = {
  id: string;
  code: string | null;
  name: string;
  status: string;
  studentCount: number;
};

type NotificationItem = {
  id: string;
  title: string;
  content: string | null;
  link: string | null;
  createdAt: string | null;
  unread: boolean;
};

type NotificationPage = {
  items: NotificationItem[];
  total: number;
};

/** 课表时段（字段与后端 ScheduleSlotResponse 对齐；这里只取展示需要的部分）。 */
type ScheduleSlot = {
  id: string;
  courseName: string;
  room: string | null;
  teacherName: string | null;
  weekday: number;
  period: number;
  startWeek: number;
  endWeek: number;
};

type SchedulePayload = {
  slots?: unknown;
  notIntegrated?: unknown;
};

function formatTime(value: string | null) {
  if (!value) return "—";
  const date = new Date(value);
  const diffMinutes = Math.round((Date.now() - date.getTime()) / 60000);
  if (diffMinutes < 1) return "刚刚";
  if (diffMinutes < 60) return `${diffMinutes} 分钟前`;
  if (diffMinutes < 60 * 24) return `${Math.round(diffMinutes / 60)} 小时前`;
  if (diffMinutes < 60 * 24 * 2) return "昨天";
  return date.toLocaleDateString("zh-CN");
}

function courseStatusMeta(status: string, published: string, draft: string) {
  return status === "ACTIVE"
    ? { label: published, variant: "default" as const }
    : { label: draft, variant: "secondary" as const };
}

function readScheduleSlots(value: unknown): ScheduleSlot[] {
  if (!Array.isArray(value)) {
    return [];
  }
  return value.filter((item): item is ScheduleSlot => {
    if (!item || typeof item !== "object") return false;
    const slot = item as Partial<ScheduleSlot>;
    return typeof slot.id === "string"
      && typeof slot.courseName === "string"
      && typeof slot.weekday === "number"
      && typeof slot.period === "number";
  });
}

function readStringList(value: unknown): string[] {
  return Array.isArray(value) ? value.filter((item): item is string => typeof item === "string") : [];
}

export function StudentDashboardContent() {
  const t = useTranslations("Student");

  const [courses, setCourses] = useState<StudentCourse[]>([]);
  const [notifications, setNotifications] = useState<NotificationItem[]>([]);
  const [notificationTotal, setNotificationTotal] = useState(0);
  const [unreadCount, setUnreadCount] = useState<number | null>(null);
  const [scheduleSlots, setScheduleSlots] = useState<ScheduleSlot[]>([]);
  const [scheduleNotIntegrated, setScheduleNotIntegrated] = useState<string[]>([]);
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [error, setError] = useState("");

  const load = useCallback(async (silent = false) => {
    if (silent) {
      setRefreshing(true);
    } else {
      setLoading(true);
    }
    setError("");
    try {
      const [courseResult, notificationResult, unreadResult, scheduleResult] = await Promise.allSettled([
        fetchJson<StudentCourse[]>("/api/student/courses"),
        fetchJson<NotificationPage>("/api/student/notifications?page=1&pageSize=5"),
        fetchJson<{ count: number }>("/api/student/notifications/unread-count"),
        // 不传 week：后端返回全部生效时段（教学周历未接入，无法推算「当前周」）
        fetchJson<SchedulePayload>("/api/student/schedule"),
      ]);

      const failures: string[] = [];

      if (courseResult.status === "fulfilled") {
        setCourses(Array.isArray(courseResult.value) ? courseResult.value : []);
      } else {
        failures.push("课程列表");
      }

      if (notificationResult.status === "fulfilled") {
        const page = notificationResult.value;
        setNotifications(Array.isArray(page.items) ? page.items : []);
        setNotificationTotal(typeof page.total === "number" ? page.total : 0);
      } else {
        failures.push("通知列表");
      }

      if (unreadResult.status === "fulfilled") {
        setUnreadCount(typeof unreadResult.value.count === "number" ? unreadResult.value.count : 0);
      } else {
        failures.push("未读数");
      }

      if (scheduleResult.status === "fulfilled") {
        setScheduleSlots(readScheduleSlots(scheduleResult.value.slots));
        setScheduleNotIntegrated(readStringList(scheduleResult.value.notIntegrated));
      } else {
        failures.push("课表");
      }

      if (failures.length === 4) {
        setError("获取工作台数据失败。");
      } else if (failures.length > 0) {
        setError(`部分数据获取失败：${failures.join("、")}。`);
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : "获取工作台数据失败。");
    } finally {
      setLoading(false);
      setRefreshing(false);
    }
  }, []);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      void load();
    }, 0);
    return () => window.clearTimeout(timer);
  }, [load]);

  // JS getDay(): 0=周日 … 6=周六 → 后端约定 1=周一 … 7=周日
  const jsDay = new Date().getDay();
  const todayWeekday = jsDay === 0 ? 7 : jsDay;
  const todaySlots = scheduleSlots
    .filter((slot) => slot.weekday === todayWeekday)
    .sort((a, b) => a.period - b.period);

  const quickApps = [
    { icon: BookOpen, label: t("dashboard.quick.courses"), href: "/student/courses", value: courses.length > 0 ? `${courses.length} 门` : "—" },
    { icon: FlaskConical, label: t("dashboard.quick.lab"), href: "/student/lab", value: t("dashboard.notIntegrated") },
    { icon: Brain, label: t("dashboard.quick.ai"), href: "/student/ai", value: t("dashboard.notIntegrated") },
    { icon: ClipboardCheck, label: t("dashboard.quick.exam"), href: "/student/exam", value: t("dashboard.notIntegrated") },
    { icon: Trophy, label: t("dashboard.quick.competition"), href: "/student/competition", value: t("dashboard.notIntegrated") },
    {
      icon: Calendar,
      label: t("dashboard.quick.schedule"),
      href: "/student/schedule",
      value: scheduleSlots.length > 0 ? `今日 ${todaySlots.length} 节` : "暂无排课",
    },
  ];

  const heroStats: [string, string][] = [
    [t("dashboard.enrolledCourses"), courses.length > 0 ? `${courses.length} 门` : "—"],
    [t("dashboard.unreadNotifications"), unreadCount === null ? "—" : String(unreadCount)],
    ["待完成实验", t("dashboard.notIntegrated")],
  ];

  return (
    <div className="console-page space-y-5">
      <section className="console-hero console-hero-grid">
        <div className="flex flex-col gap-5 xl:flex-row xl:items-center xl:justify-between">
          <div>
            <Badge variant="secondary" className="mb-3">Learning Workspace</Badge>
            <h1 className="text-2xl font-semibold tracking-tight">学习控制台</h1>
            <p className="mt-2 max-w-2xl text-sm leading-6 text-muted-foreground">
              聚合您在学课程、今日课表与站内通知，全部按当前登录学生维度实时统计；
              申请与实验进度等能力尚未接入，均显式标注，不以假数据填充。
            </p>
          </div>
          <div className="flex flex-col items-stretch gap-2">
            <Button
              variant="outline"
              size="sm"
              className="gap-2"
              onClick={() => void load(true)}
              disabled={refreshing || loading}
            >
              <RefreshCw className={`size-4${refreshing ? " animate-spin" : ""}`} /> 刷新
            </Button>
            <div className="grid gap-2 sm:grid-cols-3">
              {heroStats.map(([label, value]) => (
                <div
                  key={label}
                  className="rounded-xl border border-border/70 bg-background/50 px-4 py-3 text-center"
                >
                  <p className="truncate text-lg font-semibold">{value}</p>
                  <p className="truncate text-[11px] text-muted-foreground">{label}</p>
                </div>
              ))}
            </div>
          </div>
        </div>
      </section>

      {error && (
        <p className="rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-700">
          {error}
        </p>
      )}

      {loading && courses.length === 0 && notifications.length === 0 ? (
        <p className="py-16 text-center text-sm text-muted-foreground">加载中...</p>
      ) : (
        <>
          <section className="grid gap-4 sm:grid-cols-2 xl:grid-cols-6">
            {quickApps.map((app) => {
              const Icon = app.icon;
              return (
                <Link
                  key={app.label}
                  href={app.href}
                  className="console-module-card group text-left transition-transform hover:-translate-y-0.5"
                >
                  <div className="flex items-start justify-between gap-3">
                    <span className="console-icon-tile">
                      <Icon className="size-5" />
                    </span>
                    <ChevronRight className="size-4 text-muted-foreground transition-transform group-hover:translate-x-1" />
                  </div>
                  <p className="mt-4 text-sm font-semibold">{app.label}</p>
                  <p className="mt-1 text-xs text-muted-foreground">{app.value}</p>
                </Link>
              );
            })}
          </section>

          <section className="grid gap-4 xl:grid-cols-[1.35fr_0.65fr]">
            <div className="console-panel">
              <PanelHeader icon={BookOpen} title={t("dashboard.myCourses")} href="/student/courses" action={t("dashboard.viewAll")} />
              <div className="mt-4 grid gap-3 md:grid-cols-2 xl:grid-cols-3">
                {courses.length > 0 ? (
                  courses.map((course) => {
                    const meta = courseStatusMeta(course.status, "进行中", "未开课");
                    return (
                      <Link
                        key={course.id}
                        href={`/student/courses/${course.id}`}
                        className="console-module-card overflow-hidden p-0 transition-shadow hover:shadow-md"
                      >
                        <div className="flex h-16 items-center justify-between border-b bg-muted/35 px-4">
                          <span className="console-icon-tile">
                            <BookOpen className="size-5" />
                          </span>
                          <Badge variant={meta.variant}>{meta.label}</Badge>
                        </div>
                        <div className="p-4">
                          <p className="line-clamp-1 text-sm font-semibold">{course.name}</p>
                          <p className="mt-1 text-xs text-muted-foreground">
                            {course.code ?? "未编码"}
                          </p>
                        </div>
                      </Link>
                    );
                  })
                ) : (
                  <p className="py-8 text-center text-sm text-muted-foreground md:col-span-2 xl:col-span-3">
                    暂无在学课程。
                  </p>
                )}
              </div>
            </div>

            <div className="console-panel">
              <PanelHeader icon={Bell} title={t("dashboard.notifications")} href="/student/notifications" action={t("dashboard.viewAll")} />
              <div className="mt-4 space-y-3">
                {notifications.length > 0 ? (
                  notifications.map((item) => (
                    <div
                      key={item.id}
                      className="flex items-start gap-3 rounded-lg p-2 transition-colors hover:bg-muted/50"
                    >
                      <span
                        className={`mt-1.5 size-2.5 shrink-0 rounded-full ${item.unread ? "bg-red-500" : "bg-muted-foreground/30"}`}
                      />
                      <div className="min-w-0 flex-1">
                        <p className={`line-clamp-1 text-sm ${item.unread ? "font-medium" : "text-muted-foreground"}`}>
                          {item.title}
                        </p>
                        <p className="mt-1 text-xs text-muted-foreground">{formatTime(item.createdAt)}</p>
                      </div>
                    </div>
                  ))
                ) : (
                  <p className="py-8 text-center text-sm text-muted-foreground">暂无通知。</p>
                )}
                {notificationTotal > notifications.length && (
                  <p className="text-center text-xs text-muted-foreground">
                    共 {notificationTotal} 条，仅展示最近 {notifications.length} 条
                  </p>
                )}
              </div>
            </div>
          </section>

          <section className="grid gap-4 xl:grid-cols-2">
            <div className="console-panel">
              <PanelHeader icon={Calendar} title={t("dashboard.mySchedule")} href="/student/schedule" action={t("dashboard.viewAll")} />
              <div className="mt-4 space-y-2">
                {todaySlots.length > 0 ? (
                  todaySlots.map((slot) => (
                    <div
                      key={slot.id}
                      className="flex items-start gap-3 rounded-lg border px-3 py-2"
                    >
                      <span className="mt-0.5 shrink-0 rounded-md bg-muted px-1.5 py-0.5 text-[11px] font-medium">
                        第 {slot.period} 节
                      </span>
                      <div className="min-w-0 flex-1">
                        <p className="line-clamp-1 text-sm font-medium">{slot.courseName}</p>
                        <p className="mt-0.5 text-xs text-muted-foreground">
                          {[slot.room ?? "教室待定", slot.teacherName ?? "教师待定"].join(" · ")}
                        </p>
                      </div>
                      <span className="shrink-0 text-[11px] text-muted-foreground">
                        第 {slot.startWeek}-{slot.endWeek} 周
                      </span>
                    </div>
                  ))
                ) : scheduleSlots.length > 0 ? (
                  <p className="py-8 text-center text-sm text-muted-foreground">今天没有排课。</p>
                ) : (
                  <p className="py-8 text-center text-sm text-muted-foreground">暂无排课记录。</p>
                )}

                {/*
                  教学周历未接入 → 无法推算「当前教学周」，因此今日课表按星期匹配，
                  周次范围以标签形式附在每条上；缺口明细来自后端 notIntegrated。
                */}
                {scheduleNotIntegrated.length > 0 && (
                  <div className="flex items-start gap-2 rounded-lg border border-dashed px-3 py-2">
                    <Info className="mt-0.5 size-3.5 shrink-0 text-muted-foreground" />
                    <p className="line-clamp-2 flex-1 text-[11px] leading-relaxed text-muted-foreground">
                      {scheduleNotIntegrated[0]}
                    </p>
                    <Badge variant="outline" className="shrink-0 text-[10px]">
                      {t("dashboard.notIntegrated")}
                    </Badge>
                  </div>
                )}
              </div>
            </div>

            <div className="console-panel">
              <PanelHeader icon={FileText} title={t("dashboard.myApplications")} href="/student/applications" action={t("dashboard.viewAll")} />
              <div className="mt-4 rounded-lg border border-dashed px-3 py-10 text-center">
                <Info className="mx-auto mb-3 size-8 opacity-40 text-muted-foreground" />
                <p className="text-sm text-muted-foreground">
                  资源申请与审批流后端尚未接入，计划第 4 期实现（动表前需先确认审批层级规则）。
                </p>
                <Badge variant="secondary" className="mt-3 text-[10px]">
                  {t("dashboard.notIntegrated")}
                </Badge>
              </div>
            </div>
          </section>
        </>
      )}
    </div>
  );
}

/** 统一的后端 BFF 取数：非 2xx 即抛错，错误信息优先取后端 message。 */
async function fetchJson<T>(url: string): Promise<T> {
  const response = await fetch(url, { cache: "no-store", credentials: "include" });
  const body = (await response.json()) as T & { message?: string };
  if (!response.ok) {
    throw new Error(body?.message ?? "请求失败。");
  }
  return body;
}

function PanelHeader({
  icon: Icon,
  title,
  href,
  action,
}: {
  icon: typeof BookOpen;
  title: string;
  href?: string;
  action?: string;
}) {
  return (
    <div className="flex items-center justify-between gap-3">
      <div className="flex items-center gap-3">
        <span className="console-icon-tile">
          <Icon className="size-4" />
        </span>
        <h2 className="text-base font-semibold">{title}</h2>
      </div>
      {action && href && (
        <Link
          href={href}
          className="flex items-center gap-1 text-xs text-muted-foreground hover:text-primary"
        >
          {action}
          <ChevronRight className="size-3" />
        </Link>
      )}
    </div>
  );
}
