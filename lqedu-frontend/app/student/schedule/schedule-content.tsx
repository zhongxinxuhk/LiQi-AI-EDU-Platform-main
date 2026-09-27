"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { AlertCircle, CalendarDays, Loader2, RefreshCw } from "lucide-react";
import { useTranslations } from "@/lib/static-translations";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
import { NotIntegratedNote } from "@/components/student/preference-feedback";
import { cn } from "@/lib/utils";

/**
 * 我的课表（真实排课数据）。
 *
 * <p>数据来自 {@code GET /api/student/schedule}（BFF 用会话身份填充 studentId），
 * 后端按「课程 ↔ 班级」绑定 + 学生班级归属做可见性过滤，前端不再持有任何课表数据。
 *
 * <p>下面这些常量是<b>纯展示配置</b>（星期文案、节次对应的钟点、配色），
 * 与原先 7×5 的 {@code SCHEDULE} 假课表有本质区别：它们不含任何课程 / 教室 / 教师信息。
 */

/* ── 节次 → 钟点（展示常量；缺标签的节次回落到「第 N 节」） ── */
const PERIOD_LABELS: Record<number, string> = {
  1: "08:00 - 09:40",
  2: "10:00 - 11:40",
  3: "14:00 - 15:40",
  4: "16:00 - 17:40",
  5: "19:00 - 20:40",
};

/** 默认展示的节次行；数据里出现更靠后的节次时会自动追加。 */
const DEFAULT_PERIODS = [1, 2, 3, 4, 5];

/* ── 星期（展示常量） ── */
const WEEKDAYS = ["周一", "周二", "周三", "周四", "周五", "周六", "周日"] as const;

/* ── 配色（展示常量） ── */
const COLOR_MAP: Record<string, { bg: string; border: string; text: string }> = {
  blue: { bg: "bg-blue-50 dark:bg-blue-950/40", border: "border-blue-300 dark:border-blue-700", text: "text-blue-700 dark:text-blue-300" },
  purple: { bg: "bg-purple-50 dark:bg-purple-950/40", border: "border-purple-300 dark:border-purple-700", text: "text-purple-700 dark:text-purple-300" },
  green: { bg: "bg-green-50 dark:bg-green-950/40", border: "border-green-300 dark:border-green-700", text: "text-green-700 dark:text-green-300" },
  pink: { bg: "bg-pink-50 dark:bg-pink-950/40", border: "border-pink-300 dark:border-pink-700", text: "text-pink-700 dark:text-pink-300" },
  orange: { bg: "bg-orange-50 dark:bg-orange-950/40", border: "border-orange-300 dark:border-orange-700", text: "text-orange-700 dark:text-orange-300" },
  teal: { bg: "bg-teal-50 dark:bg-teal-950/40", border: "border-teal-300 dark:border-teal-700", text: "text-teal-700 dark:text-teal-300" },
};
const COLOR_KEYS = Object.keys(COLOR_MAP);

/** 同一门课稳定取同一色：按课程 ID 哈希，不用随机数（否则每次渲染都在变色）。 */
function colorForCourse(courseId: string) {
  let hash = 0;
  for (let i = 0; i < courseId.length; i += 1) {
    hash = (hash * 31 + courseId.charCodeAt(i)) >>> 0;
  }
  return COLOR_KEYS[hash % COLOR_KEYS.length];
}

type ScheduleSlot = {
  id: string;
  courseId: string;
  courseCode: string | null;
  courseName: string;
  classId: string | null;
  className: string | null;
  teacherId: string | null;
  teacherName: string | null;
  weekday: number;
  period: number;
  room: string | null;
  startWeek: number;
  endWeek: number;
};

type SchedulePayload = {
  week?: number | null;
  slots?: unknown;
  notIntegrated?: unknown;
  message?: unknown;
};

/**
 * 校验后端返回的时段数组。
 *
 * <p>这里是渲染侧的<b>契约边界</b>：只保留「字段完整到足以渲染」的行。
 * 校验项必须覆盖渲染期会被直接解引用的字段——
 * {@code courseId}（{@link colorForCourse} 会读其 {@code length}）、
 * {@code startWeek} / {@code endWeek}（直接插值展示）。
 *
 * <p>早期只校验 4 个字段，一条缺 {@code courseId} 的记录会让<b>整页白屏</b>
 * （渲染期 TypeError）而不是降级掉这一行；实测已复现。
 * {@code room} / {@code teacherName} / {@code className} 在渲染处已有
 * {@code ?? "教室待定"} 一类兜底，故无需在此校验。
 */
function readSlots(value: unknown): ScheduleSlot[] {
  if (!Array.isArray(value)) {
    return [];
  }
  return value.filter((item): item is ScheduleSlot => {
    if (!item || typeof item !== "object") return false;
    const slot = item as Partial<ScheduleSlot>;
    return typeof slot.id === "string"
      && typeof slot.courseId === "string"
      && typeof slot.courseName === "string"
      && typeof slot.weekday === "number"
      && typeof slot.period === "number"
      && typeof slot.startWeek === "number"
      && typeof slot.endWeek === "number";
  });
}

export function ScheduleContent() {
  const t = useTranslations("Student.schedule");

  /** 全量时段：只在首次加载 / 手动刷新时更新，用于推导周次选项。 */
  const [allSlots, setAllSlots] = useState<ScheduleSlot[]>([]);
  /** 当前周次下展示的时段（由后端按 week 过滤）。 */
  const [slots, setSlots] = useState<ScheduleSlot[]>([]);
  const [notIntegrated, setNotIntegrated] = useState<string[]>([]);
  const [week, setWeek] = useState<number | null>(null);
  const [loading, setLoading] = useState(true);
  const [switching, setSwitching] = useState(false);
  const [error, setError] = useState<string | null>(null);

  // JS getDay(): 0=周日 → 后端约定 1=周一 … 7=周日
  const jsDay = new Date().getDay();
  const todayWeekday = jsDay === 0 ? 7 : jsDay;

  const applyPayload = useCallback((payload: SchedulePayload) => {
    setSlots(readSlots(payload.slots));
    setNotIntegrated(
      Array.isArray(payload.notIntegrated)
        ? payload.notIntegrated.filter((item): item is string => typeof item === "string")
        : [],
    );
  }, []);

  /** 拉取数据：week 为 null 时后端返回全部生效时段。 */
  const fetchSchedule = useCallback(
    async (targetWeek: number | null, mode: "initial" | "switch" | "refresh") => {
      if (mode === "initial") {
        setLoading(true);
      } else if (mode === "switch") {
        setSwitching(true);
      } else {
        setSwitching(true);
      }
      setError(null);
      try {
        const query = targetWeek === null ? "" : `?week=${targetWeek}`;
        const response = await fetch(`/api/student/schedule${query}`, { cache: "no-store" });
        const payload = (await response.json().catch(() => null)) as SchedulePayload | null;
        if (!response.ok) {
          throw new Error(typeof payload?.message === "string" ? payload.message : t("loadFailed"));
        }
        applyPayload(payload ?? {});
        if (targetWeek === null) {
          // 仅在未过滤时刷新「全量集合」，保证周次选项不会随筛选而收缩
          setAllSlots(readSlots(payload?.slots));
        }
      } catch (caught) {
        setError(caught instanceof Error ? caught.message : t("loadFailed"));
      } finally {
        setLoading(false);
        setSwitching(false);
      }
    },
    [applyPayload, t],
  );

  useEffect(() => {
    // 延迟到下一轮事件循环，避免在 effect 内同步 setState 触发级联渲染
    // （与 student-dashboard-content.tsx 保持一致的写法）。
    const timer = window.setTimeout(() => {
      void fetchSchedule(null, "initial");
    }, 0);
    return () => window.clearTimeout(timer);
  }, [fetchSchedule]);

  /** 周次选项由真实排课的起止周次推导，不写死「第 1-20 周」。 */
  const weekOptions = useMemo(() => {
    const weeks = new Set<number>();
    for (const slot of allSlots) {
      for (let w = slot.startWeek; w <= slot.endWeek; w += 1) {
        weeks.add(w);
      }
    }
    return [...weeks].sort((a, b) => a - b);
  }, [allSlots]);

  /** 数据里出现过的节次 ∪ 默认节次，避免出现空白行或漏行。 */
  const periods = useMemo(() => {
    const set = new Set<number>(DEFAULT_PERIODS);
    for (const slot of slots) {
      set.add(slot.period);
    }
    return [...set].sort((a, b) => a - b);
  }, [slots]);

  /** `${weekday}-${period}` → 该格的时段（可能多条：不同周次区间）。 */
  const grid = useMemo(() => {
    const map = new Map<string, ScheduleSlot[]>();
    for (const slot of slots) {
      const key = `${slot.weekday}-${slot.period}`;
      map.set(key, [...(map.get(key) ?? []), slot]);
    }
    return map;
  }, [slots]);

  const handleWeekChange = (value: string) => {
    const next = value === "all" ? null : Number(value);
    setWeek(next);
    void fetchSchedule(next, "switch");
  };

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center gap-3">
        <CalendarDays className="size-5 text-muted-foreground" />
        <h1 className="text-lg font-semibold">{t("title")}</h1>

        <div className="ml-auto flex items-center gap-2">
          <label className="text-xs text-muted-foreground" htmlFor="schedule-week">
            {t("weekLabel")}
          </label>
          <select
            id="schedule-week"
            value={week === null ? "all" : String(week)}
            onChange={(event) => handleWeekChange(event.target.value)}
            disabled={loading || weekOptions.length === 0}
            className="h-9 rounded-md border border-input bg-transparent px-3 text-sm shadow-sm focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-ring disabled:opacity-50"
          >
            <option value="all">{t("allWeeks")}</option>
            {weekOptions.map((option) => (
              <option key={option} value={option}>
                {t("weekOption", { week: option })}
              </option>
            ))}
          </select>
          <Button
            variant="outline"
            size="sm"
            className="gap-1.5"
            disabled={loading || switching}
            onClick={() => void fetchSchedule(week, "refresh")}
          >
            <RefreshCw className={cn("size-3.5", (loading || switching) && "animate-spin")} />
            {t("refresh")}
          </Button>
        </div>
      </div>

      {loading ? (
        <Card>
          <CardContent className="flex items-center justify-center gap-2 py-16 text-sm text-muted-foreground">
            <Loader2 className="size-4 animate-spin" />
            {t("loading")}
          </CardContent>
        </Card>
      ) : error ? (
        <Card>
          <CardContent className="flex flex-col items-center gap-3 py-12">
            <div className="flex items-center gap-2 text-sm text-destructive">
              <AlertCircle className="size-4" />
              {error}
            </div>
            <Button variant="outline" size="sm" onClick={() => void fetchSchedule(week, "refresh")}>
              {t("retry")}
            </Button>
          </CardContent>
        </Card>
      ) : allSlots.length === 0 ? (
        <Card>
          <CardContent className="py-12 text-center">
            <CalendarDays className="mx-auto mb-3 size-8 text-muted-foreground opacity-40" />
            <p className="text-sm font-medium">{t("empty")}</p>
            <p className="mx-auto mt-2 max-w-md text-xs leading-relaxed text-muted-foreground">
              {t("emptyHint")}
            </p>
          </CardContent>
        </Card>
      ) : slots.length === 0 ? (
        <Card>
          <CardContent className="py-12 text-center">
            <p className="text-sm text-muted-foreground">
              {week === null ? t("empty") : t("weekOption", { week })}：{t("noClass")}
            </p>
          </CardContent>
        </Card>
      ) : (
        <Card>
          <CardContent className="p-0">
            <div className="overflow-x-auto">
              <table className="w-full min-w-[760px] border-collapse text-sm">
                <thead>
                  <tr>
                    <th className="sticky left-0 z-10 w-24 border-b border-r bg-muted/50 px-3 py-3 text-center text-xs font-medium text-muted-foreground">
                      {t("timeColumn")}
                    </th>
                    {WEEKDAYS.map((day, index) => {
                      const weekday = index + 1;
                      const isToday = weekday === todayWeekday;
                      return (
                        <th
                          key={day}
                          className={cn(
                            "border-b border-r px-2 py-3 text-center text-xs font-medium last:border-r-0",
                            isToday
                              ? "bg-primary/5 font-semibold text-primary"
                              : "text-muted-foreground",
                          )}
                        >
                          <div className="flex flex-col items-center gap-1">
                            <span>{day}</span>
                            {isToday && <span className="inline-block size-1.5 rounded-full bg-primary" />}
                          </div>
                        </th>
                      );
                    })}
                  </tr>
                </thead>

                <tbody>
                  {periods.map((period) => (
                    <tr key={period}>
                      <td className="sticky left-0 z-10 border-b border-r bg-muted/50 px-3 py-4 text-center text-xs text-muted-foreground">
                        <div>{PERIOD_LABELS[period] ?? t("periodFallback", { period })}</div>
                        {PERIOD_LABELS[period] && (
                          <div className="mt-1 text-[10px] opacity-70">
                            {t("periodFallback", { period })}
                          </div>
                        )}
                      </td>

                      {WEEKDAYS.map((_, index) => {
                        const weekday = index + 1;
                        const entries = grid.get(`${weekday}-${period}`) ?? [];
                        return (
                          <td
                            key={weekday}
                            className={cn(
                              "border-b border-r px-1.5 py-1 align-top last:border-r-0",
                              weekday === todayWeekday && "bg-primary/[0.02]",
                            )}
                          >
                            {entries.length === 0 ? (
                              <div className="flex h-full min-h-[52px] items-center justify-center">
                                <span className="text-[11px] text-muted-foreground/50">
                                  {t("noClass")}
                                </span>
                              </div>
                            ) : (
                              <div className="space-y-1">
                                {entries.map((entry) => {
                                  const colors = COLOR_MAP[colorForCourse(entry.courseId)];
                                  return (
                                    <div
                                      key={entry.id}
                                      className={cn(
                                        "flex min-h-[52px] flex-col justify-center rounded-lg border px-2.5 py-2",
                                        colors.bg,
                                        colors.border,
                                      )}
                                    >
                                      <p className={cn("text-xs font-medium leading-snug", colors.text)}>
                                        {entry.courseName}
                                      </p>
                                      <p className="mt-1 text-[11px] text-muted-foreground">
                                        {[entry.room ?? "教室待定", entry.teacherName ?? "教师待定"]
                                          .filter(Boolean)
                                          .join(" · ")}
                                      </p>
                                      <Badge
                                        variant="outline"
                                        className="mt-1 w-fit px-1.5 py-0 text-[10px] font-normal"
                                      >
                                        第 {entry.startWeek}-{entry.endWeek} 周
                                      </Badge>
                                    </div>
                                  );
                                })}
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

            <div className="flex flex-wrap items-center justify-between gap-2 border-t px-4 py-3">
              <span className="text-xs text-muted-foreground">
                {t("totalSlots", { count: slots.length })}
              </span>
              <span className="text-xs text-muted-foreground">
                {week === null ? t("allWeeks") : t("weekOption", { week })}
              </span>
            </div>
          </CardContent>
        </Card>
      )}

      <NotIntegratedNote
        items={notIntegrated}
        badgeLabel={t("notIntegrated")}
        title={t("notIntegratedTitle")}
      />
    </div>
  );
}
