/**
 * 学生通知的展示映射。
 *
 * <p>学生通知页与顶栏消息预览共用同一份映射，避免「类型 → 分类」与时间格式
 * 在两处各写一套而悄悄漂移；相对时间渲染已抽到 {@code lib/relative-time}。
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


