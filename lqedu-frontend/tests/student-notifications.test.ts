import { describe, expect, it } from "vitest";
import {
  NOTIFICATION_CATEGORY_LABEL_KEYS,
  notificationDestination,
  resolveNotificationCategory,
} from "@/lib/student-notifications";
import { getTranslations } from "@/lib/static-translations";

describe("学生通知展示映射", () => {
  const examPath = "/student/exam/55555555-5555-4555-8555-555555555555";
  it("系统成绩通知只在站内跳到不含学生标识的考试页", () => {
    expect(notificationDestination("GRADE", null, examPath)).toEqual({ href: examPath, examResult: true });
    for (const link of [examPath + "?studentId=other", "/student/exam/not-an-id", "//example.com" + examPath, "https://example.com" + examPath]) {
      expect(notificationDestination("GRADE", null, link)).toBeNull();
    }
  });
  it("普通通知仍可打开业务链接，危险协议不渲染", () => {
    const url = "https://school.example/news";
    expect(notificationDestination("COURSE", "teacher", url)).toEqual({ href: url, examResult: false });
    expect(notificationDestination("GRADE", "teacher", "/student/courses")).toEqual({ href: "/student/courses", examResult: false });
    expect(notificationDestination("COURSE", null, "javascript:alert(1)")).toBeNull();
  });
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
