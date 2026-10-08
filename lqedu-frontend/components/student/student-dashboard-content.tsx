"use client";

import { useCallback, useEffect, useState } from "react";
import Link from "next/link";
import { getTranslations, type Translator } from "@/lib/static-translations";
import { listLabs } from "@/lib/labs/api";
import {
  Bell,
  BookOpen,
  Brain,
  Calendar,
  ChevronRight,
  ClipboardCheck,
  Clock,
  FileText,
  FlaskConical,
  Info,
  LayoutGrid,
  RefreshCw,
  Sparkles,
  Trophy,
  Zap,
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
 * <p><b>版式与原版（34d75af）逐块保持一致</b>（技术约定 §六.7：只实现功能、不改原 UI）：
 * 同样的 hero 三格概览、同样的 6 格快捷入口（{@code xl:grid-cols-6}）、
 * 同样的「我的课程 / 我的课表」两栏（{@code xl:grid-cols-[1.45fr_0.55fr]}）、
 * 同样的「应用中心 /（通知 + 我的申请）」两栏（{@code xl:grid-cols-[0.9fr_1.1fr]}，
 * 右栏为 {@code md:grid-cols-2}），以及三处 {@code console-status-row} 行式布局。
 * 相对原版只新增落地必需的状态分支（加载中 / 失败提示 / 空态）与刷新按钮。
 *
 * <p>原 mock 的编造数据已全部移除，无数据源者按「保留外观 + 数据位标注未接入」处理：
 * <ul>
 *   <li>hero 的 待完成实验 / AI 调用：无数据源，数据位标注「未接入」；
 *       首格改为真实今日排课数，中间格改为真实未读通知数；</li>
 *   <li>{@code COURSES.progress}（学习进度 %）：{@code CourseResponse} 不含该字段，已移除假进度条；</li>
 *   <li>{@code SCHEDULE_TODAY}：已改为真实课表（{@code edu_schedule_slot}）。因教学周历未接入、
 *       无法推算「当前教学周」，今日课表按<b>星期</b>匹配，每条附真实周次区间，
 *       缺口明细来自后端 {@code notIntegrated}；</li>
 *   <li>{@code APPLICATIONS}（申请进度）：已改接真实申请（{@code GET /api/student/applications}，
 *       第 4 期子束 3）；新建与审批链路未接入，缺口由后端 {@code notIntegrated} 声明。</li>
 *   <li>快捷入口「实验 / AI 实训 / 考试 / 竞赛」已接真：目录/清单来自 {@code /api/labs}、
 *       {@code /api/student/ai/models}（仅启用模型）、{@code /api/student/exams}、
 *       {@code /api/student/competitions}（会话身份由服务端填充），显示真实数量；
 *       空数据显示「暂无*」，取数失败显示「—」。</li>
 * </ul>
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

/** 工作台「我的申请」块的最小字段集（类别文案由申请页负责，此处不渲染）。 */
type DashboardApplication = {
  id: string;
  title: string;
  status: "pending" | "approved" | "rejected";
  createdAt: string | null;
};

type ApplicationsPayload = {
  applications?: unknown;
};

/** 后端状态（枚举名）→ 页面状态；未知值不进入渲染（契约校验降级掉该行）。 */
const APPLICATION_STATUS: Record<string, DashboardApplication["status"]> = {
  PENDING: "pending",
  APPROVED: "approved",
  REJECTED: "rejected",
};

const APPLICATION_STATUS_LABEL: Record<DashboardApplication["status"], string> = {
  pending: "applications.status.pending",
  approved: "applications.status.approved",
  rejected: "applications.status.rejected",
};

const APPLICATION_BADGE_VARIANT: Record<
  DashboardApplication["status"],
  "default" | "secondary" | "destructive"
> = {
  pending: "secondary",
  approved: "default",
  rejected: "destructive",
};

function readDashboardApplications(value: unknown): DashboardApplication[] {
  if (!Array.isArray(value)) {
    return [];
  }
  const applications: DashboardApplication[] = [];
  for (const item of value) {
    if (!item || typeof item !== "object") continue;
    const source = item as Record<string, unknown>;
    const status =
      typeof source.status === "string" ? APPLICATION_STATUS[source.status] : undefined;
    if (!status) continue;
    if (typeof source.id !== "string" || typeof source.title !== "string") continue;
    applications.push({
      id: source.id,
      title: source.title,
      status,
      createdAt: typeof source.createdAt === "string" ? source.createdAt : null,
    });
  }
  return applications;
}

/** 考试 / 竞赛列表载荷（快捷入口只统计数量，对象元素契约与列表页一致）。 */
type ExamsPayload = { exams?: unknown };
type CompetitionsPayload = { competitions?: unknown };

/** 统计数组中的对象元素个数（非数组 / 非对象元素不计入，不抛错）。 */
function countListItems(value: unknown): number {
  return Array.isArray(value)
    ? value.filter((item) => item !== null && typeof item === "object").length
    : 0;
}

/** 快捷入口取值：null（未就绪 / 取数失败）→「—」；0 →「暂无*」；>0 → 计数文案。 */
function quickStatValue(count: number | null, format: (count: number) => string, empty: string): string {
  if (count === null) return "—";
  return count > 0 ? format(count) : empty;
}

/**
 * 原版写死的「应用中心」四格。
 *
 * <p>这四项不是业务数据，而是平台「应用中心」（{@code /student/apps}）内
 * 真实存在的应用入口（该页共 8 个应用，此处取原版的四个）。
 * 原版是无 onClick 的死按钮，现改为跳转真实路由，避免「点了没反应」。
 */
const APP_CENTER_ENTRIES = [
  { key: "jupyter", nameKey: "dashboard.apps.jupyter", descKey: "dashboard.apps.jupyterDesc", icon: FlaskConical },
  { key: "vscode", nameKey: "dashboard.apps.vscode", descKey: "dashboard.apps.vscodeDesc", icon: Sparkles },
  { key: "training", nameKey: "dashboard.apps.training", descKey: "dashboard.apps.trainingDesc", icon: Zap },
  { key: "kb", nameKey: "dashboard.apps.kb", descKey: "dashboard.apps.kbDesc", icon: Brain },
] as const;

function formatTime(value: string | null, t: Translator) {
  if (!value) return "—";
  const date = new Date(value);
  const diffMinutes = Math.round((Date.now() - date.getTime()) / 60000);
  if (diffMinutes < 1) return t("dashboard.time.justNow");
  if (diffMinutes < 60) return t("dashboard.time.minutesAgo", { count: diffMinutes });
  if (diffMinutes < 60 * 24) return t("dashboard.time.hoursAgo", { count: Math.round(diffMinutes / 60) });
  if (diffMinutes < 60 * 24 * 2) return t("dashboard.time.yesterday");
  return date.toLocaleDateString("zh-CN");
}

function courseStatusMeta(status: string, active: string, inactive: string) {
  return status === "ACTIVE"
    ? { label: active, variant: "default" as const }
    : { label: inactive, variant: "secondary" as const };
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
  const t = getTranslations("Student");

  const [courses, setCourses] = useState<StudentCourse[]>([]);
  const [notifications, setNotifications] = useState<NotificationItem[]>([]);
  const [notificationTotal, setNotificationTotal] = useState(0);
  const [unreadCount, setUnreadCount] = useState<number | null>(null);
  const [scheduleSlots, setScheduleSlots] = useState<ScheduleSlot[]>([]);
  const [scheduleNotIntegrated, setScheduleNotIntegrated] = useState<string[]>([]);
  const [scheduleReady, setScheduleReady] = useState(false);
  const [applications, setApplications] = useState<DashboardApplication[]>([]);
  // 快捷入口计数：null = 未就绪 / 取数失败（显示「—」），0 = 空数据（显示「暂无*」）
  const [examsCount, setExamsCount] = useState<number | null>(null);
  const [competitionsCount, setCompetitionsCount] = useState<number | null>(null);
  const [labsCount, setLabsCount] = useState<number | null>(null);
  const [aiModelsCount, setAiModelsCount] = useState<number | null>(null);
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
      const [
        courseResult,
        notificationResult,
        unreadResult,
        scheduleResult,
        applicationResult,
        examResult,
        competitionResult,
        labResult,
        aiModelResult,
      ] = await Promise.allSettled([
        fetchJson<StudentCourse[]>("/api/student/courses", t),
        fetchJson<NotificationPage>("/api/student/notifications?page=1&pageSize=5", t),
        fetchJson<{ count: number }>("/api/student/notifications/unread-count", t),
        // 不传 week：后端返回全部生效时段（教学周历未接入，无法推算「当前周」）
        fetchJson<SchedulePayload>("/api/student/schedule", t),
        fetchJson<ApplicationsPayload>("/api/student/applications", t),
        // 快捷入口计数（实验目录 / 可用模型 / 考试 / 竞赛真实清单）
        fetchJson<ExamsPayload>("/api/student/exams", t),
        fetchJson<CompetitionsPayload>("/api/student/competitions", t),
        listLabs(),
        fetchJson<unknown>("/api/student/ai/models", t),
      ]);

      const failures: string[] = [];

      if (courseResult.status === "fulfilled") {
        setCourses(Array.isArray(courseResult.value) ? courseResult.value : []);
      } else {
        failures.push(t("dashboard.failureLabels.courses"));
      }

      if (notificationResult.status === "fulfilled") {
        const page = notificationResult.value;
        setNotifications(Array.isArray(page.items) ? page.items : []);
        setNotificationTotal(typeof page.total === "number" ? page.total : 0);
      } else {
        failures.push(t("dashboard.failureLabels.notifications"));
      }

      if (unreadResult.status === "fulfilled") {
        setUnreadCount(typeof unreadResult.value.count === "number" ? unreadResult.value.count : 0);
      } else {
        failures.push(t("dashboard.failureLabels.unread"));
      }

      if (scheduleResult.status === "fulfilled") {
        setScheduleSlots(readScheduleSlots(scheduleResult.value.slots));
        setScheduleNotIntegrated(readStringList(scheduleResult.value.notIntegrated));
        setScheduleReady(true);
      } else {
        setScheduleReady(false);
        failures.push(t("dashboard.failureLabels.schedule"));
      }

      if (applicationResult.status === "fulfilled") {
        setApplications(readDashboardApplications(applicationResult.value.applications));
      } else {
        failures.push(t("dashboard.failureLabels.applications"));
      }

      if (examResult.status === "fulfilled") {
        setExamsCount(countListItems(examResult.value.exams));
      } else {
        failures.push(t("dashboard.failureLabels.exams"));
      }

      if (competitionResult.status === "fulfilled") {
        setCompetitionsCount(countListItems(competitionResult.value.competitions));
      } else {
        failures.push(t("dashboard.failureLabels.competitions"));
      }

      if (labResult.status === "fulfilled") {
        setLabsCount(labResult.value.length);
      } else {
        failures.push(t("dashboard.failureLabels.labs"));
      }

      if (aiModelResult.status === "fulfilled") {
        setAiModelsCount(countListItems(aiModelResult.value));
      } else {
        failures.push(t("dashboard.failureLabels.aiModels"));
      }

      if (failures.length === 9) {
        setError(t("dashboard.loadFailed"));
      } else if (failures.length > 0) {
        setError(t("dashboard.partialFailure", { items: failures.join("、") }));
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : t("dashboard.loadFailed"));
    } finally {
      setLoading(false);
      setRefreshing(false);
    }
  }, [t]);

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
    { icon: BookOpen, label: t("dashboard.quick.courses"), href: "/student/courses", value: courses.length > 0 ? t("dashboard.coursesCount", { count: courses.length }) : "—" },
    {
      icon: FlaskConical,
      label: t("dashboard.quick.lab"),
      href: "/student/lab",
      value: quickStatValue(labsCount, (count) => t("dashboard.labsCount", { count }), t("dashboard.labsNone")),
    },
    {
      icon: Brain,
      label: t("dashboard.quick.ai"),
      href: "/student/ai",
      value: quickStatValue(aiModelsCount, (count) => t("dashboard.aiModelsCount", { count }), t("dashboard.aiModelsNone")),
    },
    {
      icon: ClipboardCheck,
      label: t("dashboard.quick.exam"),
      href: "/student/exam",
      value: quickStatValue(examsCount, (count) => t("dashboard.examsCount", { count }), t("dashboard.examsNone")),
    },
    {
      icon: Trophy,
      label: t("dashboard.quick.competition"),
      href: "/student/competition",
      value: quickStatValue(competitionsCount, (count) => t("dashboard.competitionsCount", { count }), t("dashboard.competitionsNone")),
    },
    {
      icon: Calendar,
      label: t("dashboard.quick.schedule"),
      href: "/student/schedule",
      value: scheduleSlots.length > 0 ? t("dashboard.todayClasses", { count: todaySlots.length }) : t("dashboard.noScheduleShort"),
    },
  ];

  /**
   * hero 右侧三格。原版为编造的「今日课程 4 / 待完成实验 7 / AI 调用 34」：
   * 首格改为真实今日排课数，中间格改为真实未读通知数，
   * 末格「待完成实验」无数据源 —— 目录契约 {@code StudentLabSummaryResponse} 无状态 /
   * 进度字段，后端 {@code LabService} 亦声明「平台暂无学生-实验进度数据」；数据位标注
   * 「未接入」为终态口径（P1-18 收口，见方案 §5.1.4-33）。
   */
  const heroStats: [string, string][] = [
    [t("dashboard.heroTodayCourses"), scheduleReady ? String(todaySlots.length) : "—"],
    [t("dashboard.unreadNotifications"), unreadCount === null ? "—" : String(unreadCount)],
    [t("dashboard.heroPendingExperiments"), t("dashboard.notIntegrated")],
  ];

  return (
    <div className="console-page space-y-5">
      <section className="console-hero console-hero-grid">
        <div className="flex flex-col gap-5 xl:flex-row xl:items-center xl:justify-between">
          <div>
            <Badge variant="secondary" className="mb-3">Learning Workspace</Badge>
            <h1 className="text-2xl font-semibold tracking-tight">{t("dashboard.heroTitle")}</h1>
            <p className="mt-2 max-w-2xl text-sm leading-6 text-muted-foreground">
              {t("dashboard.heroSubtitle")}
            </p>
          </div>
          <div className="flex flex-col items-end gap-2">
            {/* 原版 hero 无按钮；刷新为落地必需的功能控件（重取真实接口） */}
            <Button
              variant="outline"
              size="sm"
              className="gap-2"
              onClick={() => void load(true)}
              disabled={refreshing || loading}
            >
              <RefreshCw className={`size-4${refreshing ? " animate-spin" : ""}`} /> {t("dashboard.refresh")}
            </Button>
            <div className="grid gap-2 sm:grid-cols-3">
              {heroStats.map(([label, value]) => (
                <div
                  key={label}
                  className="rounded-xl border border-border/70 bg-background/50 px-4 py-3 text-center"
                >
                  <p className="text-lg font-semibold">{value}</p>
                  <p className="text-[11px] text-muted-foreground">{label}</p>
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
        <p className="py-16 text-center text-sm text-muted-foreground">{t("dashboard.loading")}</p>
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

          <section className="grid gap-4 xl:grid-cols-[1.45fr_0.55fr]">
            <div className="console-panel">
              <PanelHeader icon={BookOpen} title={t("dashboard.myCourses")} href="/student/courses" action={t("dashboard.viewAll")} />
              <div className="mt-4 grid gap-3 md:grid-cols-2 xl:grid-cols-3">
                {courses.length > 0 ? (
                  courses.map((course) => {
                    const meta = courseStatusMeta(course.status, t("dashboard.statusActive"), t("dashboard.statusInactive"));
                    return (
                      <Link
                        key={course.id}
                        href={`/student/courses/${course.id}`}
                        className="console-module-card overflow-hidden p-0"
                      >
                        <div className="flex h-16 items-center justify-between border-b bg-muted/35 px-4">
                          <span className="console-icon-tile">
                            <BookOpen className="size-5" />
                          </span>
                          {/* 原版徽标为编造的学习进度 %；CourseResponse 无该字段，改为真实开课状态 */}
                          <Badge variant={meta.variant}>{meta.label}</Badge>
                        </div>
                        <div className="p-4">
                          <p className="line-clamp-1 text-sm font-semibold">{course.name}</p>
                          <p className="mt-1 text-xs text-muted-foreground">
                            {course.code ?? t("dashboard.noCode")}
                          </p>
                        </div>
                      </Link>
                    );
                  })
                ) : (
                  <p className="py-8 text-center text-sm text-muted-foreground md:col-span-2 xl:col-span-3">
                    {t("dashboard.emptyCourses")}
                  </p>
                )}
              </div>
            </div>

            <div className="console-panel">
              <PanelHeader icon={Calendar} title={t("dashboard.mySchedule")} href="/student/schedule" action={t("dashboard.today")} />
              <div className="mt-4 space-y-3">
                {todaySlots.length > 0 ? (
                  todaySlots.map((slot) => (
                    <div
                      key={slot.id}
                      className="console-status-row flex items-start gap-3 p-3"
                    >
                      <div className="mt-1 flex h-10 w-1 shrink-0 rounded-full bg-primary/45" />
                      <div className="min-w-0 flex-1">
                        <p className="truncate text-sm font-medium">{slot.courseName}</p>
                        <div className="mt-1 flex flex-wrap items-center gap-2 text-xs text-muted-foreground">
                          <Clock className="size-3" />
                          <span>{t("dashboard.period", { period: slot.period })}</span>
                          <span>{slot.room ?? t("dashboard.roomTbd")}</span>
                          {/* 原版此处为编造的「理论/实验/实训」；后端无该字段，改为真实生效周次 */}
                          <Badge variant="outline" className="h-5 text-[10px]">
                            {t("dashboard.weekRange", { start: slot.startWeek, end: slot.endWeek })}
                          </Badge>
                        </div>
                      </div>
                    </div>
                  ))
                ) : (
                  <p className="py-8 text-center text-sm text-muted-foreground">
                    {scheduleReady ? t("dashboard.emptyToday") : t("dashboard.emptySchedule")}
                  </p>
                )}

                {/*
                  教学周历未接入 → 无法推算「当前教学周」，因此今日课表按星期匹配，
                  周次范围以徽标形式附在每条上；缺口明细来自后端 notIntegrated。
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
          </section>

          <section className="grid gap-4 xl:grid-cols-[0.9fr_1.1fr]">
            <div className="console-panel">
              <PanelHeader icon={LayoutGrid} title={t("dashboard.appCenter")} href="/student/apps" action={t("dashboard.viewAll")} />
              <div className="mt-4 grid grid-cols-2 gap-3">
                {APP_CENTER_ENTRIES.map((app) => {
                  const Icon = app.icon;
                  return (
                    /* 原版此四项为无 onClick 的死按钮，按「保留外观 + 接真实路由」处理 */
                    <Link
                      key={app.key}
                      href="/student/apps"
                      className="console-status-row flex items-center gap-3 p-3 text-left"
                    >
                      <span className="console-icon-tile">
                        <Icon className="size-4" />
                      </span>
                      <span>
                        <span className="block text-sm font-medium">{t(app.nameKey)}</span>
                        <span className="block text-xs text-muted-foreground">{t(app.descKey)}</span>
                      </span>
                    </Link>
                  );
                })}
              </div>
            </div>

            <div className="grid gap-4 md:grid-cols-2">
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
                          <p className="mt-1 text-xs text-muted-foreground">{formatTime(item.createdAt, t)}</p>
                        </div>
                      </div>
                    ))
                  ) : (
                    <p className="py-8 text-center text-sm text-muted-foreground">{t("dashboard.emptyNotifications")}</p>
                  )}
                  {notificationTotal > notifications.length && (
                    <p className="text-center text-xs text-muted-foreground">
                      {t("dashboard.notificationsTruncated", { total: notificationTotal, shown: notifications.length })}
                    </p>
                  )}
                </div>
              </div>

              <div className="console-panel">
                <PanelHeader icon={FileText} title={t("dashboard.myApplications")} href="/student/applications" action={t("dashboard.viewAll")} />
                <div className="mt-4 space-y-3">
                  {applications.length > 0 ? (
                    applications.slice(0, 4).map((item) => (
                      <div
                        key={item.id}
                        className="console-status-row flex items-center gap-3 p-3"
                      >
                        <div className="min-w-0 flex-1">
                          <p className="line-clamp-1 text-sm font-medium">{item.title}</p>
                          <p className="mt-1 text-xs text-muted-foreground">
                            {formatTime(item.createdAt, t)}
                          </p>
                        </div>
                        <Badge
                          variant={APPLICATION_BADGE_VARIANT[item.status]}
                          className="text-[11px]"
                        >
                          {t(APPLICATION_STATUS_LABEL[item.status])}
                        </Badge>
                      </div>
                    ))
                  ) : (
                    <p className="py-8 text-center text-sm text-muted-foreground">
                      {t("dashboard.emptyApplications")}
                    </p>
                  )}
                  {applications.length > 4 && (
                    <p className="text-center text-xs text-muted-foreground">
                      {t("dashboard.applicationsTruncated", { total: applications.length, shown: 4 })}
                    </p>
                  )}
                </div>
              </div>
            </div>
          </section>
        </>
      )}
    </div>
  );
}

/** 统一的后端 BFF 取数：非 2xx 即抛错，错误信息优先取后端 message。 */
async function fetchJson<T>(url: string, t: Translator): Promise<T> {
  const response = await fetch(url, { cache: "no-store", credentials: "include" });
  const body = (await response.json()) as T & { message?: string };
  if (!response.ok) {
    throw new Error(body?.message ?? t("dashboard.requestFailed"));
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
