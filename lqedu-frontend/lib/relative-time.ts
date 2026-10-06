import type { Translator } from "@/lib/static-translations";

/**
 * 相对时间渲染（多域共用）。
 *
 * <p>取词函数须提供 `time.justNow` / `time.minutesAgo` / `time.hoursAgo` /
 * `time.daysAgo` 四个键（后三者以 `{count}` 插值）；超过 7 天回退到本地日期。
 * 学生通知与管理员告警共用同一实现，避免两处各写一套而悄悄漂移。
 */
export function formatRelativeTime(value: string | null | undefined, t: Translator): string {
  if (!value) return "";
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return value;
  const now = Date.now();
  const diff = now - date.getTime();
  const minute = 60 * 1000;
  const hour = 60 * minute;
  const day = 24 * hour;
  if (diff < minute) return t("time.justNow");
  if (diff < hour) return t("time.minutesAgo", { count: Math.floor(diff / minute) });
  if (diff < day) return t("time.hoursAgo", { count: Math.floor(diff / hour) });
  if (diff < 7 * day) return t("time.daysAgo", { count: Math.floor(diff / day) });
  return date.toLocaleDateString("zh-CN");
}
