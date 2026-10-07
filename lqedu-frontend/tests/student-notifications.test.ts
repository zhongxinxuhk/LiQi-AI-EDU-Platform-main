import { describe, expect, it } from "vitest";
import {
  NOTIFICATION_CATEGORY_LABEL_KEYS,
  resolveNotificationCategory,
} from "@/lib/student-notifications";
import { getTranslations } from "@/lib/static-translations";

describe("学生通知展示映射", () => {
  it("已知类型 → 分类：COURSE/GRADE→course、ANNOUNCEMENT→activity、FINANCE→finance、SYSTEM→service", () => {
    expect(resolveNotificationCategory("COURSE")).toBe("course");
    expect(resolveNotificationCategory("GRADE")).toBe("course");
    expect(resolveNotificationCategory("ANNOUNCEMENT")).toBe("activity");
    expect(resolveNotificationCategory("FINANCE")).toBe("finance");
    expect(resolveNotificationCategory("SYSTEM")).toBe("service");
  });

  it("未知 / 空 / 大小写不符的类型一律降级为 service（既有口径）", () => {
    expect(resolveNotificationCategory("UNKNOWN")).toBe("service");
    expect(resolveNotificationCategory("")).toBe("service");
    expect(resolveNotificationCategory("course")).toBe("service");
  });

  it("四个分类的取词键都真实存在于 Student.notifications 命名空间", () => {
    const t = getTranslations("Student.notifications");
    for (const [category, key] of Object.entries(NOTIFICATION_CATEGORY_LABEL_KEYS)) {
      expect(t(key), category).not.toBe(key);
    }
  });
});