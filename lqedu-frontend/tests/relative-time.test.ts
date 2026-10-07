import { describe, expect, it } from "vitest";
import { formatRelativeTime } from "@/lib/relative-time";
import type { Translator } from "@/lib/static-translations";

const t: Translator = (key, values) => (values ? `${key}(${JSON.stringify(values)})` : key);

const MINUTE = 60_000;
const HOUR = 60 * MINUTE;
const DAY = 24 * HOUR;
const ago = (ms: number) => new Date(Date.now() - ms).toISOString();

describe("formatRelativeTime（学生通知 / 管理告警共用）", () => {
  it("空值与非法值：空串 / 原样返回", () => {
    expect(formatRelativeTime(null, t)).toBe("");
    expect(formatRelativeTime(undefined, t)).toBe("");
    expect(formatRelativeTime("", t)).toBe("");
    expect(formatRelativeTime("not-a-date", t)).toBe("not-a-date");
  });

  it("分桶：<1 分钟刚刚、<1 小时分钟、<1 天小时、<7 天天", () => {
    expect(formatRelativeTime(ago(30_000), t)).toBe("time.justNow");
    expect(formatRelativeTime(ago(90_000), t)).toBe('time.minutesAgo({"count":1})');
    expect(formatRelativeTime(ago(3 * HOUR), t)).toBe('time.hoursAgo({"count":3})');
    expect(formatRelativeTime(ago(3 * DAY), t)).toBe('time.daysAgo({"count":3})');
  });

  it("桶边界：59 分钟仍是分钟桶、恰好 7 天回退本地日期", () => {
    expect(formatRelativeTime(ago(59 * MINUTE), t)).toBe('time.minutesAgo({"count":59})');
    const date = new Date(Date.now() - 7 * DAY);
    expect(formatRelativeTime(date.toISOString(), t)).toBe(date.toLocaleDateString("zh-CN"));
  });

  it("≥7 天使用 zh-CN 本地日期", () => {
    const date = new Date(Date.now() - 30 * DAY);
    expect(formatRelativeTime(date.toISOString(), t)).toBe(date.toLocaleDateString("zh-CN"));
  });
});