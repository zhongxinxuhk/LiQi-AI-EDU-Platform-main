"use client";

import { useTranslations } from "next-intl";
import { Calendar } from "lucide-react";
import { Card, CardContent } from "@/components/ui/card";
import { Badge } from "@/components/ui/badge";
import { cn } from "@/lib/utils";

/* ── 时间段 ── */
const TIME_SLOTS = [
  { label: "08:00 - 09:40", index: 0 },
  { label: "10:00 - 11:40", index: 1 },
  { label: "14:00 - 15:40", index: 2 },
  { label: "16:00 - 17:40", index: 3 },
  { label: "19:00 - 20:40", index: 4 },
] as const;

/* ── 星期 ── */
const WEEKDAYS = ["周一", "周二", "周三", "周四", "周五", "周六", "周日"] as const;

/* ── 颜色映射 ── */
const COLOR_MAP: Record<string, { bg: string; border: string; text: string }> = {
  blue: {
    bg: "bg-blue-50 dark:bg-blue-950/40",
    border: "border-blue-300 dark:border-blue-700",
    text: "text-blue-700 dark:text-blue-300",
  },
  purple: {
    bg: "bg-purple-50 dark:bg-purple-950/40",
    border: "border-purple-300 dark:border-purple-700",
    text: "text-purple-700 dark:text-purple-300",
  },
  green: {
    bg: "bg-green-50 dark:bg-green-950/40",
    border: "border-green-300 dark:border-green-700",
    text: "text-green-700 dark:text-green-300",
  },
  pink: {
    bg: "bg-pink-50 dark:bg-pink-950/40",
    border: "border-pink-300 dark:border-pink-700",
    text: "text-pink-700 dark:text-pink-300",
  },
  orange: {
    bg: "bg-orange-50 dark:bg-orange-950/40",
    border: "border-orange-300 dark:border-orange-700",
    text: "text-orange-700 dark:text-orange-300",
  },
  teal: {
    bg: "bg-teal-50 dark:bg-teal-950/40",
    border: "border-teal-300 dark:border-teal-700",
    text: "text-teal-700 dark:text-teal-300",
  },
};

/* ── 模拟课表数据  [weekdayIndex][slotIndex] ── */
type ScheduleEntry = { name: string; room: string; color: string };

const SCHEDULE: (ScheduleEntry | null)[][] = [
  // 周一
  [
    { name: "深度学习原理与实践", room: "A301", color: "blue" },
    null,
    { name: "大语言模型应用开发", room: "C102", color: "purple" },
    null,
    null,
  ],
  // 周二
  [
    null,
    { name: "Python 机器学习", room: "B205", color: "green" },
    null,
    { name: "AI Agent 工程实训", room: "D401", color: "pink" },
    null,
  ],
  // 周三
  [
    { name: "计算机视觉基础", room: "A301", color: "orange" },
    null,
    { name: "自然语言处理", room: "B205", color: "teal" },
    null,
    null,
  ],
  // 周四
  [
    null,
    { name: "深度学习原理与实践", room: "A301", color: "blue" },
    null,
    { name: "Python 机器学习 实验", room: "Lab3", color: "green" },
    null,
  ],
  // 周五
  [
    null,
    null,
    { name: "大语言模型应用开发", room: "C102", color: "purple" },
    null,
    { name: "AI Agent 工程实训", room: "D401", color: "pink" },
  ],
  // 周六
  [null, null, null, null, null],
  // 周日
  [null, null, null, null, null],
];

export function ScheduleContent() {
  const t = useTranslations("Student");

  // JS getDay(): 0=Sun ... 6=Sat → 转换为 0=Mon ... 6=Sun
  const jsDay = new Date().getDay();
  const todayIndex = jsDay === 0 ? 6 : jsDay - 1;

  return (
    <div className="mx-auto max-w-7xl space-y-6">
      {/* ── 页头 ── */}
      <div className="flex items-center gap-3">
        <div className="flex size-10 items-center justify-center rounded-xl bg-primary/10">
          <Calendar className="size-5 text-primary" />
        </div>
        <div>
          <h1 className="text-xl font-semibold tracking-tight">{t("schedule.title")}</h1>
          <p className="text-sm text-muted-foreground">{t("schedule.subtitle")}</p>
        </div>
        <Badge variant="secondary" className="ml-auto text-xs">
          {t("schedule.thisWeek")}
        </Badge>
      </div>

      {/* ── 课表卡片 ── */}
      <Card>
        <CardContent className="p-0">
          <div className="overflow-x-auto">
            <table className="w-full min-w-[700px] border-collapse text-sm">
              {/* 表头 */}
              <thead>
                <tr>
                  <th className="sticky left-0 z-10 w-24 border-b border-r bg-muted/50 px-3 py-3 text-center text-xs font-medium text-muted-foreground">
                    时间
                  </th>
                  {WEEKDAYS.map((day, i) => (
                    <th
                      key={day}
                      className={cn(
                        "border-b border-r px-2 py-3 text-center text-xs font-medium last:border-r-0",
                        i === todayIndex
                          ? "bg-primary/5 text-primary font-semibold"
                          : "text-muted-foreground"
                      )}
                    >
                      <div className="flex flex-col items-center gap-1">
                        <span>{day}</span>
                        {i === todayIndex && (
                          <span className="inline-block size-1.5 rounded-full bg-primary" />
                        )}
                      </div>
                    </th>
                  ))}
                </tr>
              </thead>

              {/* 表体 */}
              <tbody>
                {TIME_SLOTS.map((slot) => (
                  <tr key={slot.label}>
                    {/* 时间列 */}
                    <td className="sticky left-0 z-10 border-b border-r bg-muted/50 px-3 py-4 text-center text-xs text-muted-foreground">
                      {slot.label}
                    </td>

                    {/* 课程单元格 */}
                    {WEEKDAYS.map((_, dayIdx) => {
                      const entry = SCHEDULE[dayIdx]?.[slot.index];
                      const isToday = dayIdx === todayIndex;
                      const colors = entry ? COLOR_MAP[entry.color] : null;

                      return (
                        <td
                          key={dayIdx}
                          className={cn(
                            "border-b border-r px-1.5 py-1 last:border-r-0",
                            isToday && "bg-primary/[0.02]"
                          )}
                        >
                          {entry && colors ? (
                            <div
                              className={cn(
                                "flex h-full min-h-[52px] flex-col justify-center rounded-lg border px-2.5 py-2 transition-shadow hover:shadow-sm",
                                colors.bg,
                                colors.border
                              )}
                            >
                              <p className={cn("text-xs font-medium leading-snug", colors.text)}>
                                {entry.name}
                              </p>
                              <p className="mt-1 text-[11px] text-muted-foreground">
                                {entry.room}
                              </p>
                            </div>
                          ) : (
                            <div className="flex h-full min-h-[52px] items-center justify-center">
                              <span className="text-[11px] text-muted-foreground/50">{t("schedule.noClass")}</span>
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
    </div>
  );
}
