import type { Translator } from "@/lib/static-translations";

/**
 * 学生通知的展示映射与相对时间渲染。
 *
 * <p>学生通知页与顶栏消息预览共用同一份映射，避免「类型 → 分类」与时间格式
 * 在两处各写一套而悄悄漂移。
 */
export type NotificationCategoryKey = "course" | "activity" | "service" | "finance";

const TYPE_CATEGORY: Record<string, NotificationCategoryKey> = {
  COURSE: "course",
  GRADE: "course",
  ANNOUNCEMENT: "activity",
  FINANCE: "finance",
  SYSTEM: "service",
};

/** 未知类型按「服务消息」归类（与通知页既有降级口径一致）。 */
export function resolveNotificationCategory(type: string): NotificationCategoryKey {
  return TYPE_CATEGORY[type] ?? "service";
}

/** 分类 → 取词键（静态字符串，便于键检查器核对）。 */
export const NOTIFICATION_CATEGORY_LABEL_KEYS: Record<NotificationCategoryKey, string> = {
  course: "categories.course",
  activity: "categories.activity",
  service: "categories.service",
  finance: "categories.finance",
};

/** 相对时间渲染；传入的取词函数须为 `Student.notifications` 命名空间。 */
export function formatNotificationTime(value: string | null | undefined, t: Translator): string {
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

