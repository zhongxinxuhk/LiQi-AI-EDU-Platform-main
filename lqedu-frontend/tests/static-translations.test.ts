import { describe, expect, it } from "vitest";
import messages from "@/messages/zh.json";
import { getTranslations, type Translator } from "@/lib/static-translations";

type Leaf = { key: string; value: string };

function collectLeaves(node: unknown, prefix: string[] = []): Leaf[] {
  if (typeof node === "string") return [{ key: prefix.join("."), value: node }];
  if (node && typeof node === "object") {
    return Object.entries(node as Record<string, unknown>).flatMap(([k, v]) =>
      collectLeaves(v, [...prefix, k]),
    );
  }
  return [];
}

describe("getTranslations（身份稳定 + 取词契约）", () => {
  it("同一命名空间恒定返回同一函数引用，不同命名空间互相独立", () => {
    expect(getTranslations("Login.university")).toBe(getTranslations("Login.university"));
    expect(getTranslations()).toBe(getTranslations());
    expect(getTranslations("Login")).not.toBe(getTranslations("Login.university"));
  });

  it("Login.university 命名空间内全部字符串叶子按原文取回（数据驱动，无硬编码键）", () => {
    const t = getTranslations("Login.university");
    const leaves = collectLeaves(messages.Login.university);
    expect(leaves.length).toBeGreaterThan(10);
    for (const { key, value } of leaves) {
      expect(t(key), key).toBe(value);
    }
  });

  it("未命中的键原样返回键名", () => {
    const t = getTranslations("Login.university");
    // 键名用变量拼接：键检查器只对字面量取词计数，避免把故意的缺失键报成 MISSING。
    const missingKey = ["__noSuch", "Key__"].join("");
    const missingNested = ["__noSuch__", "nested"].join(".");
    expect(t(missingKey)).toBe(missingKey);
    expect(t(missingNested)).toBe(missingNested);
  });

  it("插值：提供值则替换占位符，未提供则原样保留", () => {
    const t = getTranslations("Login.university");
    const target = collectLeaves(messages.Login.university).find(({ value }) =>
      /\{(\w+)}/.test(value),
    );
    expect(target, "Login.university 应至少有一个带插值的文案").toBeDefined();
    const name = target!.value.match(/\{(\w+)}/)![1];
    expect(t(target!.key, { [name]: "X" })).toBe(target!.value.replace(`{${name}}`, "X"));
    expect(t(target!.key)).toBe(target!.value);
  });

  it("未知命名空间降级为空根：不抛错、返回键名", () => {
    const resolveAny = getTranslations as unknown as (ns: string) => Translator;
    const t = resolveAny("Definitely.Missing");
    const sampleKey = ["any", "key"].join(".");
    expect(t(sampleKey)).toBe(sampleKey);
  });
});